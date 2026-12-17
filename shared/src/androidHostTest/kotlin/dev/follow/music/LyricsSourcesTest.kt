package dev.follow.music

import dev.follow.music.lyrics.QqMusicProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * QQ 音乐搜索结果的字段解析。
 *
 * 搜索接口带 `new_json=1` 时字段名与老接口不同，
 * 这里锁住两套字段名都能读出来，避免候选条目带着空 id 进列表、获取歌词时全变成「没有歌词」。
 */
class LyricsSourcesTest {

    @Test
    fun new_json_字段能解析出曲目信息() {
        val body = """
            {"code":0,"data":{"song":{"list":[{
              "mid":"0039MnYb0qxYhV","name":"晴天","interval":269,
              "singer":[{"name":"周杰伦"}],
              "album":{"mid":"000MkMni19ClKG","name":"叶惠美"}
            }]}}}
        """.trimIndent()

        val candidates = QqMusicProvider.parseSearch(body)

        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        assertEquals("0039MnYb0qxYhV", candidate.id)
        assertEquals("晴天", candidate.title)
        assertEquals("周杰伦", candidate.artist)
        assertEquals("叶惠美", candidate.album)
        assertEquals(269_000L, candidate.durationMs)
        assertEquals("qq", candidate.provider)
        assertTrue(candidate.coverUrl.contains("000MkMni19ClKG"))
    }

    @Test
    fun 老字段仍然可读且空_id_的条目被丢掉() {
        val body = """
            {"data":{"song":{"list":[
              {"songmid":"003abc","songname":"老格式","interval":10,
               "singer":[{"name":"甲"}],"albumname":"老专辑","albummid":"000am"},
              {"songname":"没有 mid","interval":12}
            ]}}}
        """.trimIndent()

        val candidates = QqMusicProvider.parseSearch(body)

        assertEquals(1, candidates.size)
        assertEquals("003abc", candidates.single().id)
        assertEquals("老格式", candidates.single().title)
        assertEquals("老专辑", candidates.single().album)
        assertEquals("甲", candidates.single().artist)
    }

    @Test
    fun 非_json_与空列表都返回空结果() {
        assertTrue(QqMusicProvider.parseSearch("{\"code\":0}").isEmpty())
        assertTrue(QqMusicProvider.parseSearch("<html>busy</html>").isEmpty())
        assertTrue(QqMusicProvider.parseSearch("MusicJsonCallback({\"data\":{\"song\":{\"list\":[]}}})").isEmpty())
    }

    @Test
    fun jsonp_包裹也能解析() {
        val body = """
            MusicJsonCallback({"data":{"song":{"list":[
              {"mid":"003abc","name":"包了一层","interval":30,"singer":[{"name":"乙"}]}
            ]}}})
        """.trimIndent()

        val candidates = QqMusicProvider.parseSearch(body)

        assertEquals("003abc", candidates.single().id)
        assertEquals("包了一层", candidates.single().title)
    }
}
