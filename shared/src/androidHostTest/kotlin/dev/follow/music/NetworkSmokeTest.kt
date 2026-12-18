package dev.follow.music

import dev.follow.music.net.BilibiliApi
import dev.follow.music.lyrics.NeteaseProvider
import dev.follow.music.lyrics.QqMusicProvider
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 联网冒烟测试：仅当环境变量 `FOLLOW_NET_TESTS=1` 时执行，避免离线构建失败。
 * 覆盖短链跳转、QQ 音乐搜索与歌词、哔哩哔哩音轨解析及网易云歌词获取等真实请求。
 */
class NetworkSmokeTest {

    private val enabled = System.getenv("FOLLOW_NET_TESTS") == "1"

    @Test
    fun follows_b23_short_link_redirect() = runBlocking {
        if (!enabled) return@runBlocking

        val finalUrl = dev.follow.music.net.resolveHttpRedirect("https://b23.tv/BV1GJ411x7h7")
        println("redirect: " + finalUrl)

        assertTrue(finalUrl.contains("/video/BV1GJ411x7h7"), "短链未还原到视频页：$finalUrl")
    }

    @Test
    fun reports_clear_error_for_non_video_short_link() = runBlocking {
        if (!enabled) return@runBlocking

        val result = runCatching { BilibiliApi.resolve("【动态】https://b23.tv/T584FUU") }
        val message = result.exceptionOrNull()?.message
        println("non-video message: " + message)

        assertTrue(message != null && message.contains("动态"))
    }

    @Test
    fun qq_search_and_lyric_work() = runBlocking {
        if (!enabled) return@runBlocking

        val candidates = QqMusicProvider.search("晴天 周杰伦")
        println("qq candidates: " + candidates.take(3))
        assertTrue(candidates.isNotEmpty(), "QQ 搜索没有结果")
        assertTrue(candidates.all { it.id.isNotBlank() }, "QQ 候选出现空 id")
        assertTrue(candidates.first().title.isNotBlank(), "QQ 候选标题为空")

        val document = QqMusicProvider.fetch(candidates.first())
        println("qq lyric lines=" + document?.lines?.size)
        println("qq first lines=" + document?.lines?.take(3)?.map { it.text })

        assertTrue(document != null && document.lines.size > 4, "QQ 歌词没有取到")
    }

    @Test
    fun resolves_bilibili_audio_and_lyrics() = runBlocking {
        if (!enabled) return@runBlocking

        val resolved = BilibiliApi.resolve("https://www.bilibili.com/video/BV1VHnt6sE4C")
        println("track: " + resolved.playable.track)
        println("audio: " + resolved.playable.audioUrl.take(96))
        println("subtitle: " + resolved.subtitleUrl)

        assertTrue(resolved.playable.audioUrl.startsWith("http"))
        assertTrue(resolved.playable.track.title.isNotBlank())

        val candidates = NeteaseProvider.search("ナナヲアカリ ぴ")
        println("candidates: " + candidates.take(3))
        assertTrue(candidates.isNotEmpty())

        val best = candidates.firstOrNull { it.title.contains("ぴ") } ?: candidates.first()
        val document = NeteaseProvider.fetch(best)
        println("lyric source=" + document?.sourceLabel + " lines=" + document?.lines?.size)
        println("first words=" + document?.lines?.take(4)?.map { it.text })

        assertTrue(document != null && document.lines.size > 4)
    }
}
