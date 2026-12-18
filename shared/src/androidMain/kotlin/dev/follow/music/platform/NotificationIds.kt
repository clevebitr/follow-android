package dev.follow.music.platform

/** 应用内通知与待定意图的编号，按用途分段避免互相覆盖。 */
internal object NotificationIds {
    const val Playback = 0x0F0100
    const val LiveUpdate = 0x0F0110
    const val FloatingLyrics = 0x0F0200
    const val OpenAppRequest = 11
    const val ToggleFloatingRequest = 12
    const val StopFloatingRequest = 13
    const val UnlockFloatingRequest = 14
}
