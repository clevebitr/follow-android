package dev.follow.music.data

import kotlinx.serialization.Serializable

/** 电台负反馈：用户标记不想再听的曲目 id 集合。 */
@Serializable
data class RadioSettings(
    val dislikedTrackIds: Set<String> = emptySet(),
)

private const val RADIO_KEY = "settings.radio"

object RadioStore {

    fun load(): RadioSettings = readDbJson(
        RADIO_KEY,
        RadioSettings.serializer(),
        RadioSettings(),
    )

    fun save(settings: RadioSettings) {
        writeDbJson(RADIO_KEY, RadioSettings.serializer(), settings)
    }
}
