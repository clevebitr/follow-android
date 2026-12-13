package dev.follow.music

import dev.follow.music.core.BilibiliLinks
import dev.follow.music.lyrics.LyricQueryBuilder
import dev.follow.music.core.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BilibiliLinksTest {

    @Test
    fun reads_bvid_from_share_text() {
        val text = "【「ぴ」-哔哩哔哩】 https://www.bilibili.com/video/BV1VHnt6sE4C?share_source=copy_web"

        val id = BilibiliLinks.parseVideoId(text)

        assertEquals(BilibiliLinks.VideoId.ByBvid("BV1VHnt6sE4C"), id)
    }

    @Test
    fun reads_bare_bvid_and_aid() {
        assertEquals(BilibiliLinks.VideoId.ByBvid("BV1VHnt6sE4C"), BilibiliLinks.parseVideoId("BV1VHnt6sE4C"))
        assertEquals(BilibiliLinks.VideoId.ByAid(170001), BilibiliLinks.parseVideoId("av170001"))
    }

    @Test
    fun detects_short_link_without_video_id() {
        val text = "【标题】 https://b23.tv/abcd123"

        assertNull(BilibiliLinks.parseVideoId(text))
        assertTrue(BilibiliLinks.looksPlayable(text))
        assertTrue(BilibiliLinks.isShortLink(BilibiliLinks.findUrl(text)!!))
    }

    @Test
    fun recognizes_b23_variants() {
        assertEquals(
            BilibiliLinks.VideoId.ByBvid("BV1GJ411x7h7"),
            BilibiliLinks.parseVideoId("https://b23.tv/BV1GJ411x7h7"),
        )
        assertEquals(
            BilibiliLinks.VideoId.ByAid(80433022),
            BilibiliLinks.parseVideoId("https://b23.tv/av80433022"),
        )
    }

    @Test
    fun normalizes_lowercase_bvid_prefix() {
        assertEquals(
            BilibiliLinks.VideoId.ByBvid("BV1gj411x7h7"),
            BilibiliLinks.parseVideoId("bv1gj411x7h7"),
        )
    }

    @Test
    fun reads_bvid_from_mobile_share_link() {
        val text = "https://m.bilibili.com/video/BV1tV411H7fA?mid=21766632&p=1&share_from=ugc"

        assertEquals(BilibiliLinks.VideoId.ByBvid("BV1tV411H7fA"), BilibiliLinks.parseVideoId(text))
    }

    @Test
    fun rejects_unrelated_text() {
        assertNull(BilibiliLinks.parseVideoId("今天天气不错"))
        assertTrue(!BilibiliLinks.looksPlayable("今天天气不错"))
    }

    @Test
    fun derives_search_terms_from_noisy_title() {
        val track = Track(
            id = "BV1VHnt6sE4C",
            bvid = "BV1VHnt6sE4C",
            pageUrl = "https://www.bilibili.com/video/BV1VHnt6sE4C",
            title = "「ぴ」 / 七音阿卡莉-TV动画「脑洞学生会！」ED【中日双语】",
            artist = "ナナヲアカリ",
        )

        val terms = LyricQueryBuilder.terms(track)

        assertTrue(terms.isNotEmpty())
        assertTrue(terms.any { it.contains("ぴ") })
        assertTrue(terms.none { it.contains("中日双语") })
    }
}
