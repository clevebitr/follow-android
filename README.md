<p align="center">
  <img src="docs/assets/banner.png" alt="Follow for Android" width="100%" />
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-3DA639?style=flat-square" alt="License: MIT" /></a>
  <img src="https://img.shields.io/badge/platform-Android%209.0%2B-3DDC84?style=flat-square" alt="Platform: Android 9.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" />
  <img src="https://img.shields.io/badge/Compose%20Multiplatform-1.13.0-4285F4?style=flat-square" alt="Compose Multiplatform 1.13.0" />
</p>

## 概述

Follow 是一款本地音乐播放器，基于 Kotlin Multiplatform 与 Compose Multiplatform 构建，同时提供 Android 与 Windows 桌面端。  
界面采用 Material 3 Expressive 设计。

应用不提供或分发任何音视频内容，音频源由使用者自行准备。

## 技术栈

- Kotlin Multiplatform + Compose Multiplatform
- Gradle 9.9.4 / AGP 9.4.0 / Kotlin 2.4.21 / Compose Multiplatform 1.13.0
- compileSdk 37.2 / minSdk 28 / targetSdk 37 / JDK 17+

## 构建

```sh
./gradlew :androidApp:assembleDebug      # 产物： androidApp/build/outputs/apk/debug/
./gradlew :desktopApp:run                # 运行 Windows 桌面端
./gradlew :shared:testAndroidHostTest    # 单元测试
```

需配置 JDK 与 Android SDK，`local.properties` 中的 `sdk.dir` 指向本机 SDK。  
联网冒烟测试默认跳过，使用环境变量启用。
```sh
FOLLOW_NET_TESTS=1 ./gradlew :shared:testAndroidHostTest --tests "dev.follow.music.NetworkSmokeTest"
```

## 许可证

本项目基于 [MIT License](LICENSE) 开源。

## 免责声明

本项目仅供学习与技术研究使用，**不是任何第三方平台的官方客户端或替代品**。

- 作者不提供、不托管、不分发任何音视频内容；曲目、音源与链接均由使用者自行准备与指定，
  版权归各自权利人所有。
- 应用不代替任何人访问或下载付费内容，不绕过任何平台的权限与区域限制；
  使用者须自行确认对所访问内容的权利，并遵守所在地法律与平台服务条款。
- 涉及的第三方接口均为其网页端实现，稳定性与可用性不在本项目承诺范围内；
  如相关平台提出异议，本项目会停止对应入口。
- 榜单等展示内容仅作浏览，应用内不提供来源不明的音源；
  第三方平台的使用方式与结果与作者无关。
