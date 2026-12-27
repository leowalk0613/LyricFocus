package com.leowalk.LyricFocus.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiLyricPurificationTest {

    private fun line(
        time: Long,
        text: String,
        translation: String? = null
    ) = LyricLine(time = time, text = text, translation = translation)

    @Test
    fun deletionOnly_allowsRemovingPrefixAndSlash_only() {
        assertTrue(AiLyricPurification.isDeletionOnly("（凪砂）始めよう…", "始めよう…"))
        assertTrue(AiLyricPurification.isDeletionOnly("/开始吧 唯有被选择之人", "开始吧 唯有被选择之人"))
        assertTrue(AiLyricPurification.isDeletionOnly("abc", "abc"))
        assertFalse(AiLyricPurification.isDeletionOnly("abc", "abXc"))
        assertFalse(AiLyricPurification.isDeletionOnly("Only god knows", "Only God knows"))
    }

    @Test
    fun apply_removesRoleTags_metadataLines_andTranslationFormatting() {
        val original = LyricInfo(
            title = "Genuine Revelation",
            artist = "旧fine",
            source = "网易云音乐",
            lines = listOf(
                line(30, "翻译来自LOFTER的@xxx，已经得到授权"),
                line(17_060, "（凪砂）始めよう…選ばれた者だけが", "/开始吧 唯有被选择之人"),
                line(41_100, "（合）Only god knows"),
                line(55_010, "（合）終焉という救済-すくい-贈ろう", "/赠予名为终焉的救赎吧"),
                line(71_010, "純粋な旋律-Melody-", "/那般纯粹的旋律")
            )
        )
        val rows = listOf(
            AiLyricPurification.CleanedLine("", ""),
            AiLyricPurification.CleanedLine("始めよう…選ばれた者だけが", "开始吧 唯有被选择之人"),
            AiLyricPurification.CleanedLine("Only god knows", ""),
            AiLyricPurification.CleanedLine("終焉という救済-すくい-贈ろう", "赠予名为终焉的救赎吧"),
            AiLyricPurification.CleanedLine("純粋な旋律-Melody-", "那般纯粹的旋律")
        )

        val result = AiLyricPurification.apply(original, rows)

        assertNotNull(result)
        result!!
        assertTrue(result.changed)
        val info = result.info
        assertEquals(4, info.lines.size)
        assertEquals(17_060L, info.lines[0].time)
        assertEquals("始めよう…選ばれた者だけが", info.lines[0].text)
        assertEquals("开始吧 唯有被选择之人", info.lines[0].translation)
        assertEquals("Only god knows", info.lines[1].text)
        assertNull(info.lines[1].translation)
        assertEquals("終焉という救済-すくい-贈ろう", info.lines[2].text)
        assertEquals("純粋な旋律-Melody-", info.lines[3].text)
        assertTrue(info.source.endsWith(" + AI净化"))
    }

    @Test
    fun apply_rejectsAnyRewriteOrInsertion() {
        val original = LyricInfo(
            source = "local",
            lines = listOf(line(0, "Pure lyric -Melody-", "/纯粹的旋律"))
        )

        val changedPunctuation = listOf(
            AiLyricPurification.CleanedLine("Pure lyric —Melody—", "纯粹的旋律")
        )
        assertNull(AiLyricPurification.apply(original, changedPunctuation))

        val addedTranslation = listOf(
            AiLyricPurification.CleanedLine("Pure lyric -Melody-", "/纯粹的旋律。")
        )
        assertNull(AiLyricPurification.apply(original, addedTranslation))
    }

    @Test
    fun apply_rejectsHalfDeletedLineAndAllEmptyResult() {
        val original = LyricInfo(
            source = "local",
            lines = listOf(line(0, "（合）Only god knows", "/只有上帝知道"))
        )

        // 原文被清空但译文还留着：整份拒绝。
        assertNull(
            AiLyricPurification.apply(
                original,
                listOf(AiLyricPurification.CleanedLine("", "只有上帝知道"))
            )
        )
        // 整首歌都删光：拒绝。
        assertNull(
            AiLyricPurification.apply(
                original,
                listOf(AiLyricPurification.CleanedLine("", ""))
            )
        )
    }

    @Test
    fun apply_returnsUnchangedDecision_whenNothingChanged_andRejectsRowCountMismatch() {
        val original = LyricInfo(
            source = "local",
            lines = listOf(line(0, "hello"))
        )
        val unchanged = AiLyricPurification.apply(
            original,
            listOf(AiLyricPurification.CleanedLine("hello", ""))
        )
        assertNotNull(unchanged)
        assertFalse(unchanged!!.changed)
        assertEquals(original, unchanged.info)
        assertNull(AiLyricPurification.apply(original, emptyList()))
    }
}
