package com.leowalk.LyricFocus.lyric

import androidx.annotation.DrawableRes
import com.leowalk.LyricFocus.FocusPreferences
import com.leowalk.LyricFocus.R

/**
 * 歌词源元数据：名称、一句话说明、图标、是否有可调设置。
 * 新增歌词源时改这里，再在设置页 [com.leowalk.LyricFocus.LyricSourceActivity] 补一个设置分支即可。
 */
data class LyricSourceOption(
    val key: String,
    val label: String,
    val desc: String,
    @DrawableRes val iconRes: Int,
    val hasSettings: Boolean
)

object LyricSourceCatalog {

    fun options(): List<LyricSourceOption> = listOf(
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_AUTO,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_AUTO),
            desc = "网易云播放器优先网易，QQ/小米优先 QQ；失败换另一在线源，再失败用本地 LRC",
            iconRes = R.drawable.ic_music_note,
            hasSettings = false
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_NETEASE,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_NETEASE),
            desc = "有平台歌曲 ID 时直拉，否则搜歌名；含翻译；失败回落本地 LRC",
            iconRes = R.drawable.ic_app_icon_netease,
            hasSettings = false
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_QQ,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_QQ),
            desc = "有歌曲 ID/mid 时直拉，否则搜歌名；优先 QRC（含翻译）；失败回落本地 LRC",
            iconRes = R.drawable.ic_app_icon_qq,
            hasSettings = false
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_LRCLIB,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_LRCLIB),
            desc = "海外开源库按歌名/歌手匹配；不保证曲目完全对应；失败回落本地 LRC",
            iconRes = R.drawable.ic_music_note,
            hasSettings = false
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_SUPERLYRIC,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_SUPERLYRIC),
            desc = "播放时逐行实时推送；无完整时间轴，不支持多行/翻译互换",
            iconRes = R.drawable.ic_music_note,
            hasSettings = true
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_LYRICON,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_LYRICON),
            desc = "经 LyricProvider 一次加载完整歌词（原文+翻译），支持多行等功能",
            iconRes = R.drawable.ic_music_note,
            hasSettings = true
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_LYRICINFO,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_LYRICINFO),
            desc = "读取通知栏 MediaMetadata.extras.lyricInfo 中的 LRC",
            iconRes = R.drawable.ic_info,
            hasSettings = true
        ),
        LyricSourceOption(
            key = FocusPreferences.LYRIC_SOURCE_LOCAL,
            label = FocusPreferences.formatLyricSourceLabel(FocusPreferences.LYRIC_SOURCE_LOCAL),
            desc = "仅匹配本地目录中的 LRC 文件（可自选文件夹）",
            iconRes = R.drawable.ic_home,
            hasSettings = true
        )
    )

    fun of(key: String): LyricSourceOption {
        val all = options()
        return all.firstOrNull { it.key == key } ?: all.first()
    }
}
