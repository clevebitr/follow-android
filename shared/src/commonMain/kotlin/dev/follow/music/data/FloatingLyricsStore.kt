package dev.follow.music.data

import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.FloatingLyricsStyleSpec
import dev.follow.music.net.FollowJson

/**
 * 悬浮歌词设置的持久化。
 *
 * 单独保存为一个文件：浮层服务与设置页都读取它，修改样式时不需要触发曲库保存。
 */
private const val FLOATING_LYRICS_FILE = "floating-lyrics.json"

object FloatingLyricsStore {

    fun load(): FloatingLyricsSettings {
        val text = LocalFiles.read(FLOATING_LYRICS_FILE) ?: return FloatingLyricsSettings()
        val settings = runCatching { FollowJson.decodeFromString<FloatingLyricsSettings>(text) }
            .getOrDefault(FloatingLyricsSettings())
        // 旧数据可能包含系统字体不支持的 600 等字重，读取时归到最近的可用档位。
        val weight = FloatingLyricsStyleSpec.normalizedWeight(settings.style.fontWeight)
        return if (weight == settings.style.fontWeight) {
            settings
        } else {
            settings.copy(style = settings.style.copy(fontWeight = weight))
        }
    }

    fun save(settings: FloatingLyricsSettings) {
        LocalFiles.writeAtomic(
            FLOATING_LYRICS_FILE,
            FollowJson.encodeToString(FloatingLyricsSettings.serializer(), settings),
        )
    }
}
