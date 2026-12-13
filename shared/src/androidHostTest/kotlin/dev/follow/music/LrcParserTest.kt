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
