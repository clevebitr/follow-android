# Follow for Android

一款把哔哩哔哩音轨当作音乐库来听、并把歌词铺满一屏的 Android 播放器。
粘贴一条分享链接即可开始播放，界面遵循 Material 3 Expressive，歌词页以 Apple Music 的逐字效果为验收标准。

## 界面

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/lyrics.jpg" alt="歌词页" /></td>
    <td width="33%" align="center"><img src="docs/screenshots/info.jpg" alt="歌曲信息" /></td>
    <td width="33%" align="center"><img src="docs/screenshots/library.jpg" alt="曲库" /></td>
  </tr>
  <tr>
    <td align="center"><sub>逐字歌词 · 翻译 · 播放控制</sub></td>
    <td align="center"><sub>歌曲信息 · 歌词来源与偏移</sub></td>
    <td align="center"><sub>曲库 · 导入面板与悬浮胶囊</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/trends.jpg" alt="趋势榜单" /></td>
    <td width="33%" align="center"><img src="docs/screenshots/stats.jpg" alt="统计" /></td>
    <td width="33%" align="center"><img src="docs/screenshots/settings.jpg" alt="设置" /></td>
  </tr>
  <tr>
    <td align="center"><sub>趋势 · 只读榜单</sub></td>
    <td align="center"><sub>统计 · 今日收听与趋势</sub></td>
    <td align="center"><sub>设置 · 缓存与同步</sub></td>
  </tr>
</table>

## 能力

**取歌**：粘贴分享链接、BV/av 号或 `b23.tv` 短链，解析出最高码率的纯音轨；
也可作为系统分享目标与「打开方式」接收哔哩哔哩链接。

**歌词**：自动匹配歌词，优先网易云逐字时间轴，退到整行 LRC，再退到站内字幕；
逐字擦色、非当前行模糊与缩放、弹簧滚动，可手动拖动页面，并按曲目保存歌词偏移。

**收听**：曲库、趋势、统计墙与设置四个分区，曲库内再分曲目与歌单两页；
后台播放共用同一个媒体会话，通知栏、锁屏与耳机按键一致，
Android 16 起把播放进度提升为状态栏实时活动。

**队列**：胶囊可以「长开」成播放队列，长按拖动排序、逐首移除，也可以按曲库重新随机生成；
单曲点播时队列按曲库自动铺好，不会只有一首。

**管理**：曲库可切列表或网格视图，长按多选后批量重新解析音轨、批量匹配元数据；
播放页信息区显示首次收听时间、累计时长、播放次数与歌手头像简介。

**趋势**：内置中国大陆地区的网易云榜单，只供浏览；点条目可从底部面板复制歌名、
跳到哔哩哔哩自己找视频，或在曲库里已有时直接播放。

**同步**：配置 WebDAV 后可双向同步歌单与收听统计，换设备不必从头累积。

**外观**：配色可以从封面取色、跟随系统取色引擎，或从五套预制调色板里挑；
设置里另有背景样式开关（静态模糊 / 动态流体预留位），底栏是浮在内容之上的胶囊。

## 技术栈

Kotlin Multiplatform + Compose Multiplatform。业务与界面全部位于 `commonMain`，
Android 能力（Media3 播放、文件、取色、HTTP 引擎）在 `androidMain` 以 expect/actual 实现，
当前只启用 Android 目标。

工具链：Gradle 9.9.4 / AGP 9.4.0 / Kotlin 2.4.21 / Compose Multiplatform 1.13.0，
compileSdk 37.2、minSdk 26、targetSdk 37，JDK 17 以上。

## 构建

```sh
export JAVA_HOME=/path/to/jdk21
export ANDROID_HOME=/path/to/android-sdk
./gradlew :androidApp:assembleDebug      # 产物在 androidApp/build/outputs/apk/debug/
./gradlew :shared:testAndroidHostTest    # 歌词解析、链接识别与擦色几何的单元测试
```

联网冒烟测试会真实请求哔哩哔哩与网易云，默认跳过：

```sh
FOLLOW_NET_TESTS=1 ./gradlew :shared:testAndroidHostTest --tests "dev.follow.music.NetworkSmokeTest"
```

`local.properties` 中的 `sdk.dir` 需指向本机 SDK。

发布走标签：推送形如 `v1.1.0` 的标签后，CI 用标签里的版本号（`-PfollowVersionName` 注入）
构建签名包并发布到该标签的 Release；推到 main 只跑测试与 debug 打包。

调整界面时可打开 `androidApp/src/debug/.../ui/preview` 下的 Compose 预览，
其中备有歌词三种行型、通用组件与类型/配色令牌的样本。

## 代码结构

- `androidApp/`：Activity、清单、图标与主题资源
- `shared/`：KMP 模块，`commonMain` 承载分层业务与界面，`androidMain` 承载平台实现

分层、数据流与已知限制见 [.agents/docs/app-architecture.md](.agents/docs/app-architecture.md)。

## 已知限制

- 播放队列一次只预解析一首，跨曲库的「上一首」受解析时机限制
- 榜单只读：条目里没有音频地址，想听需先在曲库导入对应链接
- 应用内不调用哔哩哔哩的搜索接口：找歌只能唤起对方应用的搜索页，或自行分享链接回来
- 演出与巡演信息没有可信来源，艺人卡片不展示这类内容
- 歌词只有行级时间轴时整行点亮，不做逐字推算
- 歌词模糊依赖 `Modifier.blur`，Android 12 以下只降低透明度
- 仅启用 Android 目标，iOS 与桌面端只保留代码结构
- 实时活动只用 Android 16 的标准接口，国产 ROM 的私有胶囊能力未接入

## 免责声明

本项目仅供学习与技术研究使用。作者不提供、不托管、不分发任何音视频内容，
播放内容由使用者自行指定，版权归各自权利人所有。
哔哩哔哩、网易云音乐、QQ 音乐的相关接口均为网页端私有实现，本项目不保证其可用性，
使用者须自行遵守所在地法律与各平台服务条款。
