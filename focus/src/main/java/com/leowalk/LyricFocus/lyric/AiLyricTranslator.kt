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
import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AiLyricTranslator(context: Context) {

    private val appContext = context.applicationContext
    private val client = HttpClient.aiInstance
    private val cacheStore = AiLyricCacheStore(appContext)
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

        val cacheKey = buildCacheKey(AiLyricCacheStore.TYPE_TRANSLATE, lyricInfo, title, artist)
        val cacheEnabled = FocusPreferences.isAiCacheEnabled(appContext)
        if (cacheEnabled) {
            cacheStore.load(cacheKey)?.let {
                Log.d("LyricFocusAI", "AI translate skipped: cache hit title=$title")
                return it
            }
        }

        if (!inFlightKeys.add(cacheKey)) {
            kotlinx.coroutines.delay(300)
            return if (cacheEnabled) cacheStore.getMemory(cacheKey) ?: lyricInfo else lyricInfo
        }
        try {
            val translated = requestTranslation(lyricInfo, title, artist)
            if (translated == null) {
                Log.w("LyricFocusAI", "AI translate failed: request error or merge failed title=$title")
                return lyricInfo
            }
            if (cacheEnabled) {
                cacheStore.save(
                    key = cacheKey,
                    type = AiLyricCacheStore.TYPE_TRANSLATE,
                    info = translated,
                    title = title,
                    artist = artist,
                    model = FocusPreferences.getAiApiModel(appContext),
                    promptVersion = TRANSLATE_PROMPT_VERSION
                )
            }
            return translated
        } finally {
            inFlightKeys.remove(cacheKey)
        }
    }

    suspend fun purifyIfNeeded(lyricInfo: LyricInfo, title: String, artist: String): LyricInfo {
        if (!hasConfiguredApi()) {
            Log.d("LyricFocusAI", "AI purify skipped: API not configured")
            return lyricInfo
        }
        if (!FocusPreferences.isAiPolishEnabled(appContext)) {
            Log.d("LyricFocusAI", "AI purify skipped: disabled")
            return lyricInfo
        }
        if (lyricInfo.lines.isEmpty()) return lyricInfo

        val cacheKey = buildCacheKey(AiLyricCacheStore.TYPE_PURIFY, lyricInfo, title, artist)
        val cacheEnabled = FocusPreferences.isAiCacheEnabled(appContext)
        if (cacheEnabled) {
            cacheStore.load(cacheKey)?.let {
                Log.d("LyricFocusAI", "AI purify skipped: cache hit title=$title")
                return if (it == lyricInfo) lyricInfo else it
            }
        }

        if (!inFlightKeys.add(cacheKey)) {
            kotlinx.coroutines.delay(300)
            return if (cacheEnabled) cacheStore.getMemory(cacheKey) ?: lyricInfo else lyricInfo
        }
        try {
            val decision = requestPurification(lyricInfo, title, artist) ?: return lyricInfo
            if (cacheEnabled) {
                cacheStore.save(
                    key = cacheKey,
                    type = AiLyricCacheStore.TYPE_PURIFY,
                    info = decision.info,
                    title = title,
                    artist = artist,
                    model = FocusPreferences.getAiApiModel(appContext),
                    promptVersion = AiLyricPurification.PROMPT_VERSION,
                    changed = decision.changed
                )
            }
            return if (decision.changed) decision.info else lyricInfo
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

    private suspend fun requestPurification(
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): AiLyricPurification.Decision? {
        val payload = buildPurificationPayload(lyricInfo, title, artist)
        val request = Request.Builder()
            .url(resolveChatCompletionsUrl(FocusPreferences.getAiApiBaseUrl(appContext)))
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer ${FocusPreferences.getAiApiKey(appContext)}")
            .header("Content-Type", "application/json")
            .header("User-Agent", "LyricFocus/1.6.2")
            .build()

        executeCancellable(request).use { response ->
            if (!response.isSuccessful) {
                Log.w("LyricFocusAI", "AI purify HTTP ${response.code}: ${response.body?.string()?.take(200)}")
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
                ?: return null.also { Log.w("LyricFocusAI", "AI purify: empty response content") }
            val usage = json.optJSONObject("usage")
            if (usage != null) {
                val totalTokens = usage.optLong("total_tokens", 0)
                if (totalTokens > 0) {
                    FocusPreferences.addAiTokens(appContext, totalTokens)
                }
            }
            val finishReason = json.optJSONArray("choices")
                ?.optJSONObject(0)?.optString("finish_reason").orEmpty()
            val rows = parsePurificationResponse(content, lyricInfo.lines.size)
            if (rows == null) {
                Log.w(
                    "LyricFocusAI",
                    "AI purify: invalid response finish=$finishReason raw=${content.take(240)}"
                )
                return null
            }
            val result = AiLyricPurification.apply(lyricInfo, rows)
            if (result == null) {
                Log.w("LyricFocusAI", "AI purify: rejected non-deletion-only or empty result title=$title")
            } else {
                Log.i(
                    "LyricFocusAI",
                    "AI purify ok: changed=${result.changed} " +
                        "${lyricInfo.lines.size} -> ${result.info.lines.size} lines title=$title"
                )
            }
            return result
        }
    }

    private fun parsePurificationResponse(
        rawOutput: String,
        lineCount: Int
    ): List<AiLyricPurification.CleanedLine>? {
        val start = rawOutput.indexOf('{')
        val end = rawOutput.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            val root = JSONObject(rawOutput.substring(start, end + 1))
            val lines = root.optJSONArray("lines") ?: return null
            if (lines.length() != lineCount) return null
            val rows = ArrayList<AiLyricPurification.CleanedLine>(lineCount)
            for (index in 0 until lineCount) {
                val obj = lines.optJSONObject(index) ?: return null
                if (obj.optInt("i", -1) != index) return null
                if (!obj.has("original") || !obj.has("translation")) return null
                val original = if (obj.isNull("original")) "" else obj.optString("original")
                val translation = if (obj.isNull("translation")) "" else obj.optString("translation")
                rows.add(AiLyricPurification.CleanedLine(original, translation))
            }
            rows
        } catch (e: Exception) {
            Log.w("LyricFocusAI", "AI purify JSON parse error: ${e.message}")
            null
        }
    }

    private fun buildPurificationPayload(
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): JSONObject {
        val systemPrompt = withCustomInstruction(AiLyricPurification.SYSTEM_PROMPT)
        val lines = JSONArray()
        lyricInfo.lines.forEachIndexed { index, line ->
            lines.put(JSONObject().apply {
                put("i", index)
                put("original", line.text)
                put("translation", line.translation.orEmpty())
            })
        }
        val input = JSONObject().apply {
            put("title", title)
            put("artist", artist)
            put("source", lyricInfo.source)
            put("lines", lines)
        }

        return JSONObject().apply {
            put("model", FocusPreferences.getAiApiModel(appContext))
            put("temperature", 0)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", input.toString())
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
            6. 原文里的演唱者/角色标注、括号、符号、大小写和特殊写法必须原样保留，只翻译歌词文字本身，不要顺便净化或改写原文格式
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
     * 把用户自定义的额外要求追加到系统提示词末尾。
     * 只做追加，不覆盖内置的格式约束，避免用户指令破坏 LRC 输出规则导致解析失败。
     */
    private fun withCustomInstruction(basePrompt: String): String {
        val custom = FocusPreferences.getAiCustomPrompt(appContext).trim()
        if (custom.isBlank()) return basePrompt
        return buildString {
            append(basePrompt)
            append("\n\n额外要求（在不违反以上规则的前提下优先遵守）：\n")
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
     * 缓存必须能反映「输入歌词 + 模型 + 指令」：改了净化提示词、模型或额外要求后
     * 应重新请求，而不是拿旧结果冒充新风格；输入歌词、译文变化也会生成新 key。
     */
    private fun buildCacheKey(
        type: String,
        lyricInfo: LyricInfo,
        title: String,
        artist: String
    ): String {
        val inputFingerprint = buildString {
            append("type=").append(type).append('\n')
            append("title=").append(title).append('\n')
            append("artist=").append(artist).append('\n')
            append("source=").append(lyricInfo.source).append('\n')
            append("offset=").append(lyricInfo.offset).append('\n')
            lyricInfo.lines.forEachIndexed { index, line ->
                append(index).append('\u001f')
                append(line.time).append('\u001f')
                append(line.text).append('\u001f')
                append(line.translation.orEmpty()).append('\u001f')
                append(line.reading.orEmpty()).append('\n')
            }
        }
        val parts = ArrayList<String>()
        parts.add(type)
        parts.add(sha256Hex(inputFingerprint))
        parts.add(FocusPreferences.getAiApiBaseUrl(appContext).trim().trimEnd('/'))
        parts.add(FocusPreferences.getAiApiModel(appContext).trim())
        parts.add(sha256Hex(FocusPreferences.getAiCustomPrompt(appContext).trim()))
        if (type == AiLyricCacheStore.TYPE_TRANSLATE) {
            parts.add(FocusPreferences.getAiTargetLanguage(appContext).trim())
            parts.add(TRANSLATE_PROMPT_VERSION)
        } else {
            parts.add(AiLyricPurification.PROMPT_VERSION)
        }
        return parts.joinToString("|")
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

    fun getCacheSizeBytes(): Long = cacheStore.getCacheSizeBytes()

    fun getCacheCount(): Int = cacheStore.getCacheCount()

    fun clearCache() {
        cacheStore.clearAll()
        FocusPreferences.setAiCacheSizeBytes(appContext, 0L)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val FINAL_BLOCK = Regex("""\[FINAL\](.*?)\[/FINAL\]""", RegexOption.DOT_MATCHES_ALL)
        private const val TRANSLATE_PROMPT_VERSION = "translate-v1"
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
