package com.leowalk.LyricFocus.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.leowalk.LyricFocus.R
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.FocusStyleSnapshot
import com.leowalk.LyricFocus.lyric.LyricInfo
import com.leowalk.LyricFocus.lyric.LyricManager
import com.leowalk.LyricFocus.lyric.PlayingSongIdResolver
import com.leowalk.LyricFocus.util.AlbumColorExtractor
import com.leowalk.LyricFocus.util.AlbumArtLoader
import com.leowalk.LyricFocus.util.RootHelper
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive

class LyricService : Service(), MusicMonitorService.MusicStateListener {

    companion object {
        private const val TAG = "LyricService"

        const val ACTION_START = "com.leowalk.LyricFocus.action.START"
        const val ACTION_STOP = "com.leowalk.LyricFocus.action.STOP"
        const val ACTION_LYRIC_DATA = "com.leowalk.LyricFocus.action.LYRIC_DATA"
        const val ACTION_UPDATE_LYRIC = "com.leowalk.LyricFocus.action.UPDATE_LYRIC"
        const val ACTION_ALARM_TICK = "com.leowalk.LyricFocus.action.ALARM_TICK"
        const val ACTION_RESYNC = FocusPreferences.ACTION_REQUEST_RESYNC
        const val EXTRA_LYRIC_TEXT = "lyric_text"
        const val EXTRA_SECOND_LINE = "second_line"
        const val EXTRA_LINE_TRANSLATION = "line_translation"
        const val EXTRA_IS_PLAYING = "is_playing"
        const val EXTRA_TITLE = "title"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_POSITION = "position"
        const val EXTRA_MUSIC_PACKAGE = "music_package"
        const val EXTRA_FORCE_RESYNC = "force_resync"
        const val EXTRA_LYRIC_JSON = "lyric_json"
        const val EXTRA_OFFSET = "offset"
        const val EXTRA_SYNC_ADVANCE = "sync_advance"
        /** AI 译文未到位：焦点通知只显示原文一行，隐藏第二行（含歌手兜底） */
        const val EXTRA_SINGLE_LINE_ONLY = "single_line_only"

        private const val PACKAGE_SYSTEMUI = "com.android.systemui"
        private const val MIN_SCHEDULE_MS = 100L
        private const val UPDATE_INTERVAL_MS = 250L
        /** 外部渲染状态同步广播间隔：保证 SystemUI 晚启动也能收到 */
        private const val AODCHANGE_SYNC_INTERVAL_MS = 30_000L

        var isServiceRunning = false
            private set

        @Volatile
        var currentLyricSourceHit: String = ""
            private set

        @Volatile
        var currentLyricSongLabel: String = ""
            private set

        @Volatile
        var currentFetchedLyricTitle: String = ""
            private set

        @Volatile
        var currentFetchedLyricArtist: String = ""
            private set

        @Volatile
        var currentFetchedLyricAlbum: String = ""
            private set

        @Volatile
        var currentLyricHasTranslation: Boolean = false
            private set

        @Volatile
        var currentLyricFromAi: Boolean = false
            private set

        /** 外部渲染开启：仅保留歌词获取与推送，停止焦点/AOD 等自有输出 */
        @Volatile
        var aodchangeRenderMode: Boolean = false
            private set

        @Volatile
        var currentPlaybackPositionMs: Long = 0L
            private set

        /** 当前正在推送的歌词行（诊断页「实时歌词」用，与焦点通知实际显示保持一致） */
        @Volatile
        var currentLiveLyricText: String = ""
            private set

        /** 焦点通知第二行：有翻译时是译文，否则是下一句 */
        @Volatile
        var currentLiveLyricSecond: String = ""
            private set

        fun start(context: Context) {
            val intent = Intent(context, LyricService::class.java)
            intent.action = ACTION_START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, LyricService::class.java)
            intent.action = ACTION_STOP
            context.stopService(intent)
        }
    }

    private lateinit var lyricNotificationManager: LyricNotificationManager
    private lateinit var lyricManager: LyricManager
    private val superLyricBridge = com.leowalk.LyricFocus.lyric.SuperLyricBridge()
    private lateinit var lyriconBridge: com.leowalk.LyricFocus.lyric.LyriconBridge
    private lateinit var powerManager: PowerManager
    private lateinit var wakeLock: PowerManager.WakeLock
    private lateinit var alarmManager: AlarmManager
    private lateinit var alarmIntent: PendingIntent
    private val handler = Handler(Looper.getMainLooper())

    private var currentLyricInfo: LyricInfo = LyricInfo.EMPTY
    private var currentTitle = ""
    private var currentArtist = ""
    private var currentAlbumArt: Bitmap? = null
    private var currentAlbumArtKey: String = ""
    private var isPlaying = false
    private var currentPosition: Long = 0
    /** 本轮推送是否处于「AI 译文未到、只显示原文」状态 */
    private var currentSingleLineOnly: Boolean = false
    private var lastUpdateTime: Long = 0

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var fetchLyricJob: Job? = null
    private var aiProcessJob: Job? = null
    private var lyriconAiKey: String = ""
    private var lastSongStartMs: Long = 0L
    private var albumArtRetryJob: Job? = null
    /** 切歌代际：旧 HTTP 请求返回后若 generation 不匹配则丢弃，避免 B 覆盖 C */
    private var lyricGeneration: Int = 0
    private var lastFetchRequestTitle: String = ""
    private var lastFetchRequestArtist: String = ""
    /** MEDIA_ID / 平台 songId，比 title 更早变化时用于立刻切歌 */
    private var lastTrackKey: String = ""
    private var lastProgressPositionMs: Long = 0L
    private var lastBroadcastLyric = ""
    private var lastBroadcastSecond = ""
    private lateinit var externalLyricPusher: ExternalLyricProtocol.Pusher

    private val alarmReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_ALARM_TICK) {
                acquireWakeLock()
                updateLyricProgress()
            }
        }
    }

    private val lyricUpdateRunnable = object : Runnable {
        override fun run() {
            if (!isPlaying) {
                return
            }
            updateLyricProgress()
            handler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }

    private var aodchangeSyncRunnable: Runnable? = null

    private val resyncReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_RESYNC) {
                resyncFocusState()
            }
        }
    }

    private val settingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == FocusPreferences.ACTION_SETTINGS_CHANGED) {
                aodchangeRenderMode = FocusPreferences.isAodchangeEnabled(this@LyricService)
                externalLyricPusher.invalidateDiscovery()
                syncAodchangeToSystemProperty()
                if (aodchangeRenderMode) {
                    stopFocusOutputs()
                }
                if (!isCurrentAppAllowed()) {
                    clearLyricStateForBlockedApp()
                    return
                }
                if (FocusPreferences.shouldExtractAlbumColors(this@LyricService)) {
                    extractAndSaveAlbumColor(currentAlbumArt)
                } else {
                    FocusPreferences.clearExtractedTextColor(this@LyricService)
                }
                if (intent.hasExtra(FocusPreferences.EXTRA_LYRIC_SOURCE)) {
                    val metadata = MusicMonitorService.currentController?.metadata
                        ?: MusicMonitorService.currentMetadata
                    val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: currentTitle
                    val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: currentArtist
                    if (title.isNotBlank()) {
                        currentTitle = title
                        currentArtist = artist
                        fetchLyric(title, artist)
                        return
                    }
                }
                if (intent.getBooleanExtra(FocusStyleSnapshot.EXTRA_STYLE_CHANGED, false)) {
                    val needsColorResync = FocusPreferences.shouldExtractAlbumColors(this@LyricService) &&
                        FocusPreferences.getExtractedTextColor(this@LyricService) != null &&
                        !intent.hasExtra(FocusStyleSnapshot.EXTRA_STYLE_EXTRACTED_COLOR)
                    if (needsColorResync) {
                        FocusPreferences.notifyStyleSettingsChanged(this@LyricService)
                        return
                    }
                    resyncFocusState()
                    return
                }
                resyncFocusState()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "LyricService onCreate")

        lyricNotificationManager = LyricNotificationManager(this)
        lyricManager = LyricManager(this)
        lyriconBridge = com.leowalk.LyricFocus.lyric.LyriconBridge(application)
        externalLyricPusher = ExternalLyricProtocol.Pusher(this, cacheDir)
        aodchangeRenderMode = FocusPreferences.isAodchangeEnabled(this)
        syncAodchangeToSystemProperty()

        // SystemUI 重启后同步 aodchange 渲染状态（广播到 SystemUI hook）。
        // SystemUI 可能晚于本服务启动，因此定时重发直至收到回执（简单起见按固定间隔重发）。
        lateinit var syncRunnable: Runnable
        syncRunnable = Runnable {
            if (!isServiceRunning) return@Runnable
            try {
                val syncIntent = Intent(FocusPreferences.ACTION_SETTINGS_CHANGED).apply {
                    putExtra(FocusPreferences.EXTRA_AODCHANGE_MODE, aodchangeRenderMode)
                }
                sendBroadcast(syncIntent.setPackage(PACKAGE_SYSTEMUI))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to sync aodchange mode to SystemUI", e)
            }
            handler.postDelayed(syncRunnable, AODCHANGE_SYNC_INTERVAL_MS)
        }
        aodchangeSyncRunnable = syncRunnable
        handler.post(syncRunnable)

        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "LyricFocus::LyricWakeLock"
        ).apply {
            setReferenceCounted(false)
        }

        alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ACTION_ALARM_TICK).setPackage(packageName)
        alarmIntent = PendingIntent.getBroadcast(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            val filter = IntentFilter(ACTION_ALARM_TICK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(alarmReceiver, filter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(alarmReceiver, filter)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register alarm receiver", e)
        }

        try {
            val resyncFilter = IntentFilter(ACTION_RESYNC)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(resyncReceiver, resyncFilter, RECEIVER_EXPORTED)
            } else {
                registerReceiver(resyncReceiver, resyncFilter)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register resync receiver", e)
        }

        try {
            val settingsFilter = IntentFilter(FocusPreferences.ACTION_SETTINGS_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(settingsReceiver, settingsFilter, RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(settingsReceiver, settingsFilter)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register settings receiver", e)
        }

        val initialNotification = NotificationCompat.Builder(this, LyricNotificationManager.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_music_note)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("\u6b63\u5728\u542f\u52a8...")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                LyricNotificationManager.NOTIFICATION_ID,
                initialNotification
            )
        } else {
            startForeground(LyricNotificationManager.NOTIFICATION_ID, initialNotification)
        }

        MusicMonitorService.addListener(this)
        isServiceRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                Log.d(TAG, "Action START")
                startLyricUpdate()
            }
            ACTION_RESYNC -> {
                Log.d(TAG, "Action RESYNC")
                resyncFocusState()
            }
            ACTION_STOP -> {
                Log.d(TAG, "Action STOP")
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startLyricUpdate() {
        handler.removeCallbacks(lyricUpdateRunnable)
        handler.post(lyricUpdateRunnable)
        if (aodchangeRenderMode) {
            // aodchange 外部渲染：无需精确闹钟与 WakeLock，handler 轮询驱动推送
            Log.d(TAG, "Lyric update started (aodchange render mode), isPlaying=$isPlaying")
            return
        }
        scheduleNextAlarm()
        acquireWakeLock()
        Log.d(TAG, "Lyric update started, isPlaying=$isPlaying")
    }

    private fun stopLyricUpdate() {
        handler.removeCallbacks(lyricUpdateRunnable)
        cancelAlarm()
        releaseWakeLock()
    }

    /** 外部渲染模式：停止焦点通知/系统广播等输出，仅保留歌词数据推送 */
    private fun stopFocusOutputs() {
        try {
            stopLyricUpdate()
            lastBroadcastLyric = ""
            lastBroadcastSecond = ""
            // 重置去重：确保前奏 idx=-1 也能推送一次
            externalLyricPusher.resetDedup()
            lyricNotificationManager.sendPlaybackState(false)
            if (FocusPreferences.isShowInShade(this)) {
                lyricNotificationManager.cancelRegularNotification()
                lyricNotificationManager.cancelLiveNotification()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop focus outputs", e)
        }
    }

    private fun acquireWakeLock() {
        try {
            if (!wakeLock.isHeld) {
                wakeLock.acquire()
                Log.d(TAG, "WakeLock acquired")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to acquire wake lock", e)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock.isHeld) {
                wakeLock.release()
                Log.d(TAG, "WakeLock released")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release wake lock", e)
        }
    }

    private fun scheduleNextAlarm() {
        try {
            val triggerTime = SystemClock.elapsedRealtime() + UPDATE_INTERVAL_MS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerTime,
                    alarmIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerTime,
                    alarmIntent
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule alarm", e)
        }
    }

    private fun scheduleNextLyricUpdate() {
        try {
            val syncAdvanceMs = effectiveSyncAdvanceMs()
            val delayMs = if (isPlaying && !currentLyricInfo.isEmpty) {
                currentLyricInfo.getNextLineSwitchDelay(currentPosition, syncAdvanceMs)
            } else {
                3000L
            }.coerceAtLeast(MIN_SCHEDULE_MS)

            val triggerTime = SystemClock.elapsedRealtime() + delayMs
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerTime,
                    alarmIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerTime,
                    alarmIntent
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule next lyric update", e)
            scheduleNextAlarm()
        }
    }

    private fun cancelAlarm() {
        try {
            alarmManager.cancel(alarmIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cancel alarm", e)
        }
    }

    private fun clampToSongDuration(position: Long): Long {
        val duration = MusicMonitorService.currentMetadata
            ?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        return if (duration > 0L) position.coerceIn(0L, duration) else position.coerceAtLeast(0L)
    }

    private fun extrapolatePlaybackPosition(state: PlaybackState): Long {
        val updateTime = state.lastPositionUpdateTime
        if (updateTime <= 0L) {
            return clampToSongDuration(state.position)
        }

        val elapsed = SystemClock.elapsedRealtime() - updateTime
        if (elapsed < 0L || elapsed > 30_000L) {
            return clampToSongDuration(state.position)
        }
        return clampToSongDuration(state.position + elapsed)
    }

    private fun resolveCurrentPosition(): Long {
        val playbackState = MusicMonitorService.currentController?.playbackState
        if (playbackState == null) {
            if (isPlaying && lastUpdateTime > 0L) {
                val elapsed = System.currentTimeMillis() - lastUpdateTime
                if (elapsed in 1L..30_000L) {
                    currentPosition = clampToSongDuration(currentPosition + elapsed)
                    lastUpdateTime = System.currentTimeMillis()
                }
            }
            return currentPosition
        }

        when (playbackState.state) {
            PlaybackState.STATE_PLAYING,
            PlaybackState.STATE_BUFFERING -> {
                currentPosition = extrapolatePlaybackPosition(playbackState)
                lastUpdateTime = System.currentTimeMillis()
            }
            else -> {
                currentPosition = clampToSongDuration(playbackState.position)
                lastUpdateTime = System.currentTimeMillis()
            }
        }
        return currentPosition
    }

    private fun restartLyricTickerIfPlaying() {
        if (isPlaying && !currentLyricInfo.isEmpty) {
            startLyricUpdate()
        }
    }

    private fun updateLyricProgress() {
        // 兜底：直接读控制器元数据 / MEDIA_ID，网络源 title 回调延迟时也能尽快切歌
        if (ensureTrackMatchesMonitor()) {
            return
        }
        if (currentLyricInfo.isEmpty &&
            currentTitle.isNotBlank() &&
            fetchLyricJob?.isActive != true &&
            (lastFetchRequestTitle != currentTitle || lastFetchRequestArtist != currentArtist)
        ) {
            fetchLyric(currentTitle, currentArtist)
            return
        }
        resolveCurrentPosition()
        // 进度大幅回退（接近歌头）时强制再比对一次曲目键，部分播放器会晚于音频才改 title
        if (isPlaying &&
            lastProgressPositionMs > 8_000L &&
            currentPosition < 3_000L &&
            lastProgressPositionMs - currentPosition > 5_000L
        ) {
            lastProgressPositionMs = currentPosition
            if (ensureTrackMatchesMonitor(forceKeyRecheck = true)) {
                return
            }
        } else {
            lastProgressPositionMs = currentPosition
        }
        currentPlaybackPositionMs = currentPosition
        updateNotification()
        if (aodchangeRenderMode) {
            // 仅推送歌词数据（handler 250ms 轮询驱动，去重后按句推送），无需精确闹钟保活
            return
        }
        scheduleNextLyricUpdate()
    }

    /**
     * AI 翻译开着、API 已配置，但当前行还没有译文时，只显示原文一行，
     * 避免「下一句原文」被当成译文顶在第二行；译文（含缓存命中）到达后自动恢复两行。
     */
    private fun isAiTranslationPending(
        lyricInfo: LyricInfo,
        position: Long,
        syncAdvanceMs: Long
    ): Boolean {
        if (!FocusPreferences.isAiTranslateEnabled(this)) return false
        if (!FocusPreferences.isAiApiConfigured(this)) return false
        if (lyricInfo.lines.isEmpty()) return false
        return lyricInfo.getCurrentTranslation(position, syncAdvanceMs).isNullOrBlank()
    }

    private fun updateNotification() {
        if (!isCurrentAppAllowed()) {
            clearLyricStateForBlockedApp()
            return
        }
        if (currentLyricInfo.isEmpty) {
            return
        }
        val pushSeq = lyricGeneration

        val syncAdvanceMs = effectiveSyncAdvanceMs()
        val currentLine = currentLyricInfo.getCurrentLine(currentPosition, syncAdvanceMs)
        currentSingleLineOnly = currentLine != null &&
            isAiTranslationPending(currentLyricInfo, currentPosition, syncAdvanceMs)
        val currentLyricText: String
        val secondLineText: String
        val lineTranslation: String?
        if (currentLine == null && currentTitle.isNotBlank()) {
            // 还没到第一句歌词，显示首行歌词
            currentLyricText = currentLyricInfo.lines.firstOrNull()?.text?.ifBlank { currentTitle } ?: currentTitle
            secondLineText = currentLyricInfo.lines.firstOrNull()?.translation
                ?: currentLyricInfo.lines.getOrNull(1)?.text
                ?: currentArtist
            lineTranslation = currentLyricInfo.lines.firstOrNull()?.translation
        } else {
            currentLyricText = currentLine?.text?.ifBlank { "\u266A" } ?: "\u266A"
            lineTranslation = currentLyricInfo.getCurrentTranslation(currentPosition, syncAdvanceMs)
            secondLineText = if (currentSingleLineOnly) "" else currentLyricInfo.getSecondLineText(
                currentPosition,
                syncAdvanceMs,
                lyricNotificationManager.buildSongSubtitle(currentTitle, currentArtist)
            )
        }

        // 构建期间若已切歌，禁止把旧词推出去
        if (pushSeq != lyricGeneration) {
            return
        }

        currentLiveLyricText = currentLyricText
        currentLiveLyricSecond = secondLineText

        if (aodchangeRenderMode) {
            // aodchange 外部渲染：仅推送歌词数据，不更新前台歌词通知
            sendToAodchange(currentLyricText, secondLineText, currentLine?.time ?: 0L, pushSeq)
            return
        }

        if (FocusPreferences.isShowInShade(this) && isPlaying) {
            lyricNotificationManager.updateLyricNotification(
                lyricText = currentLyricText,
                secondLineText = secondLineText,
                title = currentTitle,
                artist = currentArtist,
                isPlaying = isPlaying
            )
        } else {
            lyricNotificationManager.updateForegroundNotification(
                title = currentTitle,
                artist = currentArtist,
                isPlaying = isPlaying
            )
        }

        sendLyricBroadcastIfChanged(currentLyricText, secondLineText, lineTranslation)
        sendToAodchange(currentLyricText, secondLineText, currentLine?.time ?: 0L, pushSeq)
    }

    private fun resyncFocusState() {
        if (!FocusPreferences.isFocusEnabled(this)) {
            lyricNotificationManager.sendPlaybackState(false)
            return
        }
        refreshPlaybackFromMonitor()
        resolveCurrentPosition()
        if (!aodchangeRenderMode) {
            lyricNotificationManager.sendPlaybackState(isPlaying)
        }
        lastBroadcastLyric = ""
        lastBroadcastSecond = ""

        if (aodchangeRenderMode) {
            // 接收端（AodChange 等）进程重启后会丢掉内存中的全量时间轴，而发送端去重状态仍在，
            // 同一首歌不会自动补发 ctx，导致歌词空白直到换歌/换源。
            // resync 必须重置去重并强制重推一次（暂停时也推，保证 AOD 一进来就有词）。
            externalLyricPusher.resetDedup()
            externalLyricPusher.invalidateDiscovery()
            if (currentTitle.isBlank()) refreshMetadataFromMonitor()
            if (currentTitle.isBlank()) return
            if (currentLyricInfo.isEmpty) {
                fetchLyric(currentTitle, currentArtist)
            } else {
                updateNotification()
            }
            Log.d(TAG, "Focus state resynced (aodchange), playing=$isPlaying title=$currentTitle")
            return
        }

        when {
            !isPlaying -> return
            currentTitle.isBlank() -> refreshMetadataFromMonitor()
        }
        if (currentTitle.isBlank()) {
            return
        }
        if (currentLyricInfo.isEmpty) {
            fetchLyric(currentTitle, currentArtist)
            return
        }
        if (!aodchangeRenderMode) {
            // SystemUI 进程读不到 app 私有 prefs，样式必须通过广播同步；
            // resync 时先推一次完整样式，再推歌词数据。
            // notifySelf=false：避免 app 自身收到广播再次 resync 形成无限广播循环
            FocusPreferences.notifyStyleSettingsChanged(this, notifySelf = false)
            sendLyricDataToSystemUI(currentLyricInfo, currentTitle, currentArtist, force = true)
        }
        updateNotification()
        if (isPlaying) {
            startLyricUpdate()
        }
        Log.d(TAG, "Focus state resynced to SystemUI, playing=$isPlaying title=$currentTitle")
    }

    private fun refreshPlaybackFromMonitor() {
        val state = MusicMonitorService.currentPlaybackState
        if (state != null) {
            currentPosition = extrapolatePlaybackPosition(state)
            lastUpdateTime = System.currentTimeMillis()
            isPlaying = state.state == PlaybackState.STATE_PLAYING
        }
    }

    private fun refreshMetadataFromMonitor() {
        val metadata = MusicMonitorService.currentController?.metadata
            ?: MusicMonitorService.currentMetadata
            ?: return
        currentTitle = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        currentArtist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
    }

    private fun forceSendLyricBroadcast() {
        if (aodchangeRenderMode) {
            return
        }
        if (!FocusPreferences.isFocusEnabled(this) || currentLyricInfo.isEmpty) {
            return
        }
        val syncAdvanceMs = effectiveSyncAdvanceMs()
        val currentLine = currentLyricInfo.getCurrentLine(currentPosition, syncAdvanceMs)
        currentSingleLineOnly = currentLine != null &&
            isAiTranslationPending(currentLyricInfo, currentPosition, syncAdvanceMs)
        val lyricText: String
        val secondLineText: String
        val lineTranslation: String?
        if (currentLine == null && currentTitle.isNotBlank()) {
            // 还没到第一句歌词，显示首行歌词
            lyricText = currentLyricInfo.lines.firstOrNull()?.text?.ifBlank { currentTitle } ?: currentTitle
            secondLineText = currentLyricInfo.lines.firstOrNull()?.translation
                ?: currentLyricInfo.lines.getOrNull(1)?.text
                ?: currentArtist
            lineTranslation = currentLyricInfo.lines.firstOrNull()?.translation
        } else {
            lyricText = currentLine?.text ?: "\u266A"
            lineTranslation = currentLyricInfo.getCurrentTranslation(currentPosition, syncAdvanceMs)
            secondLineText = if (currentSingleLineOnly) "" else currentLyricInfo.getSecondLineText(
                currentPosition,
                syncAdvanceMs,
                lyricNotificationManager.buildSongSubtitle(currentTitle, currentArtist)
            )
        }
        lastBroadcastLyric = lyricText
        lastBroadcastSecond = secondLineText
        sendLyricBroadcastTo(PACKAGE_SYSTEMUI, lyricText, secondLineText, lineTranslation, force = true)
    }

    private fun resetBroadcastCache() {
        lastBroadcastLyric = ""
        lastBroadcastSecond = ""
        externalLyricPusher.resetDedup()
    }

    /** 将外部渲染状态写入系统属性，供 SystemUI/AOD 进程（system_app）读取。 */
    private fun syncAodchangeToSystemProperty() {
        try {
            val value = if (aodchangeRenderMode) "1" else "0"
            RootHelper.runSuCommand("setprop persist.lyricfocus.aodchange $value", ignoreExitCode = true)
        } catch (_: Exception) {
        }
    }

    /** 外部渲染：按协议向所有已发现接收端推送（含内置 aodchange / musiclockscreen 兼容）。 */
    private fun sendToAodchange(l: String, s: String, time: Long, seq: Int = lyricGeneration) {
        try {
            if (seq < lyricGeneration) {
                Log.i(TAG, "skip stale external push seq=$seq current=$lyricGeneration")
                return
            }
            val syncAdvanceMs = effectiveSyncAdvanceMs()
            val ctx = ExternalLyricProtocol.buildContextJson(
                lyricInfo = currentLyricInfo,
                title = currentTitle,
                positionMs = currentPosition,
                syncAdvanceMs = syncAdvanceMs
            )
            externalLyricPusher.push(
                ExternalLyricProtocol.PushPayload(
                    lyricLine = l,
                    secondLine = s,
                    timeMs = time,
                    title = currentTitle,
                    artist = currentArtist,
                    musicPackage = currentMusicPackage(),
                    playing = isPlaying,
                    loading = false,
                    seq = seq,
                    ctx = ctx
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to push external lyric", e)
        }
    }

    /** 统一歌词同步提前值：优先读接收端 settings，否则用 LyricFocus 自带值 */
    private fun effectiveSyncAdvanceMs(): Long {
        return externalLyricPusher.readSyncAdvanceMs(FocusPreferences.getSyncAdvanceMs(this))
    }

    private fun sendLyricBroadcastIfChanged(
        lyricText: String,
        secondLine: String,
        lineTranslation: String? = null
    ) {
        if (lyricText == lastBroadcastLyric && secondLine == lastBroadcastSecond) {
            return
        }
        lastBroadcastLyric = lyricText
        lastBroadcastSecond = secondLine
        sendLyricBroadcast(lyricText, secondLine, lineTranslation)
    }

    private fun sendLyricBroadcast(
        lyricText: String,
        secondLine: String,
        lineTranslation: String? = null
    ) {
        if (FocusPreferences.isFocusEnabled(this) && !FocusPreferences.isAodchangeEnabled(this)) {
            sendLyricBroadcastTo(PACKAGE_SYSTEMUI, lyricText, secondLine, lineTranslation)
        }
    }

    private fun sendLyricBroadcastTo(
        packageName: String,
        lyricText: String,
        secondLine: String,
        lineTranslation: String? = null,
        force: Boolean = false
    ) {
        try {
            // 应用进程不再直接发焦点通知，改为广播到 SystemUI，由 SystemUI（uid=1000）发送焦点通知绕过认证
            val intent = Intent(ACTION_LYRIC_DATA).apply {
                setPackage(packageName)
                putExtra(EXTRA_LYRIC_TEXT, lyricText)
                putExtra(EXTRA_SECOND_LINE, secondLine)
                putExtra(EXTRA_SINGLE_LINE_ONLY, currentSingleLineOnly)
                putExtra(EXTRA_LINE_TRANSLATION, lineTranslation)
                putExtra(EXTRA_TITLE, currentTitle)
                putExtra(EXTRA_ARTIST, currentArtist)
                putExtra(EXTRA_MUSIC_PACKAGE, currentMusicPackage())
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_FORCE_RESYNC, force)
                if (!currentLyricInfo.isEmpty) {
                    putExtra(EXTRA_LYRIC_JSON, currentLyricInfo.toJson())
                    putExtra(EXTRA_POSITION, currentPosition)
                    putExtra(EXTRA_OFFSET, currentLyricInfo.offset)
                    putExtra(EXTRA_SYNC_ADVANCE, effectiveSyncAdvanceMs())
                }
            }
            sendBroadcast(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send lyric broadcast", e)
        }
    }

    private fun sendLyricDataToSystemUI(
        lyricInfo: LyricInfo,
        title: String,
        artist: String,
        force: Boolean = false
    ) {
        if (!FocusPreferences.isFocusEnabled(this) || FocusPreferences.isAodchangeEnabled(this)) {
            return
        }
        val syncAdvanceMs = effectiveSyncAdvanceMs()
        val lyricJson = lyricInfo.toJson()
        val currentLine = lyricInfo.getCurrentLine(currentPosition, syncAdvanceMs)
        currentSingleLineOnly = currentLine != null &&
            isAiTranslationPending(lyricInfo, currentPosition, syncAdvanceMs)
        val currentLyricText: String
        val secondLineText: String
        val lineTranslation: String?
        if (currentLine == null && title.isNotBlank()) {
            // 还没到第一句歌词，显示首行歌词
            currentLyricText = currentLyricInfo.lines.firstOrNull()?.text?.ifBlank { title } ?: title
            secondLineText = currentLyricInfo.lines.firstOrNull()?.translation
                ?: currentLyricInfo.lines.getOrNull(1)?.text
                ?: artist
            lineTranslation = currentLyricInfo.lines.firstOrNull()?.translation
        } else {
            currentLyricText = currentLine?.text?.takeIf { it.isNotBlank() } ?: "\u266A"
            lineTranslation = lyricInfo.getCurrentTranslation(currentPosition, syncAdvanceMs)
            secondLineText = if (currentSingleLineOnly) "" else lyricInfo.getSecondLineText(
                currentPosition,
                syncAdvanceMs,
                lyricNotificationManager.buildSongSubtitle(title, artist)
            )
        }
        lyricNotificationManager.sendLyricData(
            lyricJson = lyricJson,
            position = currentPosition,
            isPlaying = isPlaying,
            title = title,
            artist = artist,
            offset = lyricInfo.offset,
            lyricText = currentLyricText,
            secondLineText = secondLineText,
            lineTranslation = lineTranslation,
            musicPackage = currentMusicPackage(),
            forceResync = force
        )
        sendLyricDataBroadcastToSystemUI(
            lyricJson = lyricJson,
            position = currentPosition,
            isPlaying = isPlaying,
            title = title,
            artist = artist,
            offset = lyricInfo.offset,
            syncAdvanceMs = syncAdvanceMs,
            lyricText = currentLyricText,
            secondLineText = secondLineText,
            lineTranslation = lineTranslation,
            musicPackage = currentMusicPackage(),
            forceResync = force
        )
    }

    /** 广播完整歌词数据到 SystemUI，由 SystemUI（uid=1000）发送焦点通知绕过认证 */
    private fun sendLyricDataBroadcastToSystemUI(
        lyricJson: String,
        position: Long,
        isPlaying: Boolean,
        title: String,
        artist: String,
        offset: Long,
        syncAdvanceMs: Long,
        lyricText: String,
        secondLineText: String,
        lineTranslation: String?,
        musicPackage: String,
        forceResync: Boolean
    ) {
        try {
            val intent = Intent(ACTION_LYRIC_DATA).apply {
                setPackage(PACKAGE_SYSTEMUI)
                putExtra(EXTRA_LYRIC_JSON, lyricJson)
                putExtra(EXTRA_POSITION, position)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_OFFSET, offset)
                putExtra(EXTRA_SYNC_ADVANCE, syncAdvanceMs)
                putExtra(EXTRA_LYRIC_TEXT, lyricText)
                putExtra(EXTRA_SECOND_LINE, secondLineText)
                putExtra(EXTRA_SINGLE_LINE_ONLY, currentSingleLineOnly)
                putExtra(EXTRA_LINE_TRANSLATION, lineTranslation)
                putExtra(EXTRA_MUSIC_PACKAGE, musicPackage)
                putExtra(EXTRA_FORCE_RESYNC, forceResync)
                // 每次歌词广播都携带当前取色/背景样式，SystemUI 渲染时始终拿到最新专辑取色
                FocusPreferences.fillStyleExtras(this, this@LyricService)
            }
            sendBroadcast(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send lyric data to SystemUI", e)
        }
    }

    private fun extractAndSaveAlbumColor(bitmap: Bitmap?, forceNotify: Boolean = false) {
        val monetEnabled = FocusPreferences.isMonetDynamicColorEnabled(this)
        val textExtractionEnabled = FocusPreferences.isTextColorExtractionEnabled(this)
        val colorModeEnabled = FocusPreferences.isColorModeEnabled(this)
        val customAodAlbum = FocusPreferences.isCustomAodLayout(this) &&
            FocusPreferences.getCustomAodColorMode(this) == FocusPreferences.CUSTOM_AOD_COLOR_ALBUM
        val albumBackground = FocusPreferences.getFocusBackground(this) == FocusPreferences.BACKGROUND_ALBUM
        if (!monetEnabled && !textExtractionEnabled && !customAodAlbum && !albumBackground) {
            FocusPreferences.clearExtractedTextColor(this)
            return
        }
        val previous = FocusPreferences.getExtractedTextColor(this)
        val previousBg = FocusPreferences.getExtractedBgColor(this)
        val previousAccent = FocusPreferences.getExtractedAccentColor(this)
        val art = bitmap ?: AlbumArtLoader.load(this, MusicMonitorService.currentMetadata)
        if (colorModeEnabled && (monetEnabled || textExtractionEnabled)) {
            val distinct = AlbumColorExtractor.extractDistinctColors(art)
            if (distinct == null) {
                if (previous != null || previousBg != null || previousAccent != null || forceNotify) {
                    FocusPreferences.clearExtractedTextColor(this)
                    publishAlbumColorUpdate()
                }
                return
            }
            if (distinct.primaryText == previous && distinct.background == previousBg &&
                distinct.accent == previousAccent && !forceNotify
            ) {
                return
            }
            FocusPreferences.setExtractedDistinctColors(this, distinct)
        } else if (monetEnabled) {
            val scheme = AlbumColorExtractor.extractMonetScheme(art)
            if (scheme == null) {
                if (previous != null || previousBg != null || previousAccent != null || forceNotify) {
                    FocusPreferences.clearExtractedTextColor(this)
                    publishAlbumColorUpdate()
                }
                return
            }
            if (scheme.primaryText == previous && scheme.background == previousBg &&
                scheme.accent == previousAccent && !forceNotify
            ) {
                return
            }
            FocusPreferences.setExtractedMonetScheme(this, scheme)
        } else {
            val colors = AlbumColorExtractor.extractLyricColors(art)
            if (colors == null) {
                if (previous != null || previousBg != null || previousAccent != null || forceNotify) {
                    FocusPreferences.clearExtractedTextColor(this)
                    publishAlbumColorUpdate()
                }
                return
            }
            if (colors.accent == previous && colors.backgroundEstimate == previousBg &&
                colors.accent == previousAccent && !forceNotify
            ) {
                return
            }
            FocusPreferences.setExtractedColors(this, colors.accent, colors.backgroundEstimate)
        }
        publishAlbumColorUpdate()
    }

    private fun publishAlbumColorUpdate() {
        FocusPreferences.notifyStyleSettingsChanged(this)
        if (isPlaying && currentTitle.isNotBlank()) {
            resyncFocusState()
        }
    }

    private fun scheduleAlbumArtRetry() {
        if (!FocusPreferences.shouldExtractAlbumColors(this)) return
        albumArtRetryJob?.cancel()
        albumArtRetryJob = serviceScope.launch {
            for (attempt in 0 until 6) {
                delay(400L * (attempt + 1))
                val metadata = MusicMonitorService.currentMetadata ?: continue
                val art = AlbumArtLoader.load(this@LyricService, metadata) ?: continue
                val artKey = AlbumArtLoader.artKey(metadata).ifBlank {
                    "${currentTitle}|${currentArtist}"
                }
                if (artKey == currentAlbumArtKey &&
                    FocusPreferences.getExtractedTextColor(this@LyricService) != null
                ) {
                    return@launch
                }
                currentAlbumArtKey = artKey
                currentAlbumArt = art
                extractAndSaveAlbumColor(art, forceNotify = true)
                return@launch
            }
        }
    }

    private fun clearAlbumColorForNewSong() {
        if (!FocusPreferences.shouldExtractAlbumColors(this)) return
        FocusPreferences.clearExtractedTextColor(this)
        publishAlbumColorUpdate()
    }

    private fun currentMusicPackage(): String {
        return MusicMonitorService.currentController?.packageName ?: ""
    }

    private fun isCurrentAppAllowed(): Boolean {
        return FocusPreferences.isPackageAllowed(this, currentMusicPackage())
    }

    private fun clearLyricStateForBlockedApp() {
        fetchLyricJob?.cancel()
        fetchLyricJob = null
        lyricGeneration++
        stopLyricUpdate()
        stopRealtimeBridges()
        currentTitle = ""
        currentArtist = ""
        currentAlbumArt = null
        currentAlbumArtKey = ""
        lastFetchRequestTitle = ""
        lastFetchRequestArtist = ""
        currentLyricInfo = LyricInfo.EMPTY
        currentLyricSourceHit = ""
        currentLyricSongLabel = ""
        currentFetchedLyricTitle = ""
        currentFetchedLyricArtist = ""
        currentFetchedLyricAlbum = ""
        currentLyricHasTranslation = false
        currentLyricFromAi = false
        resetBroadcastCache()
        lyricNotificationManager.cancelNotification()
        lyricNotificationManager.sendPlaybackState(false)
        Log.d(TAG, "Cleared lyric state for non-whitelisted app: ${currentMusicPackage()}")
    }

    private fun clearLyricStateForStoppedApp() {
        fetchLyricJob?.cancel()
        fetchLyricJob = null
        lyricGeneration++
        stopLyricUpdate()
        stopRealtimeBridges()
        isPlaying = false
        currentTitle = ""
        currentArtist = ""
        currentAlbumArt = null
        currentAlbumArtKey = ""
        lastFetchRequestTitle = ""
        lastFetchRequestArtist = ""
        currentLyricInfo = LyricInfo.EMPTY
        currentLyricSourceHit = ""
        currentLyricSongLabel = ""
        currentFetchedLyricTitle = ""
        currentFetchedLyricArtist = ""
        currentFetchedLyricAlbum = ""
        currentLyricHasTranslation = false
        currentLyricFromAi = false
        resetBroadcastCache()
        lyricNotificationManager.updateForegroundNotification(title = "", artist = "", isPlaying = false)
        lyricNotificationManager.sendPlaybackState(false)
        Log.d(TAG, "Cleared lyric state: no active music session")
    }

    override fun onSessionChanged(controller: MediaController?) {
        Log.d(TAG, "Session changed: ${controller?.packageName}")
        if (controller == null) {
            clearLyricStateForStoppedApp()
            return
        }
        if (!FocusPreferences.isPackageAllowed(this, controller.packageName)) {
            clearLyricStateForBlockedApp()
            return
        }
        val state = controller.playbackState
        currentPosition = if (state != null) {
            extrapolatePlaybackPosition(state)
        } else {
            0L
        }
        lastUpdateTime = System.currentTimeMillis()
        isPlaying = state?.state == PlaybackState.STATE_PLAYING

        val metadata = controller.metadata ?: MusicMonitorService.currentMetadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        if (title.isNotBlank() && (title != currentTitle || artist != currentArtist)) {
            onTrackChanged(title, artist)
            val artKey = metadata?.let { AlbumArtLoader.artKey(it) }.orEmpty()
            if (artKey.isNotBlank() && artKey != currentAlbumArtKey && metadata != null) {
                currentAlbumArtKey = artKey
                currentAlbumArt = AlbumArtLoader.load(this, metadata)
                extractAndSaveAlbumColor(currentAlbumArt, forceNotify = true)
            }
        } else if (title.isNotBlank()) {
            currentTitle = title
            currentArtist = artist
        }
    }

    override fun onMetadataChanged(metadata: MediaMetadata?) {
        Log.d(TAG, "Metadata changed")
        if (!isCurrentAppAllowed()) {
            clearLyricStateForBlockedApp()
            return
        }
        if (metadata == null) {
            fetchLyricJob?.cancel()
            fetchLyricJob = null
            lyricGeneration++
            currentTitle = ""
            currentArtist = ""
            currentAlbumArt = null
            currentAlbumArtKey = ""
            clearLyricResult()
            lastBroadcastLyric = ""
            lastBroadcastSecond = ""
            lyricNotificationManager.cancelNotification()
            lyricNotificationManager.sendPlaybackState(false)
            return
        }

        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val artKey = AlbumArtLoader.artKey(metadata)
        val songChanged = title != currentTitle || artist != currentArtist
        val artChanged = artKey.isNotBlank() && artKey != currentAlbumArtKey

        if (songChanged) {
            onTrackChanged(title, artist)
        }

        if (songChanged || artChanged) {
            currentAlbumArtKey = artKey
            currentAlbumArt = AlbumArtLoader.load(this, metadata)
            extractAndSaveAlbumColor(currentAlbumArt, forceNotify = songChanged || artChanged)
            if (currentAlbumArt == null && FocusPreferences.shouldExtractAlbumColors(this)) {
                scheduleAlbumArtRetry()
            }
        }

        currentPosition = MusicMonitorService.currentController?.playbackState?.let { state ->
            extrapolatePlaybackPosition(state)
        } ?: 0L
        lastUpdateTime = System.currentTimeMillis()
    }

    override fun onPlaybackStateChanged(state: PlaybackState?) {
        Log.d(TAG, "Playback state changed: ${state?.state}")
        if (!isCurrentAppAllowed()) {
            clearLyricStateForBlockedApp()
            return
        }
        if (state == null) {
            clearLyricStateForStoppedApp()
            return
        }
        // 播放状态变化时做一次元数据一致性检查（部分网络源切歌只推 playback）
        if (ensureTrackMatchesMonitor()) {
            isPlaying = state.state == PlaybackState.STATE_PLAYING
            lyricNotificationManager.sendPlaybackState(isPlaying)
            if (isPlaying) startLyricUpdate() else stopLyricUpdate()
            return
        }
        currentPosition = extrapolatePlaybackPosition(state)
        lastUpdateTime = System.currentTimeMillis()
        isPlaying = state.state == PlaybackState.STATE_PLAYING

        lyricNotificationManager.sendPlaybackState(isPlaying)

        if (isPlaying) {
            startLyricUpdate()
            if (currentLyricInfo.isEmpty && currentTitle.isNotBlank()) {
                if (fetchLyricJob?.isActive != true) {
                    if (lastFetchRequestTitle != currentTitle || lastFetchRequestArtist != currentArtist) {
                        fetchLyric(currentTitle, currentArtist)
                    } else {
                        sendNoLyricStateToSystemUI(currentTitle, currentArtist)
                    }
                }
            }
        } else {
            stopLyricUpdate()
            lyricNotificationManager.updateForegroundNotification(
                title = currentTitle,
                artist = currentArtist,
                isPlaying = false
            )
        }
    }

    /**
     * 统一切歌处理：立刻取消旧请求、清空旧歌词并推送占位，再拉取新歌词。
     * 网络源与本地源走同一路径。
     */
    private fun onTrackChanged(newTitle: String, newArtist: String) {
        Log.i(TAG, "onTrackChanged: '$currentTitle'/'$currentArtist' -> '$newTitle'/'$newArtist'")
        currentTitle = newTitle
        currentArtist = newArtist
        fetchLyricJob?.cancel()
        fetchLyricJob = null
        lyricGeneration++
        clearLyricResult()
        currentPosition = MusicMonitorService.currentController?.playbackState?.let { state ->
            extrapolatePlaybackPosition(state)
        } ?: 0L
        lastUpdateTime = System.currentTimeMillis()
        currentPlaybackPositionMs = currentPosition
        lastProgressPositionMs = currentPosition
        MusicMonitorService.currentController?.metadata?.let { meta ->
            val key = buildTrackKey(meta, newTitle, newArtist)
            if (key.isNotBlank()) lastTrackKey = key
        }
        resetBroadcastCache()
        clearAlbumColorForNewSong()

        // 立刻推送 loading/空歌词，避免接收端残留上一首
        val clearSeq = lyricGeneration
        if (aodchangeRenderMode) {
            try {
                externalLyricPusher.clear(newTitle, newArtist, seq = clearSeq)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear external lyric on song change", e)
            }
        } else {
            sendLoadingStateToSystemUI(newTitle, newArtist)
        }

        fetchLyric(newTitle, newArtist)
    }

    /** @return true 表示已触发切歌处理，调用方应中止后续旧曲逻辑 */
    private fun ensureTrackMatchesMonitor(forceKeyRecheck: Boolean = false): Boolean {
        val metadata = MusicMonitorService.currentController?.metadata
            ?: MusicMonitorService.currentMetadata
            ?: return false
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val trackKey = buildTrackKey(metadata, title, artist)

        val keyChanged = trackKey.isNotBlank() && lastTrackKey.isNotBlank() && trackKey != lastTrackKey
        if (keyChanged) {
            Log.d(TAG, "Track key changed: $lastTrackKey -> $trackKey (title='$title')")
            lastTrackKey = trackKey
            if (title.isNotBlank()) {
                onTrackChanged(title, artist)
            } else {
                // ID 已变但 title 尚未到位：先停旧请求并清外部残留
                fetchLyricJob?.cancel()
                fetchLyricJob = null
                lyricGeneration++
                clearLyricResult()
                resetBroadcastCache()
                if (aodchangeRenderMode) {
                    try {
                        externalLyricPusher.clear(currentTitle, currentArtist, seq = lyricGeneration)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to clear external lyric on key change", e)
                    }
                }
            }
            return true
        }
        if (trackKey.isNotBlank()) {
            lastTrackKey = trackKey
        }

        if (title.isBlank()) return false
        if (title != currentTitle || artist != currentArtist) {
            onTrackChanged(title, artist)
            return true
        }
        if (forceKeyRecheck) {
            // 进度回退触发的再检查：刷新 lastTrackKey，便于下一轮比对
            if (trackKey.isNotBlank()) lastTrackKey = trackKey
        }
        return false
    }

    private fun buildTrackKey(metadata: MediaMetadata, title: String, artist: String): String {
        val mediaId = metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.trim().orEmpty()
        if (mediaId.isNotBlank()) return "mid:$mediaId"
        val pkg = currentMusicPackage()
        val resolved = PlayingSongIdResolver.resolve(
            packageName = pkg,
            metadata = metadata,
            focusMediaJsons = MusicMonitorService.focusMediaJsonForPackage(pkg),
            expectedTitle = title,
        )
        if (resolved != null && resolved.hasDirectKey()) {
            return "p:${resolved.platform}:${resolved.songId}:${resolved.songMid.orEmpty()}"
        }
        if (title.isBlank()) return ""
        return "t:$title|$artist"
    }

    private fun isStaleLyricFetch(generation: Int, title: String, artist: String): Boolean {
        return generation != lyricGeneration || title != currentTitle || artist != currentArtist
    }

    private fun fetchLyric(title: String, artist: String) {
        fetchLyricJob?.cancel()
        stopRealtimeBridges()
        handleSongSwitchForAi()

        if (title.isEmpty() || !isCurrentAppAllowed()) {
            currentLyricInfo = LyricInfo.EMPTY
            return
        }

        lastFetchRequestTitle = title
        lastFetchRequestArtist = artist
        val generation = ++lyricGeneration

        val source = FocusPreferences.getLyricSource(this)

        if (source == FocusPreferences.LYRIC_SOURCE_SUPERLYRIC) {
            superLyricBridge.start("SuperLyric", title, artist, "", superLyricCb)
            return
        }
        if (source == FocusPreferences.LYRIC_SOURCE_LYRICON) {
            lyriconBridge.start(lyriconCb)
            return
        }
        if (source == FocusPreferences.LYRIC_SOURCE_LYRICINFO) {
            fetchFromLyricInfo(title, artist, generation)
            return
        }

        fetchLyricJob = serviceScope.launch {
            try {
                val pkg = currentMusicPackage()
                val metadata = MusicMonitorService.currentMetadata
                val resolvedId = PlayingSongIdResolver.resolve(
                    packageName = pkg,
                    metadata = metadata,
                    focusMediaJsons = MusicMonitorService.focusMediaJsonForPackage(pkg),
                    expectedTitle = title,
                )
                if (resolvedId != null) {
                    Log.d(
                        TAG,
                        "Resolved platform song id: ${resolvedId.platform}:" +
                            "id=${resolvedId.songId} mid=${resolvedId.songMid}"
                    )
                } else {
                    Log.d(TAG, "No trusted platform song id for '$title', will search by name")
                }
                var lyricInfo = lyricManager.fetchLyric(
                    title,
                    artist,
                    musicPackage = pkg,
                    platformSongId = resolvedId,
                )
                // 拉取期间 focus 通知可能才追上新歌：若出现匹配新 title 的 id，且与本次直拉 id 不同，丢弃结果并重拉
                ensureActive()
                if (isStaleLyricFetch(generation, title, artist)) {
                    Log.d(TAG, "Discard stale lyric result for '$title' (gen=$generation current=$lyricGeneration)")
                    return@launch
                }
                val refreshedId = PlayingSongIdResolver.resolve(
                    packageName = pkg,
                    metadata = MusicMonitorService.currentMetadata,
                    focusMediaJsons = MusicMonitorService.focusMediaJsonForPackage(pkg),
                    expectedTitle = currentTitle,
                )
                val idChangedDuringFetch = refreshedId != null &&
                    refreshedId.hasDirectKey() &&
                    (
                        resolvedId == null ||
                            refreshedId.songId != resolvedId.songId ||
                            refreshedId.songMid != resolvedId.songMid
                        )
                if (idChangedDuringFetch) {
                    Log.i(
                        TAG,
                        "Focus song id ready/updated during fetch: " +
                            "${resolvedId?.songId} -> ${refreshedId?.songId}, refetch by id"
                    )
                    if (isStaleLyricFetch(generation, title, artist)) return@launch
                    lyricInfo = lyricManager.fetchLyric(
                        currentTitle,
                        currentArtist,
                        musicPackage = pkg,
                        platformSongId = refreshedId,
                    )
                }
                ensureActive()
                if (isStaleLyricFetch(generation, title, artist)) {
                    Log.d(TAG, "Discard stale lyric result for '$title' (gen=$generation current=$lyricGeneration)")
                    return@launch
                }
                val applyTitle = currentTitle
                val applyArtist = currentArtist
                if (lyricInfo != null && !lyricInfo.isEmpty) {
                    applyLyricResult(lyricInfo, applyTitle, applyArtist)
                    // AI 后处理放到独立 job：切歌时 fetchLyricJob 被取消也不影响它跑完进缓存
                    startAiPostProcess(lyricInfo, applyTitle, applyArtist)
                } else {
                    if (isStaleLyricFetch(generation, applyTitle, applyArtist)) return@launch
                    clearLyricResult()
                    sendNoLyricStateToSystemUI(applyTitle, applyArtist, force = true)
                    Log.d(TAG, "No lyric found")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isStaleLyricFetch(generation, title, artist)) return@launch
                Log.e(TAG, "Fetch lyric error", e)
                clearLyricResult()
                sendNoLyricStateToSystemUI(title, artist, force = true)
            }
        }
    }

    private fun applyLyricResult(lyricInfo: LyricInfo, title: String, artist: String, restartTicker: Boolean = true) {
        if (title != currentTitle || artist != currentArtist) {
            Log.d(TAG, "applyLyricResult ignored stale: expected='$title'/'$artist' current='$currentTitle'/'$currentArtist'")
            return
        }
        currentLyricInfo = lyricInfo
        currentLyricSourceHit = lyricInfo.source
        currentLyricSongLabel = listOf(title, artist)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { title }
        currentFetchedLyricTitle = lyricInfo.title
        currentFetchedLyricArtist = lyricInfo.artist
        currentFetchedLyricAlbum = lyricInfo.album
        currentLyricHasTranslation = lyricInfo.lines.any { it.translation != null }
        currentLyricFromAi = lyricInfo.source.contains("AI翻译")
        currentPosition = MusicMonitorService.currentController?.playbackState?.let { state ->
            extrapolatePlaybackPosition(state)
        } ?: 0L
        lastUpdateTime = System.currentTimeMillis()
        resetBroadcastCache()
        sendLyricDataToSystemUI(currentLyricInfo, currentTitle, currentArtist, force = true)
        updateNotification()
        if (restartTicker) restartLyricTickerIfPlaying()
        Log.d(TAG, "Lyric loaded: ${lyricInfo.lines.size} lines, source=${lyricInfo.source}, first=${lyricInfo.lines.firstOrNull()?.text?.take(20)}")
    }

    private fun fetchFromLyricInfo(title: String, artist: String, generation: Int = lyricGeneration) {
        fetchLyricJob = serviceScope.launch {
            try {
                val metadata = MusicMonitorService.currentMetadata ?: return@launch
                val lyricInfoJson = metadata.getString("lyricInfo") ?: return@launch
                val root = org.json.JSONObject(lyricInfoJson)
                val lyricText = root.optString("lyric", "")
                if (lyricText.isBlank()) return@launch
                val songName = root.optString("songName", title)
                val songArtist = root.optString("artist", artist)
                // 校验歌词是否匹配当前播放的歌曲，避免切歌后显示旧歌词
                if (title.isNotBlank() && songName.isNotBlank()) {
                    val titleMatch = title.equals(songName, ignoreCase = true) ||
                        title.replace(" ", "").equals(songName.replace(" ", ""), ignoreCase = true) ||
                        songName.contains(title, ignoreCase = true) ||
                        title.contains(songName, ignoreCase = true)
                    if (!titleMatch) {
                        Log.d(TAG, "LyricInfo song mismatch: expected='$title', got='$songName', retrying in 500ms")
                        clearLyricResult()
                        kotlinx.coroutines.delay(500L)
                        ensureActive()
                        if (isStaleLyricFetch(generation, title, artist)) return@launch
                        val retryMetadata = MusicMonitorService.currentMetadata
                        if (retryMetadata != null) {
                            val retryJson = retryMetadata.getString("lyricInfo")
                            if (retryJson != null) {
                                val retryRoot = org.json.JSONObject(retryJson)
                                val retryName = retryRoot.optString("songName", "")
                                val retryMatch = title.equals(retryName, ignoreCase = true) ||
                                    title.replace(" ", "").equals(retryName.replace(" ", ""), ignoreCase = true) ||
                                    retryName.contains(title, ignoreCase = true) ||
                                    title.contains(retryName, ignoreCase = true)
                                if (!retryMatch) {
                                    Log.d(TAG, "LyricInfo retry still mismatch: expected='$title', got='$retryName'")
                                    return@launch
                                }
                                if (isStaleLyricFetch(generation, title, artist)) return@launch
                                return@launch parseAndApplyLyricInfo(retryRoot, title, artist)
                            }
                        }
                        return@launch
                    }
                }
                if (isStaleLyricFetch(generation, title, artist)) return@launch
                parseAndApplyLyricInfo(root, title, artist)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "LyricInfo parse error", e)
            }
        }
    }

    private fun parseAndApplyLyricInfo(root: org.json.JSONObject, title: String, artist: String) {
        try {
            // 防止切歌后旧协程的解析结果覆盖新歌词
            if (currentTitle.isNotBlank() && title.isNotBlank() &&
                currentTitle != title && !currentTitle.contains(title, ignoreCase = true)) {
                Log.d(TAG, "LyricInfo stale result ignored: current='$currentTitle', expected='$title'")
                return
            }
            val lyricText = root.optString("lyric", "")
            val songName = root.optString("songName", title)
            val songArtist = root.optString("artist", artist)
            val lyricInfo = com.leowalk.LyricFocus.lyric.LrcParser.parse(lyricText)
            if (lyricInfo.lines.size < 2) return
            val result = lyricInfo.copy(
                title = songName,
                artist = songArtist,
                source = "LyricInfo"
            )
            applyLyricResult(result, songName, songArtist)
            Log.d(TAG, "LyricInfo loaded: ${result.lines.size} lines")
            for (i in 0 until minOf(5, result.lines.size)) {
                Log.d(TAG, "LyricInfo line[$i]: text='${result.lines[i].text.take(40)}' trans='${result.lines[i].translation?.take(40) ?: ""}' time=${result.lines[i].time}")
            }
            // Dump raw lines around the timestamp range to debug parsing
            val rawAround = lyricText.lines().filter { it.contains("[00:06") || it.contains("[00:07") }
            for (rl in rawAround.take(6)) {
                Log.d(TAG, "LyricInfo raw: $rl")
            }
        } catch (e: Exception) {
            Log.e(TAG, "LyricInfo parse error", e)
        }
    }

    private fun clearLyricResult() {
        currentLyricInfo = LyricInfo.EMPTY
        currentLyricSourceHit = ""
        currentLyricSongLabel = ""
        currentFetchedLyricTitle = ""
        currentFetchedLyricArtist = ""
        currentFetchedLyricAlbum = ""
        currentLyricHasTranslation = false
        currentLyricFromAi = false
        currentLiveLyricText = ""
        currentLiveLyricSecond = ""
    }

    private val superLyricCb = object : com.leowalk.LyricFocus.lyric.SuperLyricBridge.Callback {
        private var tickerStarted = false

        override fun onLineReceived(lineText: String, lineTranslation: String?, accumulatedLyricInfo: LyricInfo) {
            if (lineText.isBlank()) return
            // 校验歌词来源是否匹配当前播放歌曲，防止切歌后旧 Bridge 回调残留
            if (currentTitle.isNotBlank() && accumulatedLyricInfo.title.isNotBlank()) {
                val match = currentTitle.equals(accumulatedLyricInfo.title, ignoreCase = true) ||
                    currentTitle.replace(" ", "").equals(accumulatedLyricInfo.title.replace(" ", ""), ignoreCase = true) ||
                    accumulatedLyricInfo.title.contains(currentTitle, ignoreCase = true) ||
                    currentTitle.contains(accumulatedLyricInfo.title, ignoreCase = true)
                if (!match) {
                    Log.d(TAG, "SuperLyric song mismatch ignored: current='$currentTitle', received='${accumulatedLyricInfo.title}'")
                    return
                }
            }
            Log.d(TAG, "SuperLyric line: $lineText, hasTrans=${lineTranslation != null}, totalLines=${accumulatedLyricInfo.lines.size}")
            applyLyricResult(accumulatedLyricInfo, currentTitle, currentArtist, restartTicker = !tickerStarted)
            tickerStarted = true
        }

        override fun onStop() {
            Log.d(TAG, "SuperLyric onStop, totalLines=${currentLyricInfo.lines.size}")
            tickerStarted = false
            stopLyricUpdate()
        }
    }

    private val lyriconCb = object : com.leowalk.LyricFocus.lyric.LyriconBridge.Callback {
        override fun onSongReceived(lyricInfo: LyricInfo) {
            if (lyricInfo.lines.isEmpty()) return
            // 校验歌词来源是否匹配当前播放歌曲，防止切歌后旧 Bridge 回调残留
            if (currentTitle.isNotBlank() && lyricInfo.title.isNotBlank()) {
                val match = currentTitle.equals(lyricInfo.title, ignoreCase = true) ||
                    currentTitle.replace(" ", "").equals(lyricInfo.title.replace(" ", ""), ignoreCase = true) ||
                    lyricInfo.title.contains(currentTitle, ignoreCase = true) ||
                    currentTitle.contains(lyricInfo.title, ignoreCase = true)
                if (!match) {
                    Log.d(TAG, "Lyricon song mismatch ignored: current='$currentTitle', received='${lyricInfo.title}'")
                    return
                }
            }
            Log.d(TAG, "Lyricon song: ${lyricInfo.title}, ${lyricInfo.lines.size} lines")
            val applyTitle = lyricInfo.title.ifBlank { currentTitle }
            val applyArtist = lyricInfo.artist.ifBlank { currentArtist }
            applyLyricResult(lyricInfo, applyTitle, applyArtist)
            applyAiToRealtimeLyric(lyricInfo, applyTitle, applyArtist)
        }

        override fun onStop() {
            stopLyricUpdate()
        }
    }

    /** Lyricon 桥接回调不走 fetchLyric 的 AI 后处理，这里补一次；同一首歌多次回调按 key 去重 */
    private fun applyAiToRealtimeLyric(lyricInfo: LyricInfo, title: String, artist: String) {
        val aiTranslate = FocusPreferences.isAiTranslateEnabled(this)
        val aiPolish = FocusPreferences.isAiPolishEnabled(this)
        if (!aiTranslate && !aiPolish) return
        if (title != currentTitle || artist != currentArtist) {
            Log.d(TAG, "Lyricon AI skipped: title mismatch '$title/$artist' vs '$currentTitle/$currentArtist'")
            return
        }
        val key = "$title|$artist|${lyricInfo.lines.size}|${lyricInfo.lines.firstOrNull()?.text}|$aiTranslate|$aiPolish"
        if (key == lyriconAiKey) {
            Log.d(TAG, "Lyricon AI skipped: same song key already processed")
            return
        }
        lyriconAiKey = key
        startAiPostProcess(lyricInfo, title, artist)
    }

    private fun stopRealtimeBridges() {
        superLyricBridge.stop()
        if (::lyriconBridge.isInitialized) lyriconBridge.stop()
    }

    /**
     * 切歌处理：间隔小于设置阈值时取消上一首还在跑的 AI 请求（省 token）；
     * 停留够久则让它跑完——结果由 translator 写进磁盘缓存，切回来能秒出。
     */
    private fun handleSongSwitchForAi() {
        val now = SystemClock.elapsedRealtime()
        val previousStart = lastSongStartMs
        lastSongStartMs = now
        val job = aiProcessJob ?: return
        if (!job.isActive) return
        val threshold = FocusPreferences.getAiFastSwitchCancelMs(this)
        val gap = now - previousStart
        if (previousStart > 0L && gap < threshold) {
            Log.i(TAG, "Fast switch after ${gap}ms (< ${threshold}ms): cancel in-flight AI")
            job.cancel()
            aiProcessJob = null
        } else {
            Log.i(TAG, "Song stayed ${gap}ms (>= ${threshold}ms): let AI finish and cache")
        }
    }

    /**
     * AI 后处理独立成一个 job：不属于 fetchLyricJob，切歌取消由 [handleSongSwitchForAi] 决定，
     * 因此「停留够久」的请求能完整跑完并落缓存；结果是否应用由 applyLyricResult 的 title 校验兜底。
     */
    private fun startAiPostProcess(lyricInfo: LyricInfo, title: String, artist: String) {
        val aiTranslate = FocusPreferences.isAiTranslateEnabled(this)
        val aiPolish = FocusPreferences.isAiPolishEnabled(this)
        if (!aiTranslate && !aiPolish) return
        Log.i(TAG, "AI post-process start: title=$title lines=${lyricInfo.lines.size} translate=$aiTranslate polish=$aiPolish")
        aiProcessJob = serviceScope.launch {
            try {
                var result = lyricInfo
                if (aiTranslate) {
                    val translated = lyricManager.translateWithAi(result, title, artist)
                    if (translated !== result) {
                        applyLyricResult(translated, title, artist, restartTicker = false)
                        result = translated
                    }
                }
                if (aiPolish) {
                    val polished = lyricManager.polishWithAi(result, title, artist)
                    if (polished !== result) {
                        applyLyricResult(polished, title, artist, restartTicker = false)
                    }
                }
                Log.i(TAG, "AI post-process done: title=$title source=${result.source}")
            } catch (e: CancellationException) {
                Log.i(TAG, "AI post-process cancelled: title=$title")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI post-process failed: title=$title", e)
            }
        }
    }

    private fun sendLoadingStateToSystemUI(title: String, artist: String) {
        if (aodchangeRenderMode) {
            return
        }
        val subtitle = lyricNotificationManager.buildSongSubtitle(title, artist)
        if (FocusPreferences.isShowInShade(this)) {
            lyricNotificationManager.showLoadingNotification(title, artist)
        }
        val loadingText = "\u52a0\u8f7d\u6b4c\u8bcd\u4e2d..."
        val loadingJson = buildSingleLineLyricJson(loadingText)
        pushPlaceholderFocusToSystemUI(
            lyricText = loadingText,
            secondLine = subtitle,
            title = title,
            artist = artist,
            lyricJson = loadingJson
        )
    }

    private fun sendNoLyricStateToSystemUI(title: String, artist: String, force: Boolean = true) {
        if (aodchangeRenderMode) {
            try {
                // 外部渲染：无歌词时结束 loading，推空行（用当前 generation，须 > clear 的 floor）
                externalLyricPusher.push(
                    ExternalLyricProtocol.PushPayload(
                        lyricLine = "",
                        secondLine = "",
                        timeMs = 0L,
                        title = title,
                        artist = artist,
                        musicPackage = currentMusicPackage(),
                        playing = isPlaying,
                        loading = false,
                        seq = lyricGeneration,
                        ctx = JSONObject().put("idx", -1).put("lines", JSONArray())
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to push no-lyric external state", e)
            }
            return
        }
        if (FocusPreferences.isShowInShade(this)) {
            lyricNotificationManager.showNoLyricNotification(title, artist)
        }
        val noLyricText = title.ifBlank { "\u6682\u65e0\u6b4c\u8bcd" }
        val noLyricSecond = artist.ifBlank { lyricNotificationManager.buildSongSubtitle(title, artist) }
        val noLyricJson = buildSingleLineLyricJson(noLyricText)
        pushPlaceholderFocusToSystemUI(
            lyricText = noLyricText,
            secondLine = noLyricSecond,
            title = title,
            artist = artist,
            lyricJson = noLyricJson
        )
    }

    /** ???/????????????????????????? */
    private fun pushPlaceholderFocusToSystemUI(
        lyricText: String,
        secondLine: String,
        title: String,
        artist: String,
        lyricJson: String,
        position: Long = currentPosition
    ) {
        if (!FocusPreferences.isFocusEnabled(this)) {
            return
        }
        refreshPlaybackFromMonitor()
        lyricNotificationManager.sendPlaybackState(isPlaying)
        resetBroadcastCache()
        lyricNotificationManager.sendLyricData(
            lyricJson = lyricJson,
            position = position,
            isPlaying = isPlaying,
            title = title,
            artist = artist,
            lyricText = lyricText,
            secondLineText = secondLine,
            lineTranslation = null,
            musicPackage = currentMusicPackage(),
            forceResync = true
        )
        sendLyricDataBroadcastToSystemUI(
            lyricJson = lyricJson,
            position = position,
            isPlaying = isPlaying,
            title = title,
            artist = artist,
            offset = 0L,
            syncAdvanceMs = effectiveSyncAdvanceMs(),
            lyricText = lyricText,
            secondLineText = secondLine,
            lineTranslation = null,
            musicPackage = currentMusicPackage(),
            forceResync = true
        )
        lastBroadcastLyric = lyricText
        lastBroadcastSecond = secondLine
    }

    private fun buildSingleLineLyricJson(text: String): String {
        return JSONArray()
            .put(JSONObject().put("time", 0).put("text", text))
            .toString()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "LyricService onDestroy")
        isServiceRunning = false

        stopLyricUpdate()
        albumArtRetryJob?.cancel()
        stopRealtimeBridges()
        aodchangeSyncRunnable?.let { handler.removeCallbacks(it) }
        aodchangeSyncRunnable = null

        try {
            unregisterReceiver(alarmReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister alarm receiver", e)
        }

        try {
            unregisterReceiver(resyncReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister resync receiver", e)
        }

        try {
            unregisterReceiver(settingsReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unregister settings receiver", e)
        }

        fetchLyricJob?.cancel()
        fetchLyricJob = null
        MusicMonitorService.removeListener(this)
        lyricNotificationManager.cancelNotification()
        lyricNotificationManager.sendPlaybackState(false)
    }

}
