package dev.follow.music.platform

actual fun deviceDiagnostics(): DeviceDiagnostics = runCatching {
    DeviceDiagnostics(
        manufacturer = "Microsoft",
        model = System.getProperty("os.name").orEmpty().ifBlank { "未知" },
        androidVersion = "${System.getProperty("os.version").orEmpty().ifBlank { "未知" }} · JVM ${
            System.getProperty("java.version").orEmpty().ifBlank { "未知" }
        }",
        sdkInt = 0,
        abis = System.getProperty("os.arch").orEmpty().ifBlank { "未知" },
        platformName = "Windows",
    )
}.getOrDefault(
    DeviceDiagnostics(
        manufacturer = "未知",
        model = "未知",
        androidVersion = "未知",
        sdkInt = 0,
        abis = "未知",
        platformName = "Windows",
    ),
)
