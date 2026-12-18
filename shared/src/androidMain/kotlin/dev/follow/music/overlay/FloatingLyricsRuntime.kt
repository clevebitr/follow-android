package dev.follow.music.overlay

/**
 * 悬浮歌词浮层的运行期诊断信息。
 *
 * 浮层运行在服务中，界面无法直接读取其内部异常；这里保存最近一次失败原因，
 * 设置页可直接显示启动失败原因，用户无需先查看日志。
 */
object FloatingLyricsRuntime {

    /** 最近一次启动失败的原因；启动成功后清空。 */
    @Volatile
    var lastError: String? = null
        private set

    fun reportError(message: String) {
        lastError = message
    }

    fun clearError() {
        lastError = null
    }
}
