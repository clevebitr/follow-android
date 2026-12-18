package dev.follow.music.ui.preview

import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord

/**
 * 预览用的歌词样本。
 *
 * 提供多种行型样本：带词级时间轴的短句、会折行的长句、只有行级时间轴的句子等。
 * 歌词页的排版与逐字高亮靠这些样本人工核对，修改渲染逻辑时先查看对应预览。
 */
internal object LyricSamples {

    /** 逐字样本：每两个字切一段，时间在整行内均分。 */
    val wordByWord: List<LyricLine> = listOf(
        line("夜色在窗外慢慢退下去", startMs = 0L, endMs = 3_600L, chunk = 2),
        line("灯把房间照成一片浅蓝", startMs = 3_800L, endMs = 7_400L, chunk = 2),
        line("我数着呼吸等天亮", startMs = 7_600L, endMs = 10_800L, chunk = 2),
        line("像等一封迟到的信", startMs = 11_000L, endMs = 14_200L, chunk = 2),
        line("窗外的风停在树梢", startMs = 14_400L, endMs = 17_600L, chunk = 2),
    )

    /** 折行样本：单行文本超过手机宽度，用于检查折行后逐字高亮是否正确。 */
    val wrapped: List<LyricLine> = listOf(
        line("如果这一句歌词足够长它就会在手机上折成两行", startMs = 0L, endMs = 5_200L, chunk = 2),
        line("折行之后逐字高亮仍然只能亮到正在唱的那个字而不是整句", startMs = 5_400L, endMs = 10_600L, chunk = 2),
        line("上一行的尾部已经在行首的高亮位置之外也不能被误熄", startMs = 10_800L, endMs = 16_000L, chunk = 2),
        line("唱完的行整行点亮，正在唱的行按字符推进", startMs = 16_200L, endMs = 21_400L, chunk = 2),
    )

    /** 行级样本：没有词级时间轴，整行在行首一次点亮。 */
    val lineLevel: List<LyricLine> = listOf(
        plain("这一段只有行级时间轴没有逐字信息", startMs = 0L, endMs = 3_600L),
        plain("因此它应该在行首整行点亮", startMs = 3_800L, endMs = 7_400L),
        plain("而不是按行内进度推测唱到了哪个字", startMs = 7_600L, endMs = 11_200L),
        plain("带翻译的行同样整行点亮", startMs = 11_400L, endMs = 15_000L, translation = "Translation stays right under the line"),
    )

    /** 圆点样本：首行前保留前奏空白，两行之间保留间奏，用于检查等待圆点的位置与点亮进度。 */
    val withInterlude: List<LyricLine> = listOf(
        line("前奏之后的第一句", startMs = 5_000, endMs = 8_600, chunk = 2),
        line("唱完之后留一段间奏", startMs = 13_200, endMs = 16_400, chunk = 2),
    )

    /** 对唱样本：主句下方显示一条副行，用于检查副行的展开与右对齐。 */
    val withBacking: List<LyricLine> = listOf(
        line("主唱这一句先唱", startMs = 0L, endMs = 3_600L, chunk = 2),
        line("和声在右侧接上", startMs = 1_800L, endMs = 4_600L, chunk = 2).copy(isBacking = true),
        line("主唱再接下一句", startMs = 4_800L, endMs = 8_000L, chunk = 2),
    )

    /** 每 [chunk] 个字符切一段，将整行时间区间均分给各段。 */
    private fun line(text: String, startMs: Long, endMs: Long, chunk: Int): LyricLine {
        val span = endMs - startMs
        val words = mutableListOf<LyricWord>()
        var cursor = 0

        while (cursor < text.length) {
            val end = (cursor + chunk).coerceAtMost(text.length)
            val index = words.size
            val total = (text.length + chunk - 1) / chunk
            words += LyricWord(
                text = text.substring(cursor, end),
                startMs = startMs + span * index / total,
                endMs = startMs + span * (index + 1) / total,
            )
            cursor = end
        }

        return LyricLine(startMs = startMs, endMs = endMs, text = text, words = words)
    }

    private fun plain(
        text: String,
        startMs: Long,
        endMs: Long,
        translation: String? = null,
    ): LyricLine = LyricLine(startMs = startMs, endMs = endMs, text = text, translation = translation)
}
