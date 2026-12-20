package dev.follow.music.platform

// 运行日志开启时同步镜像 logcat
// agents see: .agents/memories/codes/ui-DebugPanel.md#日志文件与-logcat-镜像
/**
 * 把运行日志镜像到平台日志系统。
 *
 * Android 侧写入 logcat 的固定标签 `Follow`，方便用 `adb logcat -s Follow` 实时查看；
 * 文件日志仍由 `AppLog` 负责，平台实现不读写文件。
 */
expect fun writePlatformLog(level: String, tag: String, message: String)
