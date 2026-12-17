package dev.follow.music.platform

/**
 * 悬浮歌词的平台入口。
 *
 * 共享层只负责查询权限、开关浮层与刷新设置；窗口、服务与手势都在平台实现中，
 * 共享层不接触 WindowManager。
 */
expect object FloatingLyricsHost {

    /** 是否已授予「显示在其他应用上层」权限。 */
    fun overlayPermissionGranted(): Boolean

    /** 打开系统的悬浮窗授权页；用户返回后由调用方重新检查权限。 */
    fun openOverlayPermissionSettings()

    /** 启动浮层服务；返回 false 表示启动服务的调用失败。 */
    fun start(): Boolean

    /** 停止浮层服务并移除浮层窗口。 */
    fun stop()

    /** 样式或位置变化后让浮层重新读取设置，不重建窗口。 */
    fun refresh()

    /** 浮层服务当前是否正在运行。 */
    fun isRunning(): Boolean

    /** 最近一次启动失败的原因；成功后清空，没有失败时为 null。 */
    fun lastError(): String?
}
