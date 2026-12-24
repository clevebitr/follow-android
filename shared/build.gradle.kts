import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    androidLibrary {
        namespace = "dev.follow.music.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 28
        // KMP 库须开启资源处理才打包字体
        // agents see: .agents/memories/codes/ui-AppleMusicLyrics.md#内置可变字体与字重
        androidResources.enable = true

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {}
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)

            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.androidx.lifecycle.viewmodel.compose)

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)

            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.json)
            implementation(libs.ktor.server.core)
            implementation(libs.ktor.server.cio)

            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor3)

            implementation(libs.materialkolor)
            implementation(libs.reorderable)
        }

        // 发现、HTTP 服务与 DLNA 代理共用 JVM 侧实现，Android 与桌面端各自引用。
        // Android 与桌面端共用 JmDNS 与发现实现，放在自定义 JVM 共享源集
        // agents see: .agents/memories/architecture/构建-jvmCommon共享源集.md#自定义共享源集
        val jvmCommonMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.jmdns)
            }
        }
        getByName("androidMain").dependsOn(jvmCommonMain)
        getByName("desktopMain").dependsOn(jvmCommonMain)

        getByName("androidHostTest").dependencies {
            implementation(kotlin("test"))
        }

        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.sqlite.jdbc)
                implementation(libs.jaudiotagger)
                implementation(libs.jna)
                implementation(libs.zxing.core)
                // JavaFX 原生库按构建机器所在平台选择分类器，Windows 打包 MSI、Linux 打包 DEB 各自使用对应产物。
                val javafxPlatform = run {
                    val os = System.getProperty("os.name").lowercase()
                    val arch = System.getProperty("os.arch").lowercase()
                    when {
                        os.contains("win") -> "win"
                        os.contains("mac") -> if (arch.contains("aarch64")) "mac-aarch64" else "mac"
                        else -> if (arch.contains("aarch64")) "linux-aarch64" else "linux"
                    }
                }
                implementation("org.openjfx:javafx-base:${libs.versions.javafx.get()}:$javafxPlatform")
                implementation("org.openjfx:javafx-graphics:${libs.versions.javafx.get()}:$javafxPlatform")
                implementation("org.openjfx:javafx-media:${libs.versions.javafx.get()}:$javafxPlatform")
            }
        }

        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.kotlinx.coroutines.android)
            implementation(libs.ktor.client.okhttp)

            implementation(libs.media3.exoplayer)
            implementation(libs.media3.session)
            implementation(libs.media3.datasource.okhttp)

            implementation(libs.androidx.palette)
            implementation(libs.zxing.core)
        }
    }
}
