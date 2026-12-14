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
        versionCode = 2
        versionName = "0.2.0"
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

    buildTypes {
        release {
            isMinifyEnabled = false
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

    implementation(compose.runtime)
    implementation(compose.ui)

    // 预览代码放在 src/debug，渲染器必须与它同一个模块的类路径
    // agents see: .agents/memories/architecture/预览-渲染器须在渲染模块类路径.md
    debugImplementation(compose.uiTooling)
    debugImplementation(compose.foundation)
    debugImplementation(compose.material3)
    debugImplementation(compose.materialIconsExtended)
}
