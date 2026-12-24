import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

/** 执行 git 命令并返回标准输出；命令失败或输出为空时返回 null。 */
fun gitOutput(vararg command: String): String? = runCatching {
    val process = ProcessBuilder(*command)
        .directory(rootProject.projectDir)
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
    if (process.waitFor() == 0) output.takeIf { it.isNotBlank() } else null
}.getOrNull()

// 版本号与 Android 入口同一套规则：CI 标签构建用 -PfollowVersionName / -PfollowVersionCode 注入；
// 本地构建从最近标签取基础版本，并在显示版本后追加提交短哈希与构建时间。
val defaultVersionName = "1.2.1"
val ciVersionName = (project.findProperty("followVersionName") as String?)?.takeIf { it.isNotBlank() }
val ciVersionCode = (project.findProperty("followVersionCode") as String?)?.toIntOrNull()
val tagVersionName = gitOutput("git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*")
    ?.let { tag -> Regex("""^v(\d+\.\d+\.\d+)(?:-[rd])?$""").find(tag)?.groupValues?.get(1) }
val baseVersionName = ciVersionName ?: tagVersionName ?: defaultVersionName
val versionCodePattern = Regex("""^(\d+)\.(\d+)\.(\d+)$""")
fun versionCodeOf(versionName: String): Int? = versionCodePattern.find(versionName)?.let { match ->
    val (major, minor, patch) = match.destructured
    major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt()
}
val appVersionCode = ciVersionCode ?: versionCodeOf(baseVersionName) ?: 1
val commitShort = gitOutput("git", "rev-parse", "--short=7", "HEAD") ?: "local"
val buildTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"))
val displayVersionName = if (ciVersionName != null) {
    baseVersionName
} else {
    "$baseVersionName-$commitShort-d.$buildTime"
}
// 正式发布包传 -PfollowRelease=true，关闭调试标记；本地运行默认开启调试面板与日志。
val releaseBuild = (project.findProperty("followRelease") as String?)?.toBoolean() == true
val debugToolsEnabled = (project.findProperty("followDebugTools") as String?)?.toBoolean() ?: !releaseBuild

/** 生成桌面端版本与构建类型常量，入口启动时写入共享层的构建信息。 */
val generateDesktopBuildInfo by tasks.registering {
    val outputDir = layout.buildDirectory.dir("generated/desktopBuildInfo/kotlin")
    inputs.property("versionName", displayVersionName)
    inputs.property("versionCode", appVersionCode)
    inputs.property("isDebug", !releaseBuild)
    inputs.property("debugToolsEnabled", debugToolsEnabled)
    outputs.dir(outputDir)
    doLast {
        val dir = outputDir.get().asFile.resolve("dev/follow/music/desktop")
        dir.mkdirs()
        dir.resolve("DesktopBuildInfo.kt").writeText(
            """
            package dev.follow.music.desktop

            /** 由 Gradle 在构建时写入的桌面端版本与构建类型信息。 */
            object DesktopBuildInfo {
                const val VERSION_NAME = "$displayVersionName"
                const val VERSION_CODE = ${appVersionCode}L
                const val IS_DEBUG = ${!releaseBuild}
                const val DEBUG_TOOLS_ENABLED = $debugToolsEnabled
            }
            """.trimIndent() + "\n",
        )
    }
}

kotlin {
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val desktopMain by getting {
            kotlin.srcDir(generateDesktopBuildInfo)
            dependencies {
                implementation(project(":shared"))
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "dev.follow.music.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Deb)
            // sqlite-jdbc 通过 JDBC 访问数据库，jlink 默认模块不含 java.sql
            // agents see: .agents/memories/architecture/构建-桌面目标与依赖替换.md#jlink-运行时缺少-java-sql
            modules("java.sql")
            packageName = "Follow"
            // 安装包版本必须是纯数字版本号；本地构建的显示版本后缀不进入包版本。
            packageVersion = baseVersionName
            description = "Follow local music player"
            vendor = "Follow"
            windows {
                iconFile.set(rootProject.file("shared/src/desktopMain/resources/windows/follow_logo.ico"))
                upgradeUuid = "b7a0e5c2-1f0e-4a51-9f2e-6c3d8a1e7f40"
                menuGroup = "Follow"
                shortcut = true
            }
            linux {
                iconFile.set(rootProject.file("shared/src/desktopMain/resources/follow_logo.png"))
                packageName = "follow"
                menuGroup = "Audio"
                shortcut = true
            }
        }
    }
}
