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
    fun 括号包裹的行词级歌词标为和声副行() {
        val raw = """
            [0,4000](0,500,0)主(500,500,0)句
            [1000,2000](1000,400,0)（(1400,400,0)和(1800,200,0)声(2000,200,0)）
        """.trimIndent()

        val document = LrcParser.parse(raw, "netease")
        val main = document.lines[0]
        val backing = document.lines[1]

        assertEquals(false, main.isBacking)
        assertEquals(true, backing.isBacking)
        assertEquals("和声", backing.text)
        assertEquals(backing.text, backing.words.joinToString("") { it.text })
        assertEquals(2, backing.words.size)
    }

    @Test
    fun 括号包裹的整行LRC也标为和声副行() {
        val raw = """
            [00:01.00]主句
            [00:02.00]（和声句）
            [00:03.00](和声句二)
        """.trimIndent()

        val document = LrcParser.parse(raw, "test")

        assertEquals(false, document.lines[0].isBacking)
        assertEquals(true, document.lines[1].isBacking)
        assertEquals("和声句", document.lines[1].text)
        assertEquals(true, document.lines[2].isBacking)
        assertEquals("和声句二", document.lines[2].text)
    }

    @Test
    fun 空心括号不当作和声副行() {
        val document = LrcParser.parse("[00:01.00]主句\n[00:02.00]（）", "test")
        assertEquals(false, document.lines[1].isBacking)
    }

    @Test
    fun 首尾恰好是括号但不包住整行的不当作副行() {
        val document = LrcParser.parse("[00:01.00](Hello) world (yeah)\n[00:02.00](A)(B)", "test")

        assertEquals(false, document.lines[0].isBacking)
        assertEquals("(Hello) world (yeah)", document.lines[0].text)
        assertEquals(false, document.lines[1].isBacking)
    }

    @Test
    fun 括号不配对或全半角混用的不当作副行() {
        val document = LrcParser.parse("[00:01.00]（和声]\n[00:02.00](和声）", "test")

        assertEquals(false, document.lines[0].isBacking)
        assertEquals(false, document.lines[1].isBacking)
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

    @Test
    fun 对唱歌手前缀去正文并向后续行继承() {
        val raw = """
            [00:01.00]A：第一句
            [00:03.00]第二句
            [00:05.00]B：第三句
            [00:07.00]第四句
        """.trimIndent()

        val lines = LrcParser.parse(raw, "test").lines

        assertEquals(listOf("第一句", "第二句", "第三句", "第四句"), lines.map { it.text })
        assertEquals(listOf("A", "A", "B", "B"), lines.map { it.speaker })
        assertEquals(listOf(true, false, true, false), lines.map { it.speakerMarked })
    }

    @Test
    fun 对唱前缀支持半角冒号角色名与双人名() {
        val raw = """
            [00:01.00]男: 第一句
            [00:02.00]女：第二句
            [00:03.00]A/B：第三句
            [00:04.00]合唱：第四句
            [00:05.00]曲婉婷：第五句
        """.trimIndent()

        val lines = LrcParser.parse(raw, "test").lines

        assertEquals(listOf("第一句", "第二句", "第三句", "第四句", "第五句"), lines.map { it.text })
        assertEquals(listOf("男", "女", "A/B", "合唱", "曲婉婷"), lines.map { it.speaker })
    }

    @Test
    fun 对唱前缀不误伤制作信息与标点行() {
        val raw = """
            [00:01.00]作词：某人
            [00:02.00]编曲 : 某某
            [00:03.00]词：某人
            [00:04.00]注意，这里：不是前缀
        """.trimIndent()

        val lines = LrcParser.parse(raw, "test").lines

        assertEquals("作词：某人", lines[0].text)
        assertEquals(null, lines[0].speaker)
        assertEquals("编曲 : 某某", lines[1].text)
        assertEquals(null, lines[1].speaker)
        assertEquals("词：某人", lines[2].text)
        assertEquals(null, lines[2].speaker)
        assertEquals("注意，这里：不是前缀", lines[3].text)
        assertEquals(null, lines[3].speaker)
    }

    @Test
    fun 单独一行的艺术家标签作用于后续歌词() {
        val raw = """
            [00:01.00]艺术家：
            [00:02.00]第一句
            [00:03.00]第二句
        """.trimIndent()

        val lines = LrcParser.parse(raw, "test").lines

        assertEquals(listOf("第一句", "第二句"), lines.map { it.text })
        assertEquals(listOf("艺术家", "艺术家"), lines.map { it.speaker })
        assertEquals(listOf(true, false), lines.map { it.speakerMarked })
    }

    @Test
    fun 无时间轴的艺术家标签作用于下一句歌词() {
        val raw = """
            艺术家：
            [00:02.00]第一句
            [00:03.00]第二句
        """.trimIndent()

        val lines = LrcParser.parse(raw, "test").lines

        assertEquals(listOf("第一句", "第二句"), lines.map { it.text })
        assertEquals(listOf("艺术家", "艺术家"), lines.map { it.speaker })
        assertEquals(listOf(true, false), lines.map { it.speakerMarked })
    }

    @Test
    fun 对唱前缀在qrc词级歌词里同步去掉并保留词时间() {
        val raw = """
            [0,2000]歌(0,200)手(200,200)：(400,200)你(600,500)好(1100,500)
            [2000,1300]B(2000,200)：(2200,200)再(2400,400)见(2800,300)
        """.trimIndent()

        val lines = LrcParser.parse(raw, "QQ")

        assertEquals("你好", lines.lines[0].text)
        assertEquals(listOf("你", "好"), lines.lines[0].words.map { it.text })
        assertEquals(600L, lines.lines[0].words[0].startMs)
        assertEquals(lines.lines[0].text, lines.lines[0].words.joinToString("") { it.text })
        assertEquals("歌手", lines.lines[0].speaker)
        assertEquals("再见", lines.lines[1].text)
        assertEquals("B", lines.lines[1].speaker)
        assertEquals(listOf("再", "见"), lines.lines[1].words.map { it.text })
    }
}
