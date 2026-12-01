package com.leowalk.LyricFocus.lyric

import android.content.Context
import android.util.Log
import com.leowalk.LyricFocus.FocusPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AiLyricTranslator(context: Context) {

    private val appContext = context.applicationContext
    private val client = HttpClient.aiInstance
    private val cacheDir = File(appContext.cacheDir, "AiLyricCache").also { it.mkdirs() }
    private val memoryCache = mutableMapOf<String, LyricInfo>()
    private val inFlightKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    data class ApiConfig(
        val baseUrl: String,
        val apiKey: String,
        val model: String
    )

    sealed class ConnectivityResult {
        data class Success(val message: String) : ConnectivityResult()
        data class Failure(val message: String) : ConnectivityResult()
    }

    suspend fun translateIfNeeded(lyricInfo: LyricInfo, title: String, artist: String): LyricInfo {
        if (!hasConfiguredApi()) {
            Log.d("LyricFocusAI", "AI translate skipped: API not configured")
            return lyricInfo
        }
        if (lyricInfo.lines.isEmpty()) return lyricInfo

        val translateAll = FocusPreferences.isAiTranslateAllLyrics(appContext)
        if (!translateAll && lyricInfo.lines.any { !it.translation.isNullOrBlank() }) {
            Log.d("LyricFocusAI", "AI translate skipped: 已有译文且未开强制翻译 title=$title")
            return lyricInfo
        }

        val cacheKey = buildCacheKey(title, artist, lyricInfo, "translate")
        memoryCache[cacheKey]?.let {
            Log.d("LyricFocusAI", "AI translate skipped: memory cache hit title=$title")
            return it
        }
        if (FocusPreferences.isAiCacheEnabled(appContext)) {
            loadCached(cacheKey)?.let {
                Log.d("LyricFocusAI", "AI translate skipped: disk cache hit title=$title")
                memoryCache[cacheKey] = it
                return it
            }
        }

        if (!inFlightKeys.add(cacheKey)) {
            kotlinx.coroutines.delay(300)
            return memoryCache[cacheKey] ?: lyricInfo
        }
        try {
            val translated = requestTranslation(lyricInfo, title, artist)
            if (translated == null) {
                // API call failed: clear cache entry so next attempt retries
                Log.w("LyricFocusAI", "AI translate failed: request error or merge failed title=$title")
                memoryCache.remove(cacheKey)
                return lyricInfo
            }
            memoryCache[cacheKey] = translated
            if (FocusPreferences.isAiCacheEnabled(appContext)) {
                saveCache(cacheKey, translated, "translate")
            }
            return translated
        } finally {
            inFlightKeys.remove(cacheKey)
        }
    }

    suspend fun polishIfNeeded(lyricInfo: LyricInfo, title: String, artist: String): LyricInfo {
        if (!hasConfiguredApi()) {
            Log.d("LyricFocusAI", "AI polish skipped: API not configured")
            return lyricInfo
        }
        if (!FocusPreferences.isAiPolishEnabled(appContext)) {
            Log.d("LyricFocusAI", "AI polish skipped: disabled")
            return lyricInfo
        }
        if (lyricInfo.lines.isEmpty()) return lyricInfo

        val cacheKey = buildCacheKey(title, artist, lyricInfo, "polish")
        memoryCache[cacheKey]?.let { return it }
        if (FocusPreferences.isAiCacheEnabled(appContext)) {
            loadCached(cacheKey)?.let { memoryCache[cacheKey] = it; return it }
        }

        if (!inFlightKeys.add(cacheKey)) {
            kotlinx.coroutines.delay(300)
            return memoryCache[cacheKey] ?: lyricInfo
        }
        try {
            val polished = requestPolishing(lyricInfo, title, artist) ?: return lyricInfo
            memoryCache[cacheKey] = polished
            if (FocusPreferences.isAiCacheEnabled(appContext)) {
                saveCache(cacheKey, polished, "polish")
            }
            return polished
        } finally {
            inFlightKeys.remove(cacheKey)
        }
    }

    fun hasConfiguredApi(): Boolean {
        return FocusPreferences.getAiApiKey(appContext).isNotBlank() &&
            FocusPreferences.getAiApiBaseUrl(appContext).isNotBlank() &&
            FocusPreferences.getAiApiModel(appContext).isNotBlank()
    }

    /**
     * 可取消的请求。AI 是整首歌的长请求，切歌太快时需要真正掐断连接：
     * 阻塞式 execute() 不响应协程取消，这里改用 enqueue + suspendCancellableCoroutine，
     * 协程一取消就 call.cancel()。
     */
    private suspend fun executeCancellable(request: Request): Response = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response)
                } else {
                    runCatching { response.close() }
                }
            }
        })
    }

    suspend fun testConnectivity(config: ApiConfig): ConnectivityResult = withContext(Dispatchers.IO) {
        val baseUrl = config.baseUrl.trim()
        val apiKey = config.apiKey.trim()
        val model = config.model.trim()
        if (baseUrl.isBlank() || apiKey.isBlank() || model.isBlank()) {
            return@withContext ConnectivityResult.Failure("请先填写 Base URL、API Key 与模型名称")
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0)
            put("max_tokens", 8)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", "Reply with OK only.")
                })
            })
        }

        val request = Request.Builder()
            .url(resolveChatCompletionsUrl(baseUrl))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("User-Agent", "LyricFocus/1.6.2")
            .build()

        try {
            executeCancellable(request).use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body)?.let { "：$it" }.orEmpty()
                    return@withContext ConnectivityResult.Failure(
                        "连接失败（HTTP ${response.code}$detail）"
                    )
                }
                val hasChoices = JSONObject(body).optJSONArray("choices")?.length()?.let { it > 0 } == true
                if (!hasChoices) {
                    return@withContext ConnectivityResult.Failure("接口已响应，但未返回有效的 completions 结果")
                }
                ConnectivityResult.Success("连通正常（HTTP ${response.code}，模型 $model）")
            }
        } catch (e: Exception) {
            ConnectivityResult.Failure("连接失败：${e.message ?: e.javaClass.simpleName}")
        }
    }

    private suspend fun requestTranslation(
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): LyricInfo? {
        val payload = buildTranslationPayload(lyricInfo, title, artist)
        Log.d(
            "LyricFocusAI",
            "AI translate request: model=${FocusPreferences.getAiApiModel(appContext)} " +
                "lines=${lyricInfo.lines.size} chars=${payload.toString().length} title=$title"
        )
        val request = Request.Builder()
            .url(resolveChatCompletionsUrl(FocusPreferences.getAiApiBaseUrl(appContext)))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer ${FocusPreferences.getAiApiKey(appContext)}")
            .header("Content-Type", "application/json")
            .header("User-Agent", "LyricFocus/1.6.2")
            .build()

        executeCancellable(request).use { response ->
            if (!response.isSuccessful) {
                Log.w("LyricFocusAI", "AI translate HTTP ${response.code}: ${response.body?.string()?.take(200)}")
                return null
            }
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            val content = json
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                ?: return null.also { Log.w("LyricFocusAI", "AI translate: empty response content") }
            val usage = json.optJSONObject("usage")
            if (usage != null) {
                val totalTokens = usage.optLong("total_tokens", 0)
                if (totalTokens > 0) {
                    FocusPreferences.addAiTokens(appContext, totalTokens)
                }
            }
            val finishReason = json.optJSONArray("choices")
                ?.optJSONObject(0)?.optString("finish_reason").orEmpty()
            Log.d(
                "LyricFocusAI",
                "AI translate response: finish=$finishReason contentLen=${content.length} title=$title"
            )
            val result = mergeTranslation(lyricInfo, content)
            if (result == null) {
                Log.w("LyricFocusAI", "AI translate: mergeTranslation returned null, raw=${content.take(160)}")
            } else {
                val hit = result.lines.count { !it.translation.isNullOrBlank() }
                Log.i("LyricFocusAI", "AI translate ok: $hit/${lyricInfo.lines.size} lines title=$title")
            }
            return result
        }
    }

    private suspend fun requestPolishing(
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): LyricInfo? {
        val payload = buildPolishPayload(lyricInfo, title, artist)
        val request = Request.Builder()
            .url(resolveChatCompletionsUrl(FocusPreferences.getAiApiBaseUrl(appContext)))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer ${FocusPreferences.getAiApiKey(appContext)}")
            .header("Content-Type", "application/json")
            .header("User-Agent", "LyricFocus/1.6.2")
            .build()

        executeCancellable(request).use { response ->
            if (!response.isSuccessful) {
                Log.w("LyricFocusAI", "AI polish HTTP ${response.code}: ${response.body?.string()?.take(200)}")
                return null
            }
            val body = response.body?.string() ?: return null
            val json = JSONObject(body)
            val content = json
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                ?: return null.also { Log.w("LyricFocusAI", "AI polish: empty response content") }
            val usage = json.optJSONObject("usage")
            if (usage != null) {
                val totalTokens = usage.optLong("total_tokens", 0)
                if (totalTokens > 0) {
                    FocusPreferences.addAiTokens(appContext, totalTokens)
                }
            }
            val result = mergePolishing(lyricInfo, content)
            if (result == null) Log.w("LyricFocusAI", "AI polish: mergePolishing returned null")
            return result
        }
    }

    private fun mergePolishing(original: LyricInfo, rawOutput: String): LyricInfo? {
        val polishedLrc = extractFinalBlock(rawOutput) ?: rawOutput
        val polishedLines = LrcParser.parse(polishedLrc).lines
        if (polishedLines.isEmpty()) return null

        val merged = original.lines.mapIndexed { index, line ->
            val polishedText = when {
                polishedLines.size == original.lines.size ->
                    polishedLines[index].text
                else -> findClosestLine(line.time, polishedLines)?.text
            }
            val cleaned = polishedText?.takeIf { it.isNotBlank() && it != line.text }
            line.copy(polished = cleaned)
        }
        if (merged.none { it.polished != null }) return null
        return original.copy(
            lines = merged,
            source = "${original.source} + AI润色"
        )
    }

    private fun buildPolishPayload(
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): JSONObject {
        val systemPrompt = withCustomInstruction(
            """
            你是歌词润色助手。请对提供的 LRC 歌词进行格式统一和语言润色：
            1. 严格保留原有时间轴标签 [mm:ss.xx]
            2. 统一标点符号（中文歌词用中文标点，外语歌词保留原标点）
            3. 修正明显的错别字或语法错误（但不要改变歌词原意）
            4. 删除歌词开头的歌曲名/歌手名/作词作曲信息
            5. 不要省略任何一行，不要合并行
            6. 最终结果放在 [FINAL] 与 [/FINAL] 之间，且仍为完整 LRC 文本
            """.trimIndent()
        )

        val userPrompt = buildString {
            append("歌曲：").append(title)
            if (artist.isNotBlank()) {
                append(" - ").append(artist)
            }
            append('\n')
            append(lyricInfo.toLrcText())
        }

        return JSONObject().apply {
            put("model", FocusPreferences.getAiApiModel(appContext))
            put("temperature", 0.2)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            })
        }
    }

    private fun buildTranslationPayload(
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): JSONObject {
        val targetLang = FocusPreferences.getAiTargetLanguage(appContext)
        val systemPrompt = withCustomInstruction(
            """
            你是歌词翻译助手。请将用户提供的 LRC 歌词翻译成$targetLang。
            要求：
            1. 严格保留原有时间轴标签，格式如 [mm:ss.xx]
            2. 只翻译歌词正文，不要翻译 [ti:] [ar:] [al:] 等元数据行
            3. 不要省略任何一行，不要合并行
            4. 若原文已是$targetLang，则原样返回
            5. 最终译文放在 [FINAL] 与 [/FINAL] 之间，且仍为完整 LRC 文本
            """.trimIndent()
        )

        val userPrompt = buildString {
            append("歌曲：").append(title)
            if (artist.isNotBlank()) {
                append(" - ").append(artist)
            }
            append('\n')
            append(lyricInfo.toLrcText())
        }

        return JSONObject().apply {
            put("model", FocusPreferences.getAiApiModel(appContext))
            put("temperature", 0.2)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            })
        }
    }

    /**
     * 把用户自定义的「风格指令」追加到系统提示词末尾。
     * 只做追加，不覆盖内置的格式约束，避免用户指令破坏 LRC 输出规则导致解析失败。
     */
    private fun withCustomInstruction(basePrompt: String): String {
        val custom = FocusPreferences.getAiCustomPrompt(appContext).trim()
        if (custom.isBlank()) return basePrompt
        return buildString {
            append(basePrompt)
            append("\n\n额外风格要求（在不违反以上规则的前提下优先遵守）：\n")
            append(custom)
        }
    }

    private fun mergeTranslation(original: LyricInfo, rawOutput: String): LyricInfo? {
        val translatedLrc = extractFinalBlock(rawOutput) ?: rawOutput
        var translatedLines = LrcParser.parse(translatedLrc).lines
        if (translatedLines.isEmpty()) {
            // LRC parsing failed, try plain text split by lines
            val plainLines = translatedLrc.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (plainLines.isEmpty()) return null
            translatedLines = plainLines.mapIndexed { index, text ->
                LyricLine(time = 0L, text = text)
            }
        }

        val useIndexMatch = translatedLines.all { it.time == 0L } || translatedLines.size == original.lines.size
        val merged = original.lines.mapIndexed { index, line ->
            val translation = when {
                useIndexMatch -> translatedLines.getOrNull(index)?.text
                else -> findClosestLine(line.time, translatedLines)?.text
            }
            line.copy(translation = translation?.takeIf { it.isNotBlank() })
        }
        if (merged.none { !it.translation.isNullOrBlank() }) {
            Log.w("LyricFocusAI", "AI translate: no translations matched, raw=${translatedLrc.take(200)}")
            return null
        }
        return original.copy(
            lines = merged,
            source = "${original.source} + AI翻译"
        )
    }

    private fun extractFinalBlock(rawOutput: String): String? {
        val match = FINAL_BLOCK.find(rawOutput) ?: return null
        return match.groupValues[1].trim()
    }

    private fun findClosestLine(time: Long, lines: List<LyricLine>): LyricLine? {
        return lines.minByOrNull { kotlin.math.abs(it.time - time) }
            ?.takeIf { kotlin.math.abs(it.time - time) <= 1500 }
    }

    /**
     * 缓存身份只认「这首歌 + 翻译还是润色 + 目标语言」：
     * 换模型、换 Base URL、改风格指令、开关强制翻译都不该让同一首歌重翻一遍。
     * 目标语言仍然区分，避免切了语言还拿到旧语言的译文；
     * 想彻底刷新某首歌的风格，用「清除缓存」按钮。
     */
    private fun buildCacheKey(
        title: String,
        artist: String,
        lyricInfo: LyricInfo,
        type: String
    ): String {
        return listOf(
            type,
            title,
            artist,
            FocusPreferences.getAiTargetLanguage(appContext),
            lyricInfo.lines.size.toString(),
            lyricInfo.lines.firstOrNull()?.text.orEmpty()
        ).joinToString("|")
    }

    private fun resolveChatCompletionsUrl(baseUrl: String): String {
        val trimmed = baseUrl.trimEnd('/')
        return if (trimmed.endsWith("/chat/completions")) {
            trimmed
        } else {
            "$trimmed/chat/completions"
        }
    }

    private fun extractErrorMessage(body: String): String? {
        if (body.isBlank()) return null
        return try {
            val root = JSONObject(body)
            val error = root.optJSONObject("error")
            error?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            body.take(120).takeIf { it.isNotBlank() }
        }
    }

    private fun loadCached(key: String): LyricInfo? {
        val file = File(cacheDir, sha256(key))
        if (!file.exists()) return null
        return try {
            val json = JSONObject(file.readText())
            val data = json.getJSONObject("data")
            val linesArray = data.getJSONArray("lines")
            val lines = (0 until linesArray.length()).map {
                val obj = linesArray.getJSONObject(it)
                LyricLine(
                    time = obj.getLong("time"),
                    text = obj.getString("text"),
                    translation = obj.optString("translation").takeIf { it.isNotBlank() },
                    polished = obj.optString("polished").takeIf { it.isNotBlank() },
                    reading = obj.optString("reading").takeIf { it.isNotBlank() }
                )
            }
            LyricInfo(
                title = data.optString("title"),
                artist = data.optString("artist"),
                album = data.optString("album"),
                offset = data.optLong("offset"),
                lines = lines,
                source = data.optString("source")
            )
        } catch (e: Exception) {
            Log.w("LyricFocusAI", "Cache read error: ${e.message}")
            file.delete()
            null
        }
    }

    private fun saveCache(key: String, lyricInfo: LyricInfo, type: String) {
        try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val json = JSONObject().apply {
                put("key", key)
                put("type", type)
                put("timestamp", System.currentTimeMillis())
                put("data", JSONObject().apply {
                    put("title", lyricInfo.title)
                    put("artist", lyricInfo.artist)
                    put("album", lyricInfo.album)
                    put("offset", lyricInfo.offset)
                    put("source", lyricInfo.source)
                    put("lines", JSONArray().apply {
                        for (line in lyricInfo.lines) {
                            put(JSONObject().apply {
                                put("time", line.time)
                                put("text", line.text)
                                line.translation?.takeIf { it.isNotBlank() }?.let { put("translation", it) }
                                line.polished?.takeIf { it.isNotBlank() }?.let { put("polished", it) }
                                line.reading?.takeIf { it.isNotBlank() }?.let { put("reading", it) }
                            })
                        }
                    })
                })
            }
            val file = File(cacheDir, sha256(key))
            file.writeText(json.toString())
            Log.d("LyricFocusAI", "Cache saved: $type ($key) -> ${file.name} (${file.length()} bytes)")
        } catch (e: Exception) {
            Log.w("LyricFocusAI", "Cache write error: ${e.message}")
        }
    }

    fun getCacheSizeBytes(): Long {
        return cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun getCacheCount(): Int {
        return cacheDir.listFiles()?.size ?: 0
    }

    fun clearCache() {
        cacheDir.listFiles()?.forEach { it.delete() }
        memoryCache.clear()
        FocusPreferences.setAiCacheSizeBytes(appContext, 0L)
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val FINAL_BLOCK = Regex("""\[FINAL\](.*?)\[/FINAL\]""", RegexOption.DOT_MATCHES_ALL)
    }
}

private fun LyricInfo.toLrcText(): String {
    val meta = buildString {
        if (title.isNotBlank()) append("[ti:$title]\n")
        if (artist.isNotBlank()) append("[ar:$artist]\n")
        if (offset != 0L) append("[offset:$offset]\n")
    }
    val body = lines.joinToString("\n") { line -> "${line.toLrcTimestamp()}${line.text}" }
    return meta + body
}

private fun LyricLine.toLrcTimestamp(): String {
    val minutes = time / 60_000
    val seconds = (time % 60_000) / 1000
    val centiseconds = (time % 1000) / 10
    return String.format("[%02d:%02d.%02d]", minutes, seconds, centiseconds)
}
