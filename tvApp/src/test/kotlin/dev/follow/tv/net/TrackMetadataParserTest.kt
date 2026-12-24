package dev.follow.tv.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMetadataParserTest {

    @Test
    fun parsesNeteaseWikiBlocks() {
        val body = """
            {"data":{"blocks":[
              {"code":"OTHER"},
              {"code":"SONG_PLAY_ABOUT_SONG_BASIC","creatives":[
                {"creativeType":"songTag","resources":[{"uiElement":{"mainTitle":{"title":"流行-华语流行"}}}]},
                {"creativeType":"songBizTag","resources":[
                  {"uiElement":{"mainTitle":{"title":"思念"}}},
                  {"uiElement":{"mainTitle":{"title":"治愈"}}}
                ]},
                {"creativeType":"language","uiElement":{"textLinks":[{"text":"国语"}]}},
                {"creativeType":"bpm","uiElement":{"textLinks":[{"text":"69"}]}}
              ]}
            ]}}
        """.trimIndent()
        val metadata = TrackMetadataParser.parseNeteaseWiki(body)
        assertEquals(listOf("流行-华语流行"), metadata?.genres)
        assertEquals(listOf("思念", "治愈"), metadata?.tags)
        assertEquals(69, metadata?.bpm)
        assertEquals("国语", metadata?.language)
    }

    @Test
    fun parsesQqDetailAndMissingFields() {
        val body = """
            MusicJsonCallback({"req":{"data":{
              "info":{"genre":{"content":[{"value":"Dance"}]},"lan":{"content":[{"value":"英语"}]}},
              "track_info":{"bpm":89}
            }}})
        """.trimIndent()
        val metadata = TrackMetadataParser.parseQqDetail(body)
        assertEquals(listOf("Dance"), metadata?.genres)
        assertEquals(89, metadata?.bpm)
        assertEquals("英语", metadata?.language)

        val missing = TrackMetadataParser.parseQqDetail(
            """{"req":{"data":{"info":{},"track_info":{"bpm":0}}}}""",
        )
        assertNull(missing)
        assertNull(TrackMetadataParser.parseNeteaseWiki("not json"))
    }
}
