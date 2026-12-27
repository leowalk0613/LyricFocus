package com.leowalk.LyricFocus.lyric

/**
 * 歌词净化：通义/OpenAI 兼容模型只负责找出并删除非歌词杂项，程序只接受
 * 「原文中按顺序删掉若干字符」或「整行删除」的结果，绝不允许模型新增或改写歌词。
 * 这样标点、符号、假名注音、反常规写法都不会被模型顺手修正。
 */
object AiLyricPurification {

    const val PROMPT_VERSION = "purify-v1"

    data class CleanedLine(
        val original: String,
        val translation: String
    )

    data class Decision(
        val info: LyricInfo,
        val changed: Boolean
    )

    val SYSTEM_PROMPT = """
        你是歌词净化助手。唯一任务是删除歌词中不属于实际演唱内容的信息。只能删除，不能新增、替换、改写、翻译、纠错，也不能调整标点、大小写、空格或换行。

        输入是一个 JSON 对象：
        {"title":"歌名","artist":"歌手","source":"歌词来源","lines":[{"i":0,"original":"原文（可能为空）","translation":"译文（可能为空）"}]}
        lines 中每个元素是一条带时间轴的歌词记录。

        可能混入的非歌词内容：
        1. 演唱者、角色、声部、组合标注：位于行首或行尾的（A）、（合）、（A·B）、(Miku)、【主唱】、CV：...、feat. ... 等。
        2. 整行的制作、版权、来源信息：作词、作曲、编曲、制作人、混音、母带、声优名单、翻译来自、校对、水印、授权说明、网址、平台名、歌曲标题或版本说明等。
        3. 翻译贡献者给每行统一加上的格式装饰：例如许多译文行都以 "/" 开头。如果这个符号只是译文行首的统一装饰，就删掉它；不要删除译文中间或结尾本来有语义的 "/" 或其他标点。
        4. 其他明确不是由歌手唱出的说明性文字。

        安全规则（必须全部遵守）：
        - 只删除能明确判定为上述杂项的最小片段。例如 "（某人）开始吧" 只删 "（某人）" 及紧邻空白，得到 "开始吧"。
        - 整行都是杂项时，把该行的 original 和 translation 都输出为空字符串；应用会丢弃整行。
        - 不要按括号外观判断。括号里如果是真正唱出的和声、重复句、英文歌词、语气词或口白，必须保留。例如 "(Only god knows)" 若确实是歌词，就保留。
        - 必须原样保留全部歌词标点和特殊写法，包括 "…"、"・"、全角空格、"★"、"☆"、"♪"、＼／、原文错别字、大小写和重复符号。用连字符贴在歌词后的假名注音、译名或英文回响也是歌词的一部分（如 "救済-すくい-"、"旋律-Melody-"、"啓示-Revelation-"），不要当成标注删除，不要修正或改写这些歌词符号。
        - 拿不准是不是非歌词内容时，一律保留原文。
        - 只能少删、不能多删；不要为了“干净”而重写句子或调整行结构。
        - 输出必须和输入 lines 等长且 i 一一对应，不允许新增、合并或调序；不要输出时间戳。
        - 每个输出字段必须逐字符来自输入字段：只能按顺序删掉若干片段，不能新增或替换任何字符（包括空格和标点）。如果做不到某一行，就原样返回该行。
        - 没有译文的行，translation 输出空字符串；字段不能是 null。

        只输出一个 JSON 对象，不要解释，不要 Markdown 代码围栏：
        {"lines":[{"i":0,"original":"净化后的原文","translation":"净化后的译文"}]}
    """.trimIndent()

    /** output 必须是 input 删除若干字符后的结果（即 input 的子序列）。 */
    fun isDeletionOnly(input: String, output: String): Boolean {
        if (output == input) return true
        var inputIndex = 0
        for (char in output) {
            while (inputIndex < input.length && input[inputIndex] != char) {
                inputIndex++
            }
            if (inputIndex >= input.length) return false
            inputIndex++
        }
        return true
    }

    /**
     * 校验并应用模型输出。任何一行不是纯删除（或原文被清空但译文仍有内容）都整份拒绝，
     * 宁可回退原文，也不让模型改坏歌词。
     */
    fun apply(original: LyricInfo, rows: List<CleanedLine>): Decision? {
        if (rows.size != original.lines.size) return null
        val result = ArrayList<LyricLine>(rows.size)
        var changed = false
        for (index in original.lines.indices) {
            val line = original.lines[index]
            val row = rows[index]
            if (!isDeletionOnly(line.text, row.original)) return null
            val oldTranslation = line.translation.orEmpty()
            if (!isDeletionOnly(oldTranslation, row.translation)) return null

            val newTranslation = row.translation.takeIf { it.isNotBlank() }
            if (row.original.isBlank()) {
                // 整行非歌词：原文和译文必须同时清空；只有一半清空视为模型误删，整份拒绝。
                if (newTranslation != null) return null
                changed = true
                continue
            }
            val updated = line.copy(
                text = row.original,
                translation = if (oldTranslation.isBlank() && newTranslation == null) null else newTranslation
            )
            if (updated != line) changed = true
            result.add(updated)
        }
        if (result.isEmpty()) return null
        if (!changed) return Decision(original, changed = false)
        return Decision(
            info = original.copy(
                lines = result,
                source = sourceWithSuffix(original.source, " + AI净化")
            ),
            changed = true
        )
    }

    fun sourceWithSuffix(source: String, suffix: String): String {
        return when {
            source.endsWith(suffix) -> source
            source.isBlank() -> suffix.trim()
            else -> source + suffix
        }
    }
}
