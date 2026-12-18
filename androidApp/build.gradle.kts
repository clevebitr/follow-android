import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

android {
    namespace = "dev.follow.music"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "dev.follow.music"
        minSdk = 26
        targetSdk = 37
        // 版本号默认值可在构建时用 -PfollowVersionName / -PfollowVersionCode 覆盖，
        // CI 按推送的标签（v1.2.3）注入对应版本。
        versionCode = (project.findProperty("followVersionCode") as String?)?.toIntOrNull() ?: 10201
        versionName = (project.findProperty("followVersionName") as String?)?.takeIf { it.isNotBlank() } ?: "1.2.1"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // 发布签名：keystore 与口令都不入库，本机放在 androidApp/keystore/，CI 从 Secrets 还原。
    // 两者缺一时显式跳过签名，让 assembleRelease 仍然可用（产物为未签名 APK）。
    val releaseKeystore = rootProject.file("androidApp/keystore/follow-release.jks")
    val releaseStorePassword = System.getenv("FOLLOW_KEYSTORE_PASSWORD")
    val releaseKeyAlias = System.getenv("FOLLOW_KEY_ALIAS") ?: "follow"
    val releaseKeyPassword = System.getenv("FOLLOW_KEY_PASSWORD") ?: releaseStorePassword
    val canSignRelease = releaseKeystore.exists() && !releaseStorePassword.isNullOrBlank()

    signingConfigs {
        if (canSignRelease) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val useDebugSigning = (project.findProperty("followDebugSigning") as String?)?.toBoolean() == true
            when {
                canSignRelease -> signingConfig = signingConfigs.getByName("release")
                // 本机装机验证性能时加 -PfollowDebugSigning=true 用调试签名出非调试包
                useDebugSigning -> signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/versions/9/previous-compilation-data.bin",
        )
    }
}

dependencies {
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.media3.session)
    implementation(libs.kotlinx.coroutines.android)

    implementation(compose.runtime)
    implementation(compose.ui)

    // 预览代码放在 src/debug，渲染器必须与它同一个模块的类路径
    // agents see: .agents/memories/architecture/预览-渲染器须在渲染模块类路径.md
    debugImplementation(compose.uiTooling)
    debugImplementation(compose.foundation)
    debugImplementation(compose.material3)
    debugImplementation(compose.materialIconsExtended)
}
