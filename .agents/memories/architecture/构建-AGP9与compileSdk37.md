# 构建 - AGP 9 与 compileSdk 37 的门槛

- 2026 年的 androidx 依赖（Compose 1.13、material3 1.5、media3 1.11、material-kolor 5.0.1）
  要求 compileSdk 达 37.1 以上；AGP 8.13 最高只认 36，因此必须升到 AGP 9。
- AGP 9 不再允许 KMP 模块同时应用 `com.android.application`：
  工程拆成 `shared`（`com.android.kotlin.multiplatform.library`）与 `androidApp`（`com.android.application`）。
- KMP 库模块的 compileSdk 写法是
  `compileSdk { version = release(37) { minorApiLevel = 2 } }`；
  应用模块可以直接 `compileSdk = 37` 加 `compileSdkMinor = 2`。
- `androidApp` 应用 AGP 9 后自带 Kotlin 编译，不能再套 `org.jetbrains.kotlin.android`；
  但 Compose 需要显式应用 `org.jetbrains.kotlin.plugin.compose` 与 `org.jetbrains.compose`。
- Compose Multiplatform 1.13 未在 commonMain 暴露 `MotionScheme`，
  `MaterialTheme(motionScheme = ...)` 不可用，弹簧令牌只能自行持有。
- 本机原本没有 JDK 与 Android SDK，且 github.com 直连不通：
  JDK 取自 tuna 的 Adoptium 镜像，Gradle 取自腾讯镜像，Android SDK 与 platform 37.2 走 dl.google.com。
- 版本矩阵：Gradle 9.9.4 / AGP 9.4.0 / Kotlin 2.4.21 / CMP 1.13.0 / compileSdk 37.2 / minSdk 26。
- AGP 版本的上限由 Android Studio 决定：Studio 最高只接受 9.4.0，升到 9.5.3 时同步直接报错。
  实测 9.4.0 能正常编译 compileSdk 37.2 的工程，升级前先确认 Studio 支持。
