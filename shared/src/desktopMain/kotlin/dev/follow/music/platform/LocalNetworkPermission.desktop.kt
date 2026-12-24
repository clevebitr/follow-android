package dev.follow.music.platform

actual fun localNetworkPermissionRequired(): Boolean = false

actual fun localNetworkPermissionGranted(): Boolean = true

actual fun requestLocalNetworkPermission(onResult: (Boolean) -> Unit) {
    onResult(true)
}
