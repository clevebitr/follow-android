package dev.follow.music.platform

import android.os.Build

actual fun deviceDiagnostics(): DeviceDiagnostics = runCatching {
    DeviceDiagnostics(
        manufacturer = Build.MANUFACTURER.orEmpty().ifBlank { "未知" },
        model = Build.MODEL.orEmpty().ifBlank { "未知" },
        androidVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { "未知" },
        sdkInt = Build.VERSION.SDK_INT,
        abis = Build.SUPPORTED_ABIS.orEmpty().joinToString("/").ifBlank { "未知" },
    )
}.getOrDefault(
    DeviceDiagnostics(
        manufacturer = "未知",
        model = "未知",
        androidVersion = "未知",
        sdkInt = 0,
        abis = "未知",
    ),
)
