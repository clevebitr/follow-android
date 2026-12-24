package dev.follow.music.data

import kotlinx.serialization.Serializable

@Serializable
private data class DesktopPanelState(val widthDp: Float = 0f)

actual object DesktopPanelStore {

    private const val KEY = "desktop_player_panel"

    actual fun loadWidthDp(): Float =
        readDbJson(KEY, DesktopPanelState.serializer(), DesktopPanelState()).widthDp

    actual fun saveWidthDp(widthDp: Float) {
        writeDbJson(KEY, DesktopPanelState.serializer(), DesktopPanelState(widthDp))
    }
}
