package dev.follow.music.platform

/** 设备与系统构建信息，供调试面板和诊断文本使用。 */
data class DeviceDiagnostics(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val abis: String,
    /** 平台名称：Android 或 Windows，用于调试面板按平台拼接说明。 */
    val platformName: String = "Android",
)

/** 读取当前设备与系统版本；读取失败时返回安全的占位值。 */
expect fun deviceDiagnostics(): DeviceDiagnostics
