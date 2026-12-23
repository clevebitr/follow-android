package dev.follow.music.data

/** Android 端没有桌面播放面板，宽度读写为空实现。 */
actual object DesktopPanelStore {
    actual fun loadWidthDp(): Float = 0f

    actual fun saveWidthDp(widthDp: Float) = Unit
}
