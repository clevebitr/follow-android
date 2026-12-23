package dev.follow.music.data

/** 桌面端播放面板宽度的本地存储；0 表示尚未手动调整，使用默认宽度。 */
expect object DesktopPanelStore {
    fun loadWidthDp(): Float

    fun saveWidthDp(widthDp: Float)
}
