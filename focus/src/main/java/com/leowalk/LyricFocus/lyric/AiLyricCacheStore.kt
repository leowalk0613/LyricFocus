package com.leowalk.LyricFocus.lyric

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

internal fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    return digest.digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
}

/**
 * AI 翻译 / 歌词净化共用的磁盘缓存和进程内内存缓存。
 *
 * 内存缓存是伴生对象：设置页的「清除缓存」新建一个 Store 实例时，也必须立刻让
 * LyricService 里正在使用的缓存失效，否则清完缓存仍然会命中旧结果。
 */
class AiLyricCacheStore(context: Context) {

    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME)

    data class Entry(
        val key: String,
        val file: File,
        val type: String,
        val model: String,
        val title: String,
        val artist: String,
        val album: String,
        val source: String,
        val timestamp: Long,
        val lineCount: Int,
        val sizeBytes: Long,
        val legacy: Boolean,
        val changed: Boolean,
        val searchText: String
    ) {
        val typeLabel: String
            get() = when {
                type == TYPE_PURIFY && !changed -> "歌词净化（无需修改）"
                type == TYPE_PURIFY -> "歌词净化（有修改）"
                type == TYPE_TRANSLATE -> "AI 翻译"
                type == "polish" -> "旧版润色"
                else -> "旧版缓存"
            }

        fun matches(query: String): Boolean {
            val tokens = query.trim().lowercase()
                .split(Regex("\\s+"))
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return true
            return tokens.all { searchText.contains(it) }
        }
    }

    fun getMemory(key: String): LyricInfo? = memoryCache[key]

    fun remember(key: String, info: LyricInfo) {
        memoryCache[key] = info
    }

    /** 读取缓存：进程内命中优先，其次磁盘。 */
    fun load(key: String): LyricInfo? {
        getMemory(key)?.let { return it }
        val loaded = loadFromDisk(key) ?: return null
        remember(key, loaded)
        return loaded
    }

    fun save(
        key: String,
        type: String,
        info: LyricInfo,
        title: String,
        artist: String,
        model: String,
        promptVersion: String,
        changed: Boolean = true
    ): Boolean {
        return try {
            cacheDir.mkdirs()
            val root = JSONObject().apply {
                put("schema", SCHEMA_VERSION)
                put("key", key)
                put("type", type)
                put("timestamp", System.currentTimeMillis())
                put("model", model)
                put("promptVersion", promptVersion)
                put("title", title.ifBlank { info.title })
                put("artist", artist.ifBlank { info.artist })
                put("album", info.album)
                put("source", info.source)
                put("lineCount", info.lines.size)
                put("changed", changed)
                put("data", infoToJson(info))
            }
            val file = fileForKey(key)
            val temp = File(cacheDir, file.name + ".tmp")
            temp.writeText(root.toString())
            if (file.exists() && !file.delete()) {
                temp.delete()
                return false
            }
            if (!temp.renameTo(file)) {
                temp.delete()
                Log.w(TAG, "Failed to rename AI cache temp file ${temp.name}")
                return false
            }
            remember(key, info)
            Log.d(TAG, "AI cache saved: $type title=$title lines=${info.lines.size}")
            true
        } catch (e: Exception) {
            Log.w(TAG, "AI cache write error: ${e.message}")
            false
        }
    }

    /** 给缓存管理页用：列出磁盘里所有可识别记录（含旧版格式，方便用户删除）。 */
    fun listEntries(): List<Entry> {
        if (!cacheDir.exists()) return emptyList()
        val files = cacheDir.listFiles() ?: return emptyList()
        val entries = ArrayList<Entry>()
        for (file in files) {
            if (!file.isFile || file.name.endsWith(".tmp")) continue
            val root = try {
                JSONObject(file.readText())
            } catch (_: Exception) {
                continue
            }
            val data = root.optJSONObject("data") ?: continue
            val lines = data.optJSONArray("lines")
            val legacy = root.optInt("schema", 1) < SCHEMA_VERSION
            val rawKey = root.optString("key", file.name)
            val keyParts = rawKey.split("|")
            val type = root.optString("type", if (legacy) "legacy" else "")
            val title = root.optString("title").ifBlank {
                data.optString("title").ifBlank { keyParts.getOrNull(1).orEmpty() }
            }
            val artist = root.optString("artist").ifBlank {
                data.optString("artist").ifBlank { keyParts.getOrNull(2).orEmpty() }
            }
            val album = data.optString("album", "")
            val source = root.optString("source").ifBlank { data.optString("source", "") }
            val lineCount = if (lines != null) lines.length() else contentLines(data).size
            val changed = root.optBoolean("changed", true)
            val searchText = buildString {
                append(buildSearchText(title, artist, album, source, contentLines(data)))
                if (type == TYPE_PURIFY && !changed) append("\n无需修改 无需净化\n")
            }
            entries.add(
                Entry(
                    key = rawKey,
                    file = file,
                    type = type,
                    model = root.optString("model", ""),
                    title = title,
                    artist = artist,
                    album = album,
                    source = source,
                    timestamp = root.optLong("timestamp", file.lastModified()),
                    lineCount = lineCount,
                    sizeBytes = file.length(),
                    legacy = legacy,
                    changed = changed,
                    searchText = searchText
                )
            )
        }
        return entries.sortedByDescending { it.timestamp }
    }

    fun deleteEntry(entry: Entry): Boolean {
        memoryCache.remove(entry.key)
        return try {
            entry.file.delete()
        } catch (_: Exception) {
            false
        }
    }

    fun deleteEntries(entries: Collection<Entry>): Int {
        var deleted = 0
        for (entry in entries) {
            if (deleteEntry(entry)) deleted++
        }
        return deleted
    }

    fun clearAll(): Int {
        var deleted = 0
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && try {
                file.delete()
            } catch (_: Exception) {
                false
            }) {
                deleted++
            }
        }
        memoryCache.clear()
        return deleted
    }

    fun getCacheCount(): Int = cacheDir.listFiles()?.count { it.isFile && !it.name.endsWith(".tmp") } ?: 0

    fun getCacheSizeBytes(): Long = cacheDir.listFiles()
        ?.filter { it.isFile && !it.name.endsWith(".tmp") }
        ?.sumOf { it.length() } ?: 0L

    private fun fileForKey(key: String): File = File(cacheDir, sha256Hex(key))

    private fun loadFromDisk(key: String): LyricInfo? {
        val file = fileForKey(key)
        if (!file.exists()) return null
        return try {
            val root = JSONObject(file.readText())
            if (root.optInt("schema", 1) < SCHEMA_VERSION) {
                file.delete()
                return null
            }
            infoFromJson(root.getJSONObject("data"))
        } catch (e: Exception) {
            Log.w(TAG, "AI cache read error: ${e.message}")
            file.delete()
            null
        }
    }

    private fun contentLines(data: JSONObject): List<JSONObject> {
        val lines = data.optJSONArray("lines") ?: return emptyList()
        return (0 until lines.length()).mapNotNull { lines.optJSONObject(it) }
    }

    private fun buildSearchText(
        title: String,
        artist: String,
        album: String,
        source: String,
        lines: List<JSONObject>
    ): String {
        val builder = StringBuilder()
        appendField(builder, title)
        appendField(builder, artist)
        appendField(builder, album)
        appendField(builder, source)
        for (line in lines) {
            appendField(builder, line.optString("text", ""))
            appendField(builder, line.optString("translation", ""))
            appendField(builder, line.optString("reading", ""))
            // 旧版 AI 润色缓存的结果存在 polished 里，也纳入搜索。
            appendField(builder, line.optString("polished", ""))
        }
        return builder.toString().lowercase()
    }

    private fun appendField(builder: StringBuilder, value: String) {
        if (value.isNotBlank()) builder.append(value).append('\n')
    }

    private fun infoToJson(info: LyricInfo): JSONObject {
        val lines = JSONArray()
        for (line in info.lines) {
            lines.put(JSONObject().apply {
                put("time", line.time)
                put("text", line.text)
                line.translation?.takeIf { it.isNotBlank() }?.let { put("translation", it) }
                line.reading?.takeIf { it.isNotBlank() }?.let { put("reading", it) }
            })
        }
        return JSONObject().apply {
            put("title", info.title)
            put("artist", info.artist)
            put("album", info.album)
            put("offset", info.offset)
            put("source", info.source)
            put("lines", lines)
        }
    }

    private fun infoFromJson(data: JSONObject): LyricInfo {
        val linesArray = data.getJSONArray("lines")
        val lines = (0 until linesArray.length()).map { index ->
            val obj = linesArray.getJSONObject(index)
            LyricLine(
                time = obj.getLong("time"),
                text = obj.getString("text"),
                translation = obj.optString("translation").takeIf { it.isNotBlank() },
                reading = obj.optString("reading").takeIf { it.isNotBlank() }
            )
        }
        return LyricInfo(
            title = data.optString("title"),
            artist = data.optString("artist"),
            album = data.optString("album"),
            offset = data.optLong("offset"),
            lines = lines,
            source = data.optString("source")
        )
    }

    companion object {
        private const val TAG = "AiLyricCache"
        private const val CACHE_DIR_NAME = "AiLyricCache"
        const val SCHEMA_VERSION = 2
        const val TYPE_TRANSLATE = "translate"
        const val TYPE_PURIFY = "purify"

        private val memoryCache = ConcurrentHashMap<String, LyricInfo>()
    }
}
