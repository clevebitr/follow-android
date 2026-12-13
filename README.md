# Follow for Android

把「一条哔哩哔哩链接 + 一屏歌词」搬到手机上的播放器。
界面遵循 Material 3 Expressive，歌词页以 Apple Music 的逐字效果为验收标准。

> 视觉规则参照桌面版 Follow 与 Material 3 Expressive；Android 版为独立实现，未复用其 C 代码。

## 能做什么

- 粘贴哔哩哔哩分享链接、BV/av 号、`b23.tv` 短链，解析出最高码率的纯音轨播放
- 作为系统分享目标接收哔哩哔哩「分享」过来的文本，或作为「打开方式」接收页面链接
- 自动匹配歌词：网易云逐字歌词优先，退到整行 LRC，再退到站内 CC 字幕
- Apple Music 风格歌词页：逐字擦色、非当前行模糊与缩放、弹簧滚动、手动拖动临时取消跟随
- 歌词与信息左右滑动切换；歌词偏移面板按 0.1 / 0.5 秒微调，偏移随曲目保存
- 统计墙：今日收听、近七日走势、十二周热力图、常听艺人、常听曲目与最近播放的卡片瀑布流，入场带生长动效
- 后台播放：媒体通知、锁屏与耳机按键共用同一个媒体会话
- 通知栏：中文渠道名与自有小图标，点通知直接回到播放页；Android 16 起把播放进度提升为
  状态栏实时活动（胶囊显示剩余时间）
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
- 实时活动只用 Android 16 的标准接口；OPPO 流体云、小米超级岛、荣耀灵动胶囊、vivo 原子通知
  的私有能力未接入，这些机型上的胶囊表现取决于系统对媒体通知的镜像策略

## 免责声明

本项目仅供学习与技术研究使用。作者不提供、不托管、不分发任何音视频内容；
播放内容由使用者自行指定，版权归各自权利人所有。
哔哩哔哩、网易云音乐、QQ 音乐的相关接口均为网页端私有实现，
本项目不保证其可用性，使用者须自行遵守所在地法律与各平台服务条款。
