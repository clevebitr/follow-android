package dev.follow.music

import dev.follow.music.core.LogLevel
import dev.follow.music.core.parseLogText
import kotlin.test.Test
import kotlin.test.assertEquals

class LogViewerTest {

    @Test
    fun parses_levels_tags_and_keeps_unparsed_lines() {
        val document = parseLogText(
            "12:00:01 I/net: GET https://example.com/a -> 200（3ms）\n" +
                "12:00:02 W/player: 播放器错误\n" +
                "12:00:03 E/sync: 上传失败\n" +
                "stack line without timestamp\n",
        )

        assertEquals(4, document.entries.size)
        assertEquals(LogLevel.Info, document.entries[0].level)
        assertEquals("net", document.entries[0].tag)
        assertEquals(LogLevel.Warn, document.entries[1].level)
        assertEquals(LogLevel.Error, document.entries[2].level)
        assertEquals(LogLevel.Other, document.entries[3].level)
        assertEquals("stack line without timestamp", document.entries[3].raw)
    }

    @Test
    fun trailing_newline_does_not_create_extra_line() {
        val document = parseLogText("12:00:01 I/app: 启动\n")

        assertEquals(1, document.entries.size)
    }

    @Test
    fun tags_are_sorted_by_frequency_then_name() {
        val document = parseLogText(
            "12:00:01 I/net: a\n" +
                "12:00:02 I/player: b\n" +
                "12:00:03 I/net: c\n" +
                "12:00:04 I/artist: d\n" +
                "12:00:05 I/album: e\n",
        )

        assertEquals(listOf("net", "album", "artist", "player"), document.tags)
    }
}
