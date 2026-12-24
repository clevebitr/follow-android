plugins {
    alias(libs.plugins.android.application)
}

/** 读取 CI 注入的版本号；本地构建使用与安卓端一致的默认版本。 */
val ciVersionName = (project.findProperty("followVersionName") as String?)?.takeIf { it.isNotBlank() }
val ciVersionCode = (project.findProperty("followVersionCode") as String?)?.toIntOrNull()
val defaultVersionName = "1.3.1"
val versionPattern = Regex("""^(\d+)\.(\d+)\.(\d+)$""")
fun versionCodeOf(name: String): Int? = versionPattern.find(name)?.let { match ->
    val (major, minor, patch) = match.destructured
    major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt()
}
val tvVersionName = ciVersionName ?: defaultVersionName
val tvVersionCode = ciVersionCode ?: versionCodeOf(tvVersionName) ?: 1

// 发布签名与手机端共用同一套 Secrets 与 keystore 路径；本地无密钥时使用调试签名或产出未签名包。
val releaseKeystore = rootProject.file("androidApp/keystore/follow-release.jks")
val releaseStorePassword = System.getenv("FOLLOW_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("FOLLOW_KEY_ALIAS") ?: "follow"
val releaseKeyPassword = System.getenv("FOLLOW_KEY_PASSWORD") ?: releaseStorePassword
val canSignRelease = releaseKeystore.exists() && !releaseStorePassword.isNullOrBlank()
val useDebugSigning = (project.findProperty("followDebugSigning") as String?)?.toBoolean() == true

android {
    namespace = "dev.follow.tv"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.follow.tv"
        minSdk = 14
        // 目标版本取 35：满足商店最低目标要求，同时避开 API 36+ 的预测返回手势检查。
        targetSdk = 35
        versionCode = tvVersionCode
        versionName = tvVersionName

    }

    // TV 版按 32 位 ARMv7 与 64 位 ARMv8 拆分产物；后续加入原生库时也只会打进对应 ABI 的 so。
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        }
    }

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
        debug {
            if (ciVersionName == null) versionNameSuffix = "-tv-d"
        }
        release {
            if (ciVersionName == null) versionNameSuffix = "-tv-r"
            isMinifyEnabled = false
            signingConfig = when {
                canSignRelease -> signingConfigs.getByName("release")
                useDebugSigning -> signingConfigs.getByName("debug")
                else -> null
            }
        }
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}")
    }
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.4.21")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
