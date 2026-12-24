package dev.follow.tv.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrcParserEdgeTest {

    @Test
    fun parseSupportsMultipleTimestampsOnOneLine() {
        val document = LrcParser.parse("[00:01.00][00:02.50]同一句", "测试")
        assertEquals(2, document.lines.size)
        assertEquals(listOf(1_000L, 2_500L), document.lines.map { it.startMs })
        assertEquals(listOf("同一句", "同一句"), document.lines.map { it.text })
        assertEquals(2_500L, document.lines[0].endMs)
        assertEquals(6_500L, document.lines[1].endMs)
    }

    @Test
    fun parseAppliesPositiveAndNegativeOffset() {
        val positive = LrcParser.parse("[offset:+500]\n[00:01.00]第一行", "测试")
        assertEquals(1, positive.lines.size)
        assertEquals(1_500L, positive.lines.single().startMs)

        val negative = LrcParser.parse("[offset:-500]\n[00:01.00]第一行", "测试")
        assertEquals(1, negative.lines.size)
        assertEquals(500L, negative.lines.single().startMs)

        val clamped = LrcParser.parse("[offset:-1000]\n[00:00.10]开头", "测试")
        assertEquals(1, clamped.lines.size)
        assertEquals(0L, clamped.lines.single().startMs)
    }

    @Test
    fun attachTranslationMatchesWithin800msAndIgnoresBeyond() {
        val lines = LrcParser.parse(
            "[00:01.00]第一行\n[00:05.00]第二行\n[00:08.00]第三行",
            "测试",
        ).lines
        val translation = LrcParser.parseTranslation(
            "[00:01.80]line one\n[00:04.20]line two\n[00:08.801]line three"
        )
        val merged = LrcParser.attachTranslation(lines, translation)
        assertEquals("line one", merged[0].translation)
        assertEquals("line two", merged[1].translation)
        assertNull(merged[2].translation)
    }

    @Test
    fun parseIgnoresLinesWithoutTimestamps() {
        val raw = """
            [ar:歌手]
            [ti:歌名]
            普通文本行
            [00:02.00]有效行
            [00:04.00]
        """.trimIndent()
        val document = LrcParser.parse(raw, "测试")
        assertEquals(1, document.lines.size)
        assertEquals("有效行", document.lines.single().text)
        assertEquals(2_000L, document.lines.single().startMs)
        assertEquals(6_000L, document.lines.single().endMs)

        val translation = LrcParser.parseTranslation("无时间轴行\n[00:02.00]译文")
        assertEquals(mapOf(2_000L to "译文"), translation)
    }
}
