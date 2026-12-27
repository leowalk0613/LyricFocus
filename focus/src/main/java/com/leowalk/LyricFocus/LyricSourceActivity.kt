package com.leowalk.LyricFocus

import android.content.Intent
import android.media.MediaMetadata
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.leowalk.LyricFocus.lyric.AiLyricTranslator
import com.leowalk.LyricFocus.lyric.LocalLrcBootstrap
import com.leowalk.LyricFocus.lyric.LyricSourceCatalog
import com.leowalk.LyricFocus.lyric.LyriconCacheCleaner
import com.leowalk.LyricFocus.service.LyricService
import com.leowalk.LyricFocus.service.MusicMonitorService
import com.leowalk.LyricFocus.ui.LyricSourcePicker
import com.leowalk.LyricFocus.ui.Motion
import com.leowalk.LyricFocus.ui.PageTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 歌词源设置页：诊断信息（可折叠）→ 歌词源下拉 → 当前源设置 → 翻译增强。
 *
 * 设计要点：切换源只重建「当前源设置」和「翻译增强」，页面位置不跳；
 * 歌词源名称与说明来自 [LyricSourceCatalog]，新增源只需在那里加一条。
 */
class LyricSourceActivity : AppCompatActivity() {

    private lateinit var tvDebugNotification: TextView
    private lateinit var tvDebugNotifAlbum: TextView
    private lateinit var tvDebugLyricMatch: TextView
    private lateinit var tvDebugLyricAlbum: TextView
    private lateinit var tvDebugSource: TextView
    private lateinit var tvDebugHasTranslation: TextView
    private lateinit var tvDebugFromAi: TextView
    private lateinit var tvDebugLiveLyric: TextView
    private lateinit var tvDebugLiveSecond: TextView
    private lateinit var tvDebugProgress: TextView
    private lateinit var llDebugBody: LinearLayout
    private lateinit var ivDebugToggle: ImageView

    private lateinit var tvSourceDropdown: TextView
    private lateinit var tvSourceDesc: TextView
    private lateinit var llSourceSettings: LinearLayout

    private lateinit var cardAiSettings: View
    private lateinit var cardAiUnavailable: View
    private lateinit var llAiApiBody: LinearLayout
    private lateinit var ivAiApiToggle: ImageView
    private lateinit var switchAiTranslate: MaterialSwitch
    private lateinit var switchAiTranslateAll: MaterialSwitch
    private lateinit var switchAiPolish: MaterialSwitch
    private lateinit var switchAiCache: MaterialSwitch
    private lateinit var tvAiTranslateAllLabel: TextView
    private lateinit var tvAiToken: TextView
    private lateinit var tvAiCache: TextView
    private lateinit var btnAiClearCache: MaterialButton
    private lateinit var etAiBaseUrl: TextInputEditText
    private lateinit var etAiApiKey: TextInputEditText
    private lateinit var etAiApiModel: TextInputEditText
    private lateinit var etAiTargetLanguage: TextInputEditText
    private lateinit var etAiCustomPrompt: TextInputEditText
    private lateinit var tvAiTestResult: TextView
    private lateinit var btnAiTest: MaterialButton
    private lateinit var sliderAiFastSwitch: com.google.android.material.slider.Slider
    private lateinit var tvAiFastSwitchValue: TextView

    private var debugExpanded = true
    private var aiApiExpanded = false
    private var syncingAiSwitches = false

    private val debugHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /** 诊断卡的「实时歌词」每 500ms 刷新一次，仅页面可见时运行 */
    private val liveLyricTicker = object : Runnable {
        override fun run() {
            // 切歌时歌曲信息也要跟着变，不能只在页面重建时刷
            updateSongDebugInfo()
            updateLiveLyric()
            debugHandler.postDelayed(this, 500L)
        }
    }

    private val pickLocalLrcFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            FocusPreferences.setLocalLrcTreeUri(this, uri.toString())
            FocusPreferences.setLocalLrcBootstrapped(this, false)
            LocalLrcBootstrap.ensureReady(this)
            broadcastSettingsChanged(includeLyricSource = true)
            render()
        } catch (_: Exception) {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_lyric_source)
        setupWindowInsets()

        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }

        bindViews()
        bindDebugCard()
        bindPicker()
        bindAiCard()
        render()
    }

    override fun onResume() {
        super.onResume()
        render()
        debugHandler.post(liveLyricTicker)
    }

    override fun finish() {
        PageTransitions.prepareClose(this)
        super.finish()
    }

    override fun onPause() {
        super.onPause()
        debugHandler.removeCallbacks(liveLyricTicker)
    }

    private fun setupWindowInsets() {
        val appBar = findViewById<View>(R.id.app_bar)
        ViewCompat.setOnApplyWindowInsetsListener(appBar) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, view.paddingBottom)
            insets
        }
        ViewCompat.requestApplyInsets(appBar)
        val content = findViewById<View>(R.id.lyric_source_content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, bars.bottom)
            insets
        }
    }

    private fun bindViews() {
        tvDebugNotification = findViewById(R.id.tv_debug_notification)
        tvDebugNotifAlbum = findViewById(R.id.tv_debug_notif_album)
        tvDebugLyricMatch = findViewById(R.id.tv_debug_lyric_match)
        tvDebugLyricAlbum = findViewById(R.id.tv_debug_lyric_album)
        tvDebugSource = findViewById(R.id.tv_debug_source)
        tvDebugHasTranslation = findViewById(R.id.tv_debug_has_translation)
        tvDebugFromAi = findViewById(R.id.tv_debug_from_ai)
        tvDebugLiveLyric = findViewById(R.id.tv_debug_live_lyric)
        tvDebugLiveSecond = findViewById(R.id.tv_debug_live_second)
        tvDebugProgress = findViewById(R.id.tv_debug_progress)
        llDebugBody = findViewById(R.id.ll_debug_body)
        ivDebugToggle = findViewById(R.id.iv_debug_toggle)

        tvSourceDropdown = findViewById(R.id.tv_lyric_source_dropdown)
        tvSourceDesc = findViewById(R.id.tv_source_desc)
        llSourceSettings = findViewById(R.id.ll_source_settings)

        cardAiSettings = findViewById(R.id.card_ai_settings)
        cardAiUnavailable = findViewById(R.id.card_ai_unavailable)
        llAiApiBody = findViewById(R.id.ll_ai_api_body)
        ivAiApiToggle = findViewById(R.id.iv_ai_api_toggle)
        switchAiTranslate = findViewById(R.id.switch_ai_translate)
        switchAiTranslateAll = findViewById(R.id.switch_ai_translate_all)
        switchAiPolish = findViewById(R.id.switch_ai_polish)
        switchAiCache = findViewById(R.id.switch_ai_cache)
        tvAiTranslateAllLabel = findViewById(R.id.tv_ai_translate_all_label)
        tvAiToken = findViewById(R.id.tv_ai_token)
        tvAiCache = findViewById(R.id.tv_ai_cache)
        btnAiClearCache = findViewById(R.id.btn_ai_clear_cache)
        etAiBaseUrl = findViewById(R.id.et_ai_base_url)
        etAiApiKey = findViewById(R.id.et_ai_api_key)
        etAiApiModel = findViewById(R.id.et_ai_api_model)
        etAiTargetLanguage = findViewById(R.id.et_ai_target_language)
        etAiCustomPrompt = findViewById(R.id.et_ai_custom_prompt)
        tvAiTestResult = findViewById(R.id.tv_ai_test_result)
        btnAiTest = findViewById(R.id.btn_ai_test)
        sliderAiFastSwitch = findViewById(R.id.slider_ai_fast_switch)
        tvAiFastSwitchValue = findViewById(R.id.tv_ai_fast_switch_value)
    }

    private fun bindDebugCard() {
        findViewById<View>(R.id.debug_header).setOnClickListener {
            setDebugExpanded(!debugExpanded)
        }
        setDebugExpanded(true)
    }

    private fun setDebugExpanded(expanded: Boolean) {
        debugExpanded = expanded
        // 高度 + 透明度一起收放，而不是整块瞬间出现/消失把下面顶飞
        Motion.setExpanded(llDebugBody, expanded)
        Motion.rotate(ivDebugToggle, if (expanded) 180f else 0f)
    }

    private fun bindPicker() {
        LyricSourcePicker.bind(tvSourceDropdown) { picked ->
            if (picked != FocusPreferences.getLyricSource(this)) {
                FocusPreferences.setLyricSource(this, picked)
                broadcastSettingsChanged(includeLyricSource = true)
            }
            render()
        }
    }

    private fun bindAiCard() {
        llAiApiBody.visibility = View.GONE
        findViewById<View>(R.id.ai_api_header).setOnClickListener {
            setAiApiExpanded(!aiApiExpanded)
        }
        setAiApiExpanded(false)

        etAiBaseUrl.setText(FocusPreferences.getAiApiBaseUrl(this))
        etAiApiKey.setText(FocusPreferences.getAiApiKey(this))
        etAiApiModel.setText(FocusPreferences.getAiApiModel(this))
        etAiTargetLanguage.setText(FocusPreferences.getAiTargetLanguage(this))
        etAiCustomPrompt.setText(FocusPreferences.getAiCustomPrompt(this))

        switchAiTranslate.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setAiTranslateEnabled(this, checked)
            syncTranslateAllEnabled(checked)
            if (!syncingAiSwitches) {
                // 开关变化后立即对当前歌曲重跑，关掉则立刻回到原始歌词。
                broadcastSettingsChanged(includeLyricSource = true)
            }
        }
        switchAiTranslateAll.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setAiTranslateAllLyrics(this, checked)
            if (!syncingAiSwitches) broadcastSettingsChanged(includeLyricSource = true)
        }
        switchAiPolish.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setAiPolishEnabled(this, checked)
            if (!syncingAiSwitches) {
                // 净化只在开关开启时生效；关闭后重新拉取原始歌词。
                broadcastSettingsChanged(includeLyricSource = true)
            }
        }
        switchAiCache.setOnCheckedChangeListener { _, checked ->
            FocusPreferences.setAiCacheEnabled(this, checked)
            refreshAiStats()
        }

        btnAiClearCache.setOnClickListener {
            PageTransitions.openActivity(this)
            startActivity(Intent(this, AiCacheActivity::class.java))
        }
        btnAiTest.setOnClickListener { runAiConnectivityTest() }
        bindFastSwitchSlider()
        findViewById<MaterialButton>(R.id.btn_ai_save).setOnClickListener {
            val baseUrl = etAiBaseUrl.text?.toString().orEmpty()
            val apiKey = etAiApiKey.text?.toString().orEmpty()
            val model = etAiApiModel.text?.toString().orEmpty()
            val targetLanguage = etAiTargetLanguage.text?.toString().orEmpty()
            val customPrompt = etAiCustomPrompt.text?.toString().orEmpty()
            val configChanged =
                baseUrl.trim() != FocusPreferences.getAiApiBaseUrl(this).trim() ||
                    apiKey.trim() != FocusPreferences.getAiApiKey(this).trim() ||
                    model.trim() != FocusPreferences.getAiApiModel(this).trim() ||
                    targetLanguage.trim() != FocusPreferences.getAiTargetLanguage(this).trim() ||
                    customPrompt.trim() != FocusPreferences.getAiCustomPrompt(this).trim()
            FocusPreferences.setAiApiBaseUrl(this, baseUrl)
            FocusPreferences.setAiApiKey(this, apiKey)
            FocusPreferences.setAiApiModel(this, model)
            FocusPreferences.setAiTargetLanguage(this, targetLanguage)
            FocusPreferences.setAiCustomPrompt(this, customPrompt)
            if (configChanged && (
                FocusPreferences.isAiTranslateEnabled(this) ||
                    FocusPreferences.isAiPolishEnabled(this)
                )
            ) {
                broadcastSettingsChanged(includeLyricSource = true)
            }
            Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
        }
    }

    private fun bindFastSwitchSlider() {
        val currentMs = FocusPreferences.getAiFastSwitchCancelMs(this)
        sliderAiFastSwitch.value = (currentMs / 1000f).coerceIn(1f, 20f)
        tvAiFastSwitchValue.text = "${(currentMs / 1000L)} 秒"
        sliderAiFastSwitch.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            tvAiFastSwitchValue.text = "${value.toInt()} 秒"
        }
        sliderAiFastSwitch.addOnSliderTouchListener(
            object : com.google.android.material.slider.Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: com.google.android.material.slider.Slider) {}

                override fun onStopTrackingTouch(slider: com.google.android.material.slider.Slider) {
                    FocusPreferences.setAiFastSwitchCancelMs(
                        this@LyricSourceActivity,
                        slider.value.toLong() * 1000L
                    )
                }
            }
        )
    }

    private fun setAiApiExpanded(expanded: Boolean) {
        aiApiExpanded = expanded
        Motion.setExpanded(llAiApiBody, expanded)
        Motion.rotate(ivAiApiToggle, if (expanded) 180f else 0f)
    }

    private fun syncTranslateAllEnabled(enabled: Boolean) {
        switchAiTranslateAll.isEnabled = enabled
        tvAiTranslateAllLabel.alpha = if (enabled) 1f else 0.38f
        switchAiTranslateAll.alpha = if (enabled) 1f else 0.38f
    }

    private fun render() {
        updateSongDebugInfo()
        updateLiveLyric()
        val current = FocusPreferences.getLyricSource(this)
        LyricSourcePicker.render(tvSourceDropdown)
        tvSourceDesc.text = LyricSourceCatalog.of(current).desc
        buildSourceSettings(current)
        syncAiSection(current)
    }

    private fun updateSongDebugInfo() {
        val metadata = MusicMonitorService.currentMetadata
        val notifTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val notifArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val notifAlbum = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        tvDebugNotification.text = if (notifTitle.isNotBlank())
            "当前播放: $notifTitle · $notifArtist"
        else "当前播放: —"
        tvDebugNotifAlbum.text = if (notifAlbum.isNotBlank())
            "播放专辑: $notifAlbum"
        else "播放专辑: —"

        val fetchedTitle = LyricService.currentFetchedLyricTitle
        val fetchedArtist = LyricService.currentFetchedLyricArtist
        tvDebugLyricMatch.text = if (fetchedTitle.isNotBlank())
            "匹配歌词: $fetchedTitle · $fetchedArtist"
        else "匹配歌词: —"
        val fetchedAlbum = LyricService.currentFetchedLyricAlbum
        tvDebugLyricAlbum.text = if (fetchedAlbum.isNotBlank())
            "匹配专辑: $fetchedAlbum"
        else "匹配专辑: —"

        val sourceHit = LyricService.currentLyricSourceHit
        tvDebugSource.text = if (sourceHit.isNotBlank()) "来源: $sourceHit" else "来源: —"
        tvDebugHasTranslation.text = if (sourceHit.isNotBlank())
            "翻译: ${if (LyricService.currentLyricHasTranslation) "有" else "无"}"
        else "翻译: —"
        tvDebugFromAi.text = if (sourceHit.isNotBlank())
            "AI 翻译: ${if (LyricService.currentLyricFromAi) "是" else "否"}"
        else "AI 翻译: —"
    }

    /** 诊断卡「实时歌词」：直接读服务端实际下发给焦点通知的内容，便于比对卡顿/串句 */
    private fun updateLiveLyric() {
        val text = LyricService.currentLiveLyricText
        val second = LyricService.currentLiveLyricSecond
        val position = LyricService.currentPlaybackPositionMs
        tvDebugLiveLyric.text = if (text.isBlank()) "实时歌词: —" else "实时歌词: $text"
        tvDebugLiveSecond.text = if (second.isBlank()) "第二行: —" else "第二行: $second"
        tvDebugProgress.text = "播放进度: ${formatPosition(position)}"
    }

    private fun formatPosition(ms: Long): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    // ── 当前源设置 ──────────────────────────────────────────────

    private fun buildSourceSettings(source: String) {
        llSourceSettings.removeAllViews()
        when (source) {
            FocusPreferences.LYRIC_SOURCE_LOCAL -> buildLocalSection()
            FocusPreferences.LYRIC_SOURCE_SUPERLYRIC -> addNotes(
                "· 实时推送当前行，不提供完整时间轴",
                "· 不支持多行模式与翻译互换",
                "· 暂停/切歌时清空；需安装支持 SuperLyric 的播放器或模块"
            )
            FocusPreferences.LYRIC_SOURCE_LYRICON -> {
                addNotes(
                    "· 经 LyricProvider（LSPosed）一次加载完整歌词，含原文+翻译",
                    "· 支持多行模式、翻译互换、万象息屏等完整功能",
                    "· 需在模块作用域勾选对应音乐 App",
                    "· 新歌曾无歌词时可能缓存空结果，可清缓存后重试"
                )
                llSourceSettings.addView(
                    tonalButton("清除歌词缓存").apply {
                        setOnClickListener { confirmClearLyriconCache() }
                    }
                )
            }
            FocusPreferences.LYRIC_SOURCE_LYRICINFO -> addNotes(
                "· 读取通知栏 MediaMetadata.extras 的 lyricInfo（LRC）",
                "· 需安装 LyricInfo Xposed 模块并勾选音乐 App",
                "· 无额外在线请求，解析成功即作为完整歌词源"
            )
            else -> llSourceSettings.addView(
                smallText("该源无需额外设置，切换后立即生效")
            )
        }
    }

    private fun buildLocalSection() {
        llSourceSettings.addView(
            smallText("当前目录：${FocusPreferences.getLocalLrcLocationLabel(this)}")
        )
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dpToPx(10), 0, 0)
        }
        row.addView(tonalButton("选择文件夹").apply {
            setOnClickListener { pickLocalLrcFolder.launch(null) }
        })
        row.addView(outlinedButton("重置").apply {
            setOnClickListener {
                FocusPreferences.clearLocalLrcTreeUri(this@LyricSourceActivity)
                FocusPreferences.setLocalLrcBootstrapped(this@LyricSourceActivity, false)
                LocalLrcBootstrap.ensureReady(this@LyricSourceActivity)
                broadcastSettingsChanged(includeLyricSource = true)
                render()
            }
        })
        llSourceSettings.addView(row)
    }

    private fun addNotes(vararg lines: String) {
        val color = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurfaceVariant, "LyricFocus"
        )
        lines.forEach { line ->
            llSourceSettings.addView(TextView(this).apply {
                text = line
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
                setTextColor(color)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(2) }
            })
        }
    }

    private fun smallText(value: String): TextView {
        val color = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurfaceVariant, "LyricFocus"
        )
        return TextView(this).apply {
            text = value
            setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall)
            setTextColor(color)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(2) }
        }
    }

    private fun tonalButton(label: String): MaterialButton {
        return MaterialButton(
            android.view.ContextThemeWrapper(
                this, com.google.android.material.R.style.Widget_Material3_Button_TonalButton
            )
        ).apply {
            text = label
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun outlinedButton(label: String): MaterialButton {
        return MaterialButton(
            android.view.ContextThemeWrapper(
                this, com.google.android.material.R.style.Widget_Material3_Button_OutlinedButton
            )
        ).apply {
            text = label
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dpToPx(8) }
        }
    }

    private fun confirmClearLyriconCache() {
        MaterialAlertDialogBuilder(this)
            .setTitle("清除歌词缓存")
            .setMessage(
                "将清除 LyricProvider 写入各音乐 App 的歌词磁盘缓存，例如：\n" +
                    "· 网易云 / 荣耀云音乐：Android/data/…/files/LyriconDownload\n" +
                    "· QQ 音乐 / HD / 波点：应用私有 files/lyricon\n" +
                    "· Spotify：应用私有 cache/lyricon\n\n" +
                    "删除其他应用私有目录通常需要 Root。清除后重新播放即可重新拉取歌词。"
            )
            .setPositiveButton("清除") { _, _ -> clearLyriconCache() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun clearLyriconCache() {
        val progress = Toast.makeText(this, "正在清除…", Toast.LENGTH_SHORT)
        progress.show()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { LyriconCacheCleaner.clearAll() }
            progress.cancel()
            val message = when {
                result.error != null -> "清除失败：${result.error}"
                result.needRoot -> "需要 Root 权限才能清除其他应用的歌词缓存"
                result.clearedCount == 0 -> "未找到可清除的歌词缓存"
                else -> "已清除 ${result.clearedCount} 处缓存，请重新播放歌曲"
            }
            Toast.makeText(this@LyricSourceActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    // ── 翻译增强 ────────────────────────────────────────────────

    private fun syncAiSection(source: String) {
        // SuperLyric 只有逐行推送、没有完整时间轴，AI 无法整首处理；Lyricon 走桥接后已接入 AI
        val supported = source != FocusPreferences.LYRIC_SOURCE_SUPERLYRIC
        cardAiSettings.visibility = if (supported) View.VISIBLE else View.GONE
        cardAiUnavailable.visibility = if (supported) View.GONE else View.VISIBLE
        if (!supported) return

        syncingAiSwitches = true
        try {
            switchAiTranslate.isChecked = FocusPreferences.isAiTranslateEnabled(this)
            switchAiTranslateAll.isChecked = FocusPreferences.isAiTranslateAllLyrics(this)
            switchAiPolish.isChecked = FocusPreferences.isAiPolishEnabled(this)
            switchAiCache.isChecked = FocusPreferences.isAiCacheEnabled(this)
        } finally {
            syncingAiSwitches = false
        }
        syncTranslateAllEnabled(switchAiTranslate.isChecked)
        refreshAiStats()
    }

    private fun refreshAiStats() {
        val tokens = FocusPreferences.getAiTotalTokens(this)
        tvAiToken.text = if (tokens > 0) "已消耗 $tokens Token" else "Token：暂无消耗"
        val translator = AiLyricTranslator(this)
        val count = translator.getCacheCount()
        val kb = translator.getCacheSizeBytes() / 1024
        tvAiCache.text = if (count > 0) "缓存：${kb}KB / ${count} 条记录" else "缓存：暂无"
        btnAiClearCache.isEnabled = true
    }

    private fun runAiConnectivityTest() {
        btnAiTest.isEnabled = false
        tvAiTestResult.visibility = View.VISIBLE
        tvAiTestResult.setTextColor(getColor(R.color.grey))
        tvAiTestResult.text = "检测中…"
        val config = AiLyricTranslator.ApiConfig(
            baseUrl = etAiBaseUrl.text?.toString().orEmpty(),
            apiKey = etAiApiKey.text?.toString().orEmpty(),
            model = etAiApiModel.text?.toString().orEmpty()
        )
        lifecycleScope.launch {
            val result = AiLyricTranslator(this@LyricSourceActivity).testConnectivity(config)
            if (isFinishing || isDestroyed) return@launch
            btnAiTest.isEnabled = true
            when (result) {
                is AiLyricTranslator.ConnectivityResult.Success -> {
                    tvAiTestResult.setTextColor(getColor(R.color.green))
                    tvAiTestResult.text = result.message
                }
                is AiLyricTranslator.ConnectivityResult.Failure -> {
                    tvAiTestResult.setTextColor(getColor(R.color.red))
                    tvAiTestResult.text = result.message
                }
            }
        }
    }

    private fun broadcastSettingsChanged(includeLyricSource: Boolean = false) {
        try {
            val base = Intent(FocusPreferences.ACTION_SETTINGS_CHANGED).apply {
                putExtra(FocusPreferences.EXTRA_FOCUS_ENABLED, FocusPreferences.isFocusEnabled(this@LyricSourceActivity))
                putExtra(FocusPreferences.EXTRA_SHOW_IN_SHADE, FocusPreferences.isShowInShade(this@LyricSourceActivity))
                putExtra(FocusPreferences.EXTRA_SHOW_ON_ISLAND, FocusPreferences.isShowOnIsland(this@LyricSourceActivity))
                putExtra(FocusPreferences.EXTRA_SYNC_ADVANCE_MS, FocusPreferences.getSyncAdvanceMs(this@LyricSourceActivity))
                putExtra(FocusPreferences.EXTRA_APP_WHITELIST_ENABLED, FocusPreferences.isAppWhitelistEnabled(this@LyricSourceActivity))
                if (includeLyricSource) {
                    putExtra(FocusPreferences.EXTRA_LYRIC_SOURCE, FocusPreferences.getLyricSource(this@LyricSourceActivity))
                }
            }
            sendBroadcast(Intent(base).setPackage("com.android.systemui"))
            sendBroadcast(Intent(base).setPackage(packageName))
        } catch (_: Exception) {
        }
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }
}
