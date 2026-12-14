package dev.follow.music.data

import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.net.FollowJson

/**
 * 悬浮歌词设置的持久化。
 *
 * 单独存一个文件：浮层服务与设置页都读它，换曲、改样式都不该惊动曲库落盘。
 */
private const val FLOATING_LYRICS_FILE = "floating-lyrics.json"

object FloatingLyricsStore {

    fun load(): FloatingLyricsSettings {
        val text = LocalFiles.read(FLOATING_LYRICS_FILE) ?: return FloatingLyricsSettings()
        return runCatching { FollowJson.decodeFromString<FloatingLyricsSettings>(text) }
            .getOrDefault(FloatingLyricsSettings())
    }

    fun save(settings: FloatingLyricsSettings) {
        LocalFiles.writeAtomic(
            FLOATING_LYRICS_FILE,
            FollowJson.encodeToString(FloatingLyricsSettings.serializer(), settings),
        )
    }
}
