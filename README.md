# Follow for Android

把「一条哔哩哔哩链接 + 一屏歌词」搬到手机上的播放器。
界面遵循 Material 3 Expressive，歌词页以 Apple Music 的逐字效果为验收标准。

![status](https://img.shields.io/badge/build-assembleDebug%20passing-brightgreen)

## 能做什么

- 粘贴哔哩哔哩分享链接、BV/av 号、`b23.tv` 短链，解析出最高码率的纯音轨播放
- 作为系统分享目标接收哔哩哔哩「分享」过来的文本，或作为「打开方式」接收页面链接
- 自动匹配歌词：网易云逐字歌词优先，退到整行 LRC，再退到站内 CC 字幕
- Apple Music 风格歌词页：逐字擦色、非当前行模糊与缩放、弹簧滚动、手动拖动临时取消跟随
- 歌曲墙：可无限拖动的封面网格，松手带惯性
- 后台播放：媒体通知、锁屏与耳机按键共用同一个媒体会话
- 封面取色驱动整套 M3 深色配色

## 构建

工具链：Gradle 9.9.4 / AGP 9.5.3 / Kotlin 2.4.21 / Compose Multiplatform 1.13.0，
compileSdk 37.2、minSdk 26、targetSdk 37，JDK 17 以上（本机验证用 JDK 21）。

```sh
export JAVA_HOME=/path/to/jdk21
export ANDROID_HOME=/path/to/android-sdk
./gradlew :androidApp:assembleDebug      # 产物在 androidApp/build/outputs/apk/debug/
./gradlew :shared:testAndroidHostTest    # 歌词解析与链接识别的单元测试
```

联网冒烟测试（会真实请求哔哩哔哩与网易云，默认跳过）：

```sh
FOLLOW_NET_TESTS=1 ./gradlew :shared:testAndroidHostTest --tests "dev.follow.music.NetworkSmokeTest"
```

`local.properties` 中的 `sdk.dir` 需要指向本机 SDK。

## 结构

- `androidApp/`：Activity、清单、图标与主题资源
- `shared/`：Kotlin Multiplatform 模块，业务与界面全部在 `commonMain`，
  Android 能力在 `androidMain` 以 expect/actual 实现

分层、数据流与已知限制见 [.agents/docs/app-architecture.md](.agents/docs/app-architecture.md)。

## 已知限制

- 播放队列一次只预解析一首，曲库内跨曲的「上一首」受解析时机限制
- 逐字歌词依赖歌词源提供词级时间轴，缺失时退化为整行按时间线性擦色
- 歌词模糊依赖 `Modifier.blur`，Android 12 以下只降低透明度
- 仅启用 Android 目标，iOS 与桌面端仅保留代码结构

## 免责声明

本项目仅供学习与技术研究使用。作者不提供、不托管、不分发任何音视频内容；
播放内容由使用者自行指定，版权归各自权利人所有。
哔哩哔哩、网易云音乐、QQ 音乐的相关接口均为网页端私有实现，
本项目不保证其可用性，使用者须自行遵守所在地法律与各平台服务条款。
