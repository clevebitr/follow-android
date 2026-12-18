package dev.follow.music.platform

import androidx.activity.result.ActivityResultLauncher

/**
 * 系统文件选择器的启动与回调暂存。
 *
 * Activity 在进入 STARTED 前注册启动器，具体选择器只负责绑定启动器并发起一次选择；
 * 结果返回时由各选择器取出等待中的回调继续处理。
 */
internal class ActivityResultGate<Result> {
    private var launcher: ActivityResultLauncher<Array<String>>? = null
    private var pending: ((Result?) -> Unit)? = null

    fun attach(launcher: ActivityResultLauncher<Array<String>>) {
        this.launcher = launcher
    }

    fun launch(mimeTypes: Array<String>, onResult: (Result?) -> Unit) {
        val target = launcher
        if (target == null) {
            onResult(null)
            return
        }
        pending = onResult
        runCatching { target.launch(mimeTypes) }
            .onFailure {
                pending = null
                onResult(null)
            }
    }

    /** 取出并清空等待中的回调；没有等待中的选择时返回 null。 */
    fun takePending(): ((Result?) -> Unit)? {
        val callback = pending
        pending = null
        return callback
    }
}
