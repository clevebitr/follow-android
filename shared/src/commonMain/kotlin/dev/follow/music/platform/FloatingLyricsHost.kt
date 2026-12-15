package dev.follow.music.platform

/**
 * 悬浮歌词的平台入口。
 *
 * 共享层只知道「有没有权限、开关、刷新」这几件事；
 * 窗口、服务与手势全部落在平台实现里，共享层不接触 WindowManager。
 */
expect object FloatingLyricsHost {

    /** 是否已授予「显示在其他应用上层」。 */
    fun overlayPermissionGranted(): Boolean

    /** 打开系统的悬浮窗授权页；用户返回后由调用方重新检查权限。 */
    fun openOverlayPermissionSettings()

    /** 启动浮层服务；未授权时返回 false，调用方应先去要权限。 */
    fun start(): Boolean

    /** 停止浮层服务并移除窗口。 */
    fun stop()

    /** 样式或位置变化后让浮层重读设置，不重建窗口。 */
    fun refresh()

    /** 浮层此刻是否在运行（服务存活且窗口已添加）。 */
    fun isRunning(): Boolean

    /** 最近一次启动失败的原因；没有失败时为 null。 */
    fun lastError(): String?
}
