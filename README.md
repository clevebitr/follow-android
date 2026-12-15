# Follow for Android

一款本地优先的 Android 音乐播放器：曲库、歌词、封面与收听统计都在自己的设备上，
界面遵循 Material 3 Expressive，歌词页以 Apple Music 的逐字效果为验收标准。

曲库以本地导入与用户自行准备的内容为主。想听的歌只存在于视频站点时，
应用提供一个入口，方便你在哔哩哔哩上找到那支视频，是否引用由你自己决定。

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

**导入**：手动粘贴链接即可把音乐加进曲库（也可作为系统分享目标接收链接），
也可从系统文件选择器批量导入本地音频（引用原文件、解析内嵌标签与封面，支持多选）；
曲目元数据与歌词落盘保存，音频不随应用分发，由使用者自行准备。

**歌词**：自动匹配歌词，优先网易云或 QQ 音乐的逐字时间轴（yrc / QRC），退到整行 LRC，再退到站内字幕；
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

**悬浮歌词**：在桌面或其他应用上浮出一层歌词，跟随本应用播放逐字扫色。
样式参照 Apple Music 的焦点行：整块只显示当前这一句，用系统粗体，文字只有一种颜色——
唱过的提到接近不透明、没唱到的压暗，没有逐字时间的句子整句亮起，唱到的词会微微上浮；
换行是整行的滚动，旧句滚出、新句升上来，窗口宽高跟着歌词长短弹簧伸缩；
胶囊边缘还有一圈主题色描边，表示这首歌唱到哪了。字号、字重、颜色、底板与对齐都能自己调，还有三套预设。
点一下浮层会浮出小锁，锁住后位置不会被手滑拖走，此时触摸穿透到桌面。
需要「显示在其他应用上层」权限；锁屏时自动隐藏（系统窗口层级限制）。

**同步**：配置 WebDAV 后可双向同步歌单与收听统计，换设备不必从头累积。

**歌单分享**：歌单页右上角的更多菜单里可以导入与导出歌单。歌单可以写简介、指定封面
（不指定时取第一首带封面的曲目），详情页头部展示创建日期与歌单自己的收听时长。
导出的 JSON 经系统分享面板发出，只带歌单名、简介与每首歌的标题、作者、专辑，不含任何
播放链接与收听统计。别人发来的 JSON 可以在文件管理器里选「打开方式」交给 Follow，也
可以从菜单导入。导入的文件先成为一张待获取元数据的预处理歌单：点「获取元数据」后，
对得上本机曲库的曲目直接转正，对不上的留作占位并提示需要音频源；点占位会弹出通用操作
面板，可跳去哔哩哔哩搜索或复制歌曲信息，自己准备音频后在曲库导入对应链接，占位会自动补齐。

**外观**：明暗可跟随系统或手动指定浅色、深色；配色可以从封面取色、跟随系统取色引擎，
或从五套预制调色板里挑；设置里另有背景样式开关。静态档把封面放大模糊；动态流体档不用封面图，
而是从封面挑出几个色相铺成缓慢流动的色场，背景总跟着当前这首曲子，
与配色来源的设置无关（无封面时才回落到主题色）。底栏是浮在内容之上的胶囊。

**音频处理**：设置里可开关音量均衡（实时按目标响度调增益、峰值限幅，整首播完后
记住这首歌的响度，下次直接按固定增益处理）与歌曲交叉淡化（下一首提前淡入并与当前曲目
重叠，只在自然播完自动切歌时生效，时长可调 0–12 秒）。

**控制面板律动**：播放页底部控制面板带一层磨砂底与星尘粒子背景，粒子颜色与布局由封面取色
生成种子，亮度与扩散幅度跟随实时响度与低频律动；可在设置的外观分组开关与调强度，
暂停时停止刷新，不额外占用资源。

**新手引导**：首次启动自动展示四页图文引导（导入与播放、播放页与歌词、胶囊与队列、
悬浮歌词与设置），可滑动或跳过；完成后在设置的「关于」里可以随时重看。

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

发布走标签：`vX.Y.Z` 或 `vX.Y.Z-r` 触发正式版流程，只构建签名包；`vX.Y.Z-d`
触发调试版流程，只构建 debug 包并发布为 prerelease。已存在 Release 的标签不会重复构建。
标签里的版本号由 CI 注入（`-PfollowVersionName` / `-PfollowVersionCode`），
Release 说明由提交记录自动生成，并附带按开发者汇总的贡献度与变更清单。
正式版发布的同一条说明还会自动发到 Discussions（Announcements，权限不足时
回退到 General）并 `@` 贡献者，走 GitHub 原生通知提醒开发者。

单元测试独立在 `test` 流程中运行（PR、main 与手动触发），不随标签发布重复执行。
AI 代码评审使用 PR-Agent + OpenRouter 免费模型，需要在仓库 Secrets 中配置
`OPENROUTER_API_KEY`，未配置时自动跳过。完整流程、缓存滚动清理与所需 Secrets 见
[.agents/docs/ci-pipeline.md](.agents/docs/ci-pipeline.md)。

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

本项目仅供学习与技术研究使用，**不是任何平台的客户端替代品**。

- 作者不提供、不托管、不分发任何音视频内容；曲目、音源与链接均由使用者自行准备与指定，
  版权归各自权利人所有。
- 应用不代替任何人访问或下载付费内容，也不绕过任何平台的权限与区域限制；
  使用者须自行确认自己对所访问内容的权利，并遵守所在地法律与各平台服务条款。
- 涉及的第三方接口均为其网页端私有实现，稳定性与可用性不在本项目承诺范围内；
  如相关平台提出异议，本项目会停止对应入口。
- 榜单等展示内容仅作浏览，应用内不提供来源不明的音源；
  第三方平台的使用方式与结果，与作者无关。
