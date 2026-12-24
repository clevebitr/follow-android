package dev.follow.music.platform

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

/** Android 17（API 37）起本地网络访问受运行时权限保护。 */
private const val LOCAL_NETWORK_PERMISSION_SDK = 37

/**
 * 本地网络访问权限的请求启动器。
 *
 * Activity 进入 STARTED 前由 MainActivity 注册并绑定，业务层只通过共享层的
 * [requestLocalNetworkPermission] 发起请求，结果经 [deliver] 回传。
 */
object LocalNetworkPermissionLauncher {
    private var launcher: ActivityResultLauncher<String>? = null
    private var pending: ((Boolean) -> Unit)? = null

    fun attach(launcher: ActivityResultLauncher<String>) {
        this.launcher = launcher
    }

    fun request(onResult: (Boolean) -> Unit) {
        val target = launcher
        if (target == null) {
            onResult(localNetworkPermissionGranted())
            return
        }
        pending = onResult
        runCatching { target.launch(LOCAL_NETWORK_PERMISSION) }.onFailure {
            pending = null
            onResult(false)
        }
    }

    fun deliver(granted: Boolean) {
        val callback = pending
        pending = null
        callback?.invoke(granted)
    }
}

actual fun localNetworkPermissionRequired(): Boolean =
    Build.VERSION.SDK_INT >= LOCAL_NETWORK_PERMISSION_SDK

actual fun localNetworkPermissionGranted(): Boolean {
    if (!localNetworkPermissionRequired()) return true
    return ContextCompat.checkSelfPermission(
        AppContextHolder.context,
        LOCAL_NETWORK_PERMISSION,
    ) == PackageManager.PERMISSION_GRANTED
}

actual fun requestLocalNetworkPermission(onResult: (Boolean) -> Unit) {
    if (!localNetworkPermissionRequired()) {
        onResult(true)
        return
    }
    LocalNetworkPermissionLauncher.request(onResult)
}
