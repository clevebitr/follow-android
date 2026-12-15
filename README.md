<p align="center">
  <img src="docs/assets/banner.png" alt="Follow for Android" width="100%" />
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-3DA639?style=flat-square" alt="License: MIT" /></a>
  <img src="https://img.shields.io/badge/platform-Android%208.0%2B-3DDC84?style=flat-square" alt="Platform: Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.4.21" />
  <img src="https://img.shields.io/badge/Compose%20Multiplatform-1.13.0-4285F4?style=flat-square" alt="Compose Multiplatform 1.13.0" />
</p>

## 概述

Follow 是一款本地优先的 Android 音乐播放器，基于 Kotlin Multiplatform 与 Compose Multiplatform 构建。
曲库、歌词、封面与收听统计保存在设备本地，界面采用 Material 3 Expressive 设计。

应用不提供或分发任何音视频内容，音频源由使用者自行准备。

## 功能

- **曲库与导入**：支持批量导入本地音频、粘贴链接导入；解析曲目元数据与内嵌封面，提供列表/网格视图与歌单 JSON 分享。
- **播放与队列**：基于 Media3 的媒体会话，通知栏、锁屏与耳机按键统一控制；队列支持拖动排序、随机播放与 Android 16 状态栏实时活动。
- **歌词**：自动匹配网易云 / QQ 音乐逐字歌词（yrc / QRC），回退整行 LRC；支持逐字擦色、翻译、手动滚动与按曲目保存偏移。
- **悬浮歌词**：桌面歌词浮层，单行焦点样式，可调字号、字重、颜色、底板与对齐，支持位置锁定与触摸穿透。
- **趋势榜单**：内置网易云中国大陆只读榜单，可跳转到哔哩哔哩搜索对应视频。
- **统计与同步**：记录播放次数、累计时长与艺人统计；配置 WebDAV 后可分别上传与恢复歌单及统计。
- **外观与音频**：支持封面取色、系统取色与动态流体背景；内置音量均衡与歌曲交叉淡化。

## 技术栈

- Kotlin Multiplatform + Compose Multiplatform
- 当前启用 Android 目标：`commonMain` 承载业务与界面，`androidMain` 实现 Media3 播放、文件、取色与 HTTP 能力
- Gradle 9.9.4 / AGP 9.4.0 / Kotlin 2.4.21 / Compose Multiplatform 1.13.0
- compileSdk 37.2 / minSdk 26 / targetSdk 37 / JDK 17+

## 构建

```sh
./gradlew :androidApp:assembleDebug      # 产物在 androidApp/build/outputs/apk/debug/
./gradlew :shared:testAndroidHostTest    # 歌词解析、链接识别与擦色几何的单元测试
```

需配置 JDK 与 Android SDK，`local.properties` 中的 `sdk.dir` 指向本机 SDK。
联网冒烟测试默认跳过，可通过 `FOLLOW_NET_TESTS=1 ./gradlew :shared:testAndroidHostTest --tests "dev.follow.music.NetworkSmokeTest"` 启用。

CI 发布、缓存维护与代码评审说明见 [.agents/docs/ci-pipeline.md](.agents/docs/ci-pipeline.md)，
应用分层与已知限制见 [.agents/docs/app-architecture.md](.agents/docs/app-architecture.md)。

## 项目结构

- `androidApp/`：Activity、清单、应用图标与主题资源
- `shared/`：KMP 模块，`commonMain` 承载业务与界面，`androidMain` 承载平台实现
- `docs/`：品牌资源与版本说明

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
