import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.android.application)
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

// 版本号：CI 标签构建用 -PfollowVersionName / -PfollowVersionCode 注入正式版本；
// 本地构建从最近的 git 标签取基础版本，无法取到时回退到固定版本。
val defaultVersionName = "1.2.1"
val ciVersionName = (project.findProperty("followVersionName") as String?)?.takeIf { it.isNotBlank() }
val ciVersionCode = (project.findProperty("followVersionCode") as String?)?.toIntOrNull()
val tagVersionName = gitOutput("git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*")
    ?.let { tag -> Regex("""^v(\d+\.\d+\.\d+)(?:-[rd])?$""").find(tag)?.groupValues?.get(1) }
val appVersionName = ciVersionName ?: tagVersionName ?: defaultVersionName
val versionCodePattern = Regex("""^(\d+)\.(\d+)\.(\d+)$""")
fun versionCodeOf(versionName: String): Int? = versionCodePattern.find(versionName)?.let { match ->
    val (major, minor, patch) = match.destructured
    major.toInt() * 10000 + minor.toInt() * 100 + patch.toInt()
}
val appVersionCode = ciVersionCode ?: versionCodeOf(appVersionName) ?: versionCodeOf(defaultVersionName) ?: 1

// 本地构建后缀沿用 CI 产物的「版本-短哈希-类型」顺序，并追加构建时间区分多次构建。
val commitShort = gitOutput("git", "rev-parse", "--short=7", "HEAD") ?: "local"
val buildTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmm"))
val localVersionSuffix: (String) -> String = { kind -> "-$commitShort-$kind.$buildTime" }

android {
    namespace = "dev.follow.music"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "dev.follow.music"
        minSdk = 28
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
        manifestPlaceholders["debugToolsEnabled"] = "false"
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
        debug {
            // 本地构建附加提交短哈希、构建类型与时间；CI 注入标签版本时不加后缀。
            if (ciVersionName == null) versionNameSuffix = localVersionSuffix("d")
            manifestPlaceholders["debugToolsEnabled"] = "true"
        }
        release {
            if (ciVersionName == null) versionNameSuffix = localVersionSuffix("r")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            val useDebugSigning = (project.findProperty("followDebugSigning") as String?)?.toBoolean() == true
            when {
                canSignRelease -> signingConfig = signingConfigs.getByName("release")
                // 本机装机验证性能时加 -PfollowDebugSigning=true 用调试签名出非调试包
                useDebugSigning -> signingConfig = signingConfigs.getByName("debug")
            }
        }
        // 性能测试构建：继承 release 的 R8/资源收缩，但开启调试面板与 profileable，
        // 便于在接近正式包的构建上使用叠加层、性能日志和 simpleperf。
        create("profile") {
            initWith(getByName("release"))
            if (ciVersionName == null) versionNameSuffix = localVersionSuffix("p")
            manifestPlaceholders["debugToolsEnabled"] = "true"
            signingConfig = when {
                canSignRelease -> signingConfigs.getByName("release")
                else -> signingConfigs.getByName("debug")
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
