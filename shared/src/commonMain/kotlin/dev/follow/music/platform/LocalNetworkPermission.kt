package dev.follow.music.platform

/** 当前系统是否对本地网络访问有运行时权限要求（Android 17 起生效）。 */
expect fun localNetworkPermissionRequired(): Boolean

/** 本地网络访问权限是否已授予；其他平台始终为 true。 */
expect fun localNetworkPermissionGranted(): Boolean

/** 请求本地网络访问权限；其他平台直接回调 true。 */
expect fun requestLocalNetworkPermission(onResult: (Boolean) -> Unit)
