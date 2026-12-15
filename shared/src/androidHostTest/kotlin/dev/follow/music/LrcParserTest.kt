package dev.follow.music

import dev.follow.music.core.LyricLine
import dev.follow.music.lyrics.LrcParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LrcParserTest {

    @Test
    fun parses_standard_lrc_with_offset() {
        val raw = """
            [offset:-500]
            [00:01.00]第一行
            [00:12.50]第二行
        """.trimIndent()

        val document = LrcParser.parse(raw, "test")

        assertEquals(2, document.lines.size)
        assertEquals(500L, document.lines[0].startMs)
        assertEquals(12_000L, document.lines[1].startMs)
        assertEquals(12_000L, document.lines[0].endMs)
    }

    @Test
    fun expands_multiple_timestamps_on_one_line() {
        val raw = """
            [00:10.00][01:20.00]副歌
        """.trimIndent()

        val document = LrcParser.parse(raw, "test")

        assertEquals(2, document.lines.size)
        assertEquals("副歌", document.lines[1].text)
        assertEquals(80_000L, document.lines[1].startMs)
    }

    @Test
    fun parses_netease_yrc_word_timings() {
        val raw = "[28480,11820](28480,160,0)あ(28640,420,0)な(29060,230,0)た"

        val document = LrcParser.parse(raw, "netease")
        val line = document.lines.single()

        assertEquals("あなた", line.text)
        assertEquals(28_480L, line.startMs)
        assertEquals(40_300L, line.endMs)
        assertEquals(3, line.words.size)
        assertEquals(28_640L, line.words[1].startMs)
        assertTrue(line.hasWordTiming)
    }

    @Test
    fun parses_qq_qrc_word_timings() {
        val raw = """
            [ti:孤勇者]
            [0,7433]孤(0,2192)勇(2192,219)者 (2411,159)(《(2570,198)英(2768,166)
            [7433,789]词：(7433,263)
        """.trimIndent()

        val document = LrcParser.parse(raw, "QQ 音乐 · 逐字")

        assertEquals(2, document.lines.size)
        val line = document.lines[0]
        assertEquals("孤勇者 (《英", line.text)
        assertEquals(0L, line.startMs)
        assertEquals(7_433L, line.endMs)
        assertTrue(line.hasWordTiming)
        assertEquals(2_192L, line.words[0].endMs)
        assertEquals("者 ", line.words[2].text)
        assertEquals(2_570L, line.words[2].endMs)
        assertEquals(2_570L, line.words[3].startMs)
        assertEquals(1_000L, LrcParser.parse("[0,1000]你(0,500)好(500,500)", "QQ").lines.single().endMs)
    }

    @Test
    fun skips_credit_json_lines_and_keeps_word_sync() {
        val raw = """
            {"t":0,"c":[{"tx":"作词: "}]}
            [1000,2000](1000,500,0)Hello (1500,500,0)world
        """.trimIndent()

        val document = LrcParser.parse(raw, "netease")

        assertEquals(1, document.lines.size)
        assertEquals("Hello world", document.lines.single().text)
    }

    @Test
    fun merges_translation_by_start_time() {
        val main = LrcParser.parse("[00:05.00]こんにちは", "netease")
        val translation = LrcParser.parseTranslation("[00:05.20]你好")

        val merged = LrcParser.attachTranslation(main.lines, translation)

        assertEquals("你好", merged.single().translation)
    }

    @Test
    fun drops_lines_without_timestamps() {
        val document = LrcParser.parse("这行没有时间轴", "test")

        assertTrue(document.lines.isEmpty())
    }

    @Test
    fun tail_line_gets_readable_duration() {
        val document = LrcParser.parse("[00:10.00]只有一行", "test")

        val line: LyricLine = document.lines.single()
        assertEquals(14_000L, line.endMs)
    }
}
