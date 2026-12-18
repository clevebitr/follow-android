package dev.follow.music.lyrics

import dev.follow.music.core.LyricDocument
import dev.follow.music.core.LyricLine
import dev.follow.music.net.BILIBILI_REFERER
import dev.follow.music.net.FollowHttp
import dev.follow.music.net.FollowJson
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 哔哩哔哩站内字幕：形如 `{"body":[{"from":0.5,"to":2.1,"content":"…"}]}`。 */
object BilibiliSubtitleParser {
    @Serializable
    private data class Root(val body: List<Item> = emptyList())

    @Serializable
    private data class Item(
        @SerialName("from") val fromSeconds: Double = 0.0,
        @SerialName("to") val toSeconds: Double = 0.0,
        val content: String = "",
    )

    suspend fun fetch(url: String): LyricDocument? {
        if (url.isBlank()) return null

        val absolute = if (url.startsWith("//")) "https:$url" else url
        val body = runCatching {
            FollowHttp.get(absolute) { header("Referer", BILIBILI_REFERER) }.bodyAsText()
        }.getOrNull() ?: return null

        val root = runCatching { FollowJson.decodeFromString<Root>(body) }.getOrNull() ?: return null
        val lines = root.body
            .filter { it.content.isNotBlank() }
            .map { item ->
                LyricLine(
                    startMs = (item.fromSeconds * 1000).toLong(),
                    endMs = (item.toSeconds * 1000).toLong(),
                    text = item.content.trim(),
                )
            }

        if (lines.isEmpty()) return null
        return LyricDocument(lines = lines, sourceLabel = "哔哩哔哩字幕")
    }
}
