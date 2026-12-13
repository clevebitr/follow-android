package dev.follow.music

import dev.follow.music.net.BilibiliApi
import dev.follow.music.lyrics.NeteaseProvider
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * 联网冒烟测试：只有设置 FOLLOW_NET_TESTS=1 时才执行，避免离线构建失败。
 * 覆盖两条真实链路：哔哩哔哩音轨解析、网易云逐字歌词取回。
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
