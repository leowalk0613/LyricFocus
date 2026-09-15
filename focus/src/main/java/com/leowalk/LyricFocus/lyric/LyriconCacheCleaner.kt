package com.leowalk.LyricFocus.lyric

import android.os.Environment
import android.util.Log
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.util.RootHelper
import java.io.File

/**
 * 清除 LyricProvider 写入各音乐 App 的歌词磁盘缓存。
 *
 * 对应 LyricProvider 源码中的缓存位置：
 * - 网易云 / 荣耀云音乐：`getExternalFilesDir("LyriconDownload")`
 *   （`Android/data/<pkg>/files/LyriconDownload`），失败时回落到 `filesDir/LyriconDownload`
 * - QQ 音乐 / QQ 音乐 HD / 波点：`filesDir/lyricon/lyrics/...`
 * - Spotify：`cacheDir/lyricon/lyric/...`
 *
 * 新歌首次无歌词时可能把空结果落盘，之后播放器有歌词了也不会再拉，需清缓存。
 */
object LyriconCacheCleaner {

    private const val TAG = "LyriconCacheCleaner"

    /** 明确使用磁盘歌词缓存的包名（来自 LyricProvider Constants） */
    private val knownCachePackages = linkedSetOf(
        "com.netease.cloudmusic",
        "com.hihonor.cloudmusic",
        "com.tencent.qqmusic",
        "com.tencent.qqmusicpad",
        "cn.wenyu.bodian",
        "com.spotify.music",
    )

    data class ClearResult(
        val needRoot: Boolean = false,
        val clearedPaths: List<String> = emptyList(),
        val error: String? = null,
    ) {
        val clearedCount: Int get() = clearedPaths.size
    }

    fun candidatePackages(): Set<String> =
        knownCachePackages + FocusPreferences.defaultMusicPackages()

    /** 各包可能存在的 LyricProvider 歌词缓存目录 */
    fun cacheDirectoriesFor(packageName: String): List<String> {
        val externalBase = Environment.getExternalStorageDirectory().absolutePath
        return listOf(
            "$externalBase/Android/data/$packageName/files/LyriconDownload",
            "/data/data/$packageName/files/LyriconDownload",
            "/data/user/0/$packageName/files/LyriconDownload",
            "/data/data/$packageName/files/lyricon",
            "/data/user/0/$packageName/files/lyricon",
            "/data/data/$packageName/cache/lyricon",
            "/data/user/0/$packageName/cache/lyricon",
        )
    }

    fun clearAll(): ClearResult {
        val targets = candidatePackages()
            .flatMap { cacheDirectoriesFor(it) }
            .distinct()

        val cleared = mutableListOf<String>()

        // 外部 LyriconDownload：部分机型无 Root 也能删（Android/data 可读写时）
        for (path in targets.filter { it.contains("/Android/data/") }) {
            if (deleteDirect(path)) {
                cleared.add(path)
            }
        }

        val remaining = targets.filter { it !in cleared }
        if (remaining.isEmpty()) {
            return ClearResult(clearedPaths = cleared)
        }

        if (!RootHelper.checkRootAccess()) {
            return if (cleared.isNotEmpty()) {
                ClearResult(clearedPaths = cleared)
            } else {
                ClearResult(needRoot = true)
            }
        }

        return try {
            for (path in remaining) {
                if (!pathExistsViaRoot(path)) continue
                RootHelper.runSuCommand("rm -rf '$path'", ignoreExitCode = true)
                if (!pathExistsViaRoot(path)) {
                    cleared.add(path)
                    Log.d(TAG, "cleared $path")
                } else {
                    Log.w(TAG, "failed to clear $path")
                }
            }
            ClearResult(clearedPaths = cleared)
        } catch (e: Exception) {
            Log.e(TAG, "clearAll failed", e)
            ClearResult(clearedPaths = cleared, error = e.message)
        }
    }

    private fun deleteDirect(path: String): Boolean {
        return try {
            val dir = File(path)
            if (!dir.exists()) return false
            dir.deleteRecursively() && !dir.exists()
        } catch (_: Exception) {
            false
        }
    }

    private fun pathExistsViaRoot(path: String): Boolean =
        RootHelper.fileExists(path) || RootHelper.isDirectory(path)
}
