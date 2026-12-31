package dev.follow.music

import dev.follow.music.metadata.TrackMetadataLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 音乐标签接口的响应解析。 */
class TrackMetadataParseTest {

    @Test
    fun 解析网易云音乐百科块的曲风标签语种与节拍() {
        val body = """
            {"code":200,"data":{"blocks":[
              {"code":"SONG_PLAY_ABOUT_MUSIC_MEMORY","creatives":[]},
              {"code":"SONG_PLAY_ABOUT_SONG_BASIC","creatives":[
                {"creativeType":"songTag","uiElement":{"mainTitle":{"title":"曲风"},"textLinks":null},
                 "resources":[{"uiElement":{"mainTitle":{"title":"流行-华语流行"}}}]},
                {"creativeType":"songBizTag","uiElement":{"mainTitle":{"title":"推荐标签"}},
                 "resources":[{"uiElement":{"mainTitle":{"title":"思念"}}},{"uiElement":{"mainTitle":{"title":"治愈"}}}]},
                {"creativeType":"language","uiElement":{"textLinks":[{"text":"国语"}]}},
                {"creativeType":"bpm","uiElement":{"textLinks":[{"text":"69"}]}},
                {"creativeType":"sheet","uiElement":{"mainTitle":{"title":"乐谱"}}}
              ]}
            ]}}
        """.trimIndent()
        val metadata = TrackMetadataLoader.parseNeteaseWiki(body)
        assertEquals(listOf("流行-华语流行"), metadata?.genres)
        assertEquals(listOf("思念", "治愈"), metadata?.tags)
        assertEquals(69, metadata?.bpm)
        assertEquals("国语", metadata?.language)
    }

    @Test
    fun 没有百科块时返回空() {
        assertEquals(null, TrackMetadataLoader.parseNeteaseWiki("""{"code":404,"message":"接口未找到！"}"""))
    }

    @Test
    fun 解析QQ详情的曲风语种与节拍() {
        val body = """
            {"code":0,"req":{"code":0,"data":{
              "info":{"genre":{"content":[{"id":20,"value":"Dance"}]},"lan":{"content":[{"id":5,"value":"英语"}]}},
              "track_info":{"name":"Faded","bpm":89,"genre":20,"language":5}
            }}}
        """.trimIndent()
        val metadata = TrackMetadataLoader.parseQqDetail(body)
        assertEquals(listOf("Dance"), metadata?.genres)
        assertEquals(89, metadata?.bpm)
        assertEquals("英语", metadata?.language)
    }

    @Test
    fun 解析QQ歌曲详情的简介唱片公司与发行时间() {
        val body = """
            {"code":0,"req":{"code":0,"data":{
              "info":{
                "company":{"content":[{"value":"杰威尔音乐有限公司"}]},
                "intro":{"content":[{"value":"《晴天》是一首偏校园怀旧风的歌曲。"}]},
                "pub_time":{"content":[{"value":"2003-07-31"}]}
              },
              "track_info":{"name":"晴天","bpm":0,"time_public":"2003-07-31","album":{"name":"叶惠美"}}
            }}}
        """.trimIndent()
        val background = TrackMetadataLoader.parseQqBackground(body)
        assertEquals("《晴天》是一首偏校园怀旧风的歌曲。", background?.intro)
        assertEquals("杰威尔音乐有限公司", background?.company)
        assertEquals("叶惠美", background?.albumName)
        assertTrue((background?.publishedAtMs ?: 0L) > 0L)
    }

    @Test
    fun QQ节拍为零按未知处理() {
        val body = """
            {"code":0,"req":{"code":0,"data":{
              "info":{"genre":{"content":[{"value":"Pop"}]},"lan":{"content":[]}},
              "track_info":{"name":"晴天","bpm":0}
            }}}
        """.trimIndent()
        val metadata = TrackMetadataLoader.parseQqDetail(body)
        assertEquals(listOf("Pop"), metadata?.genres)
        assertEquals(0, metadata?.bpm)
        assertEquals("", metadata?.language)
    }
}
