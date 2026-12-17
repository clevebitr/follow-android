package dev.follow.music.overlay

/**
 * 浮层运行期的诊断信息。
 *
 * 浮层运行在服务里，界面拿不到它内部的异常；把最近一次失败原因保存在这里，
 * 设置页就能直接显示「为什么没出来」，用户不必先去翻日志。
 */
object FloatingLyricsRuntime {

    /** 最近一次启动失败的解释；成功后清空。 */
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
