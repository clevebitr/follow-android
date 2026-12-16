package dev.follow.music

import dev.follow.music.lyrics.LrcParser
import dev.follow.music.ui.lyrics.duetRightAlignedSpeakers
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricDuetLayoutTest {

    @Test
    fun 对唱歌手按首次出现顺序左右交替() {
        val lines = LrcParser.parse(
            """
                [00:01.00]A：第一句
                [00:02.00]第二句
                [00:03.00]B：第三句
                [00:04.00]第四句
                [00:05.00]C：第五句
            """.trimIndent(),
            "test",
        ).lines

        assertEquals(setOf("B"), duetRightAlignedSpeakers(lines))
    }

    @Test
    fun 无显式主唱时突然出现的歌手名放右对齐() {
        val lines = LrcParser.parse(
            """
                [00:01.00]第一句
                [00:02.00]第二句
                [00:03.00]歌曲家：第三句
                [00:04.00]第四句
            """.trimIndent(),
            "test",
        ).lines

        assertEquals(setOf("歌曲家"), duetRightAlignedSpeakers(lines))
    }

    @Test
    fun 显式主唱标签固定居左() {
        val lines = LrcParser.parse(
            """
                [00:01.00]嘉宾：第一句
                [00:02.00]第二句
                [00:03.00]主唱：第三句
                [00:04.00]第四句
            """.trimIndent(),
            "test",
        ).lines

        assertEquals(setOf("嘉宾"), duetRightAlignedSpeakers(lines))
    }

    @Test
    fun 无歌手或只有一位歌手时不出现右对齐声部() {
        val plain = LrcParser.parse("[00:01.00]只有主唱", "test").lines
        val solo = LrcParser.parse("[00:01.00]A：一个人\n[00:02.00]第二句", "test").lines

        assertEquals(emptySet(), duetRightAlignedSpeakers(plain))
        assertEquals(emptySet(), duetRightAlignedSpeakers(solo))
    }
}
