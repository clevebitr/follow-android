# Follow Android 架构

## 综述

把 Follow 桌面版「填一条哔哩哔哩链接就能放歌、并且把歌词摆到屏幕上」的用法搬到 Android。
技术栈为 Kotlin Multiplatform + Compose Multiplatform，界面遵循 Material 3 Expressive，
歌词页以 Apple Music 的逐字效果为验收标准。

当前只启用 Android 目标，但业务代码全部位于 `commonMain`，平台能力通过 expect/actual 隔离，
后续增加 iOS 或桌面端不需要重写业务层。

分层与依赖方向（自外向内）：

```
androidApp（Activity/服务声明/资源）
        ↓
shared/commonMain  界面 → 状态中枢 → 领域与数据（歌词、曲库、播放接口）
        ↓
shared/androidMain 平台实现（Media3 播放、文件、取色、HTTP 引擎）
```

## 目录

```
androidApp/                     应用壳：MainActivity、清单、图标与主题
shared/src/commonMain/kotlin/dev/follow/music/
  core/                         曲目、歌词、链接识别的纯数据与纯函数
  net/                          Ktor 客户端、哔哩哔哩解析
  lyrics/                       LRC/yrc 解析、歌词源、匹配与缓存
  data/                         曲库持久化、平台文件读写接口
  player/                       播放状态模型与控制器接口
  ui/theme                      M3E 令牌：类型、圆角、弹簧、动态配色
  ui/components                 封面、时长格式化等通用件
  ui/home                       导入与曲库
  ui/player                     播放页与歌词搜索面板
  ui/lyrics                     逐字歌词排版与绘制
  ui/stats                      统计组件墙
  ui/state                      FollowAppState：界面状态中枢
shared/src/androidMain/kotlin/dev/follow/music/
  net/Http.android.kt           OkHttp 引擎
  data/LocalFiles.android.kt    私有目录读写
  player/AndroidPlayerController.kt  MediaController 封装
  playback/FollowPlaybackService.kt  MediaSessionService + ExoPlayer
  ui/theme/ArtworkSeed.android.kt   封面取色
androidApp/src/debug/kotlin/dev/follow/music/ui/preview/
  *Preview.kt                   @Preview 样本：歌词三种行型、通用组件、设计令牌
```

## 细节

### 链接到发声

1. 入口有三条：输入框、剪贴板、系统分享（`ACTION_SEND`）与 `ACTION_VIEW`。
2. `BilibiliLinks` 从任意文本里取出 BV/av 号；短链先跟随跳转还原页面链接。
3. `BilibiliApi` 依次调用 `x/web-interface/view`（取 cid、标题、UP 主、封面、时长）与
   `x/player/playurl?fnval=16`（取 `dash.audio` 中码率最大的一条）。
4. 音轨地址带时效且绑定来源页，只在内存中保留；播放由后台服务完成，
   数据源统一注入 `Referer`，界面侧只持有 `MediaController`。

### 歌词

1. 自动匹配：按曲目标题推导若干检索词，先网易云后 QQ 音乐，按标题相似度与时长接近程度打分。
2. 网易云优先取 `yrc` 逐字时间轴，退化到整行 `lrc`，并把翻译合并到对应行。
3. 都取不到时使用哔哩哔哩站内字幕（`x/player/v2`）。
4. 校验：行数过少或末行时间与音轨时长相差两成的歌词直接丢弃。
5. 缓存与偏移：解析结果按曲目 id 落到 `filesDir/follow/lyrics`，
   每首曲目单独保存歌词偏移，手动换源会覆盖缓存。

### 歌词页

排版与绘制分离：

- `LyricLayout` 一次性测量全部行，得到每行高度与累计位置；
- 绘制阶段只做三件事：按弹簧滚动、按距离调透明度与模糊、按字符时间表裁剪擦色；
- 逐字进度用屏幕刷新率外推，播放器位置只作为锚点，因此高亮是连续的而不是一格格跳；
  外推值在播放中保持单调，真实位置小幅落后时冻结等待，避免已唱的字回退；
- 擦色的几何计算单独放在 `ui/lyrics/LyricSweep.kt`，折行分带与字符时间表由单元测试锁定；
- 只有词级时间轴完整可用的行才逐字擦色，其余行在行首整行点亮，不用行内进度反推字符位置。

视觉规则见 `ui/lyrics/LyricStyle.kt`：当前行不透明、非当前行按距离衰减到 0.44/0.24 并轻微模糊、
非当前行缩小到 0.965、换行时整体弹簧上移，当前行稳定停在视口上部约三分之一处。

### 预览

- 预览组合位于 app 模块的 debug 源集（`androidApp/src/debug`），运行时不引用：
  歌词三种行型（逐字、折行、行级）、通用组件样本与类型/配色令牌各一屏。
- 预览组合不得触碰 `Playback.controller`、`AppContextHolder` 这类平台单例：
  预览渲染不创建 Application，走到那些单例会直接失败。
- 预览入口写成公开无参函数，与 Studio 模板一致。
- 渲染器与预览必须在同一个模块的类路径上，否则报 `ComposeViewAdapter` 找不到；
  KMP 库模块无法按变体引入 `ui-tooling`，预览因此不能放在 `shared`。

### 设计系统

- 类型：M3 的 15 个基线角色与 15 个 emphasized 角色，emphasized 只改字重与字距。
- 圆角：十档标度，嵌套容器的内圆角等于外圆角减内边距。
- 动效：expressive 弹簧令牌（spatial 允许回弹，effects 阻尼恒为 1）。
- 配色：封面取色作为种子，经 Material Color Utilities 的 TonalSpot 生成整套深色板。

### 关键约定

- 磁盘上只有元数据、歌词与偏移，不出现任何播放地址。
- 网络请求失败一律转成面向用户的中文提示，不向上抛原始异常。
- 共享层不引用 Android 类；需要平台能力时用 expect/actual。

### 已知未完成

- 播放队列只预取一首，跨曲库的完整队列与「上一首」仍受解析时机限制。
- iOS/桌面端未启用，仅保留了代码结构。
- 逐字效果的模糊依赖 `Modifier.blur`，在 Android 12 以下自动退化为只降透明度。
- 歌词测量在主线程完成，长歌词首次进入时有一次可感知的停顿。

## 附录：2026-12 增补

在原结构上补了四块能力，均落在既有分层内，没有新增模块：

### 曲目信息维护

- 曲目元数据存进 `Track`（标题、艺人、专辑、封面、来源）。
- 两处入口：曲库行菜单与播放页信息视图。
- 「编辑」直接改字段；「匹配」按 `艺人 + 标题` 搜网易云与 QQ 音乐，
  选中候选后回填标题、艺人、专辑，封面按需再查一次详情接口。
- 重新解析音轨时用 `mergeMetadata` 以曲库存量为准，避免用户编辑被接口覆盖。

### 歌单

- `Playlist` 只保存曲目 id，曲目本体与播放进度仍由曲库统一维护。
- 曲库行菜单可加入歌单；歌单页支持新建、重命名、删除；详情页支持播放与单曲移出。
- 播放上下文（曲库顺序 / 歌单顺序）显式传入 `play()`，保证「下一首」不越界。

### 导航与播放行为

- 底部导航四项：曲库、歌单、统计、设置，上方常驻迷你播放条。
- 播放页为全屏页，内部有「歌词 / 信息」两个视图。
- 点击正在播放的曲目只切到播放页，不重新开始；续播位置只在用户主动暂停时记录
  （3 秒至结尾前 5 秒之间有效），换曲、停止与中断播放都不记忆。
- 导入结果等一次性反馈走状态中枢的 `notices` 通道，由根部 Snackbar 展示；
  导入失败仍留在曲库页原位，便于对照输入框重试。

### 缓存与日志

- `StorageAdmin` 负责统计与清理：歌词缓存、封面缓存、日志、曲库文件，并给出绝对路径。
- `AppLog` 记录导入、解析、取词、播放的关键节点与失败，超过 256KB 自动截断。
- 设置页可查看日志、清空日志、清空续播位置、清空曲库与歌单。

## 附录：2026-12 增补（通知、统计与渲染开销）

在原结构上再补三块，仍未新增模块。

### 通知栏与实时活动

- 媒体通知由 media3 的 `DefaultMediaNotificationProvider` 生成，本应用只改渠道与图标：
  渠道在服务里预建为中文名与低重要性，小图标取 `androidApp` 里的 `ic_notification`。
- Android 16 起额外发一条进度通知（`Notification.ProgressStyle`），
  带 `setRequestPromotedOngoing(true)` 与短文案「剩余 N 分钟」，由系统提升成状态栏胶囊。
- 这条通知与媒体通知**并存**：媒体通知用 `MediaStyle` 才能进锁屏媒体控件与车机，
  进度通知用 `ProgressStyle` 才能被提升；两种样式互斥，合并会丢掉前者。
- 是否可用先问 `canPostPromotedNotifications()`，整个发布流程包在 `runCatching` 里；
  旧系统、无权限或时长未知时一律不发布。
- 点通知或胶囊带一次性标记回 `MainActivity`，直接落到播放页。

### 收听统计

- `Track` 增加 `playCount` 与 `listenedMs`；`LibraryState.history` 保存最近 300 条播放记录。
- 播放次数在换曲时累加，收听时长只在进度连续前进时才累加：
  拖动与缓冲回跳的差值是几百毫秒以上，因此差值超过 2 秒直接丢弃。
- 聚合在 `listeningStats()` 里一次算完：今日、近七日、常听艺人、常听曲目、最近播放与连续天数，
  按本地时区切日；界面用 `remember(曲库, 记录)` 缓存，不每帧重算。
- 统计墙是双列瀑布流卡片，替代了原来的封面墙：卡片只描述数据，不承担浏览曲库的职责。

### 渲染开销

- `PlaybackState` 不再携带进度。进度走独立的 `PlayerController.progress`，
  界面按需在叶子节点订阅：迷你播放条的进度线、播放页的进度条与位置文本各自读取。
- 顶层 `App` 只订阅播放事件（换曲、暂停、缓冲、模式），因此不再每 120 毫秒整树重组。
- 歌词页改为接收 `position: () -> Long`，逐帧外推循环自己去取位置，
  外层的播放页不会因为位置刷新而重组合。
- 迷你播放条播放键与曲库行共用同一份稳定回调（`@Stable` 持有），列表行为可跳过重组；
  歌单页的曲目映射与预览文案提前算好，不在列表项里线性查找。

## 附录：2026-12 增补（顶栏、分页与热力图）

### 分区页的折叠顶栏

- 曲库、歌单、统计、设置四个分区都用 M3 的 large top app bar 加 `exitUntilCollapsed`：
  静止时是大标题，向上滚动收成一条普通顶栏。
- 折叠状态包在 `FollowTopBarState` 里，实验性 API 不外泄；可滚动内容挂
  `Modifier.nestedScroll(state.nestedScrollConnection)` 才会折叠。
- 分区说明文字改为列表首项，随内容滚走，不再固定占据顶部。
- 顶栏的 `windowInsets` 清零，状态栏高度只由外层 Scaffold 让开一次。

### 播放页

- 歌词与信息放进横向分页，左右滑动与点标题都能切换。
- 切换器不加底衬，两个标签固定宽度，选中换色并长出一条短横线。
- 进度文本只用等宽数字并占固定宽度，且只在整秒边界刷新。
- 歌词偏移有了独立面板：粗调 0.5 / 0.1 秒、细调 10 / 5 毫秒、手填毫秒、重置，
  全部即时生效；偏移存在曲目里随曲库落盘，下次播放沿用。
- 播放失败不再只写日志：错误原文显示在控制区上方，并给一个重试入口。

### 配色与开销

- 封面取色与调色板生成都移到后台线程：换曲时主线程不再做位图分析，
  播放页的入场动画不会因此掉帧。

### 曲库与统计

- 解析面板在曲库非空时收成一行，点开才出现输入框；空库时始终展开。
- 统计页新增十二周收听热力图：按周一对齐、每列七天，按当日分钟数分五档着色，
  八十四格用一次绘制完成。

### 设置页与分组列表

- 设置页按「分组卡片 + 标准条目」排：每组一张卡片，组内条目同构，
  条目之间用缩进分隔线切开；组件在 `ui/components/ListSection.kt`，
  以后新增设置项只需往组里加一条。
- 路径条目用等宽字体并可一键复制；破坏性操作（清空曲库）用错误色标题。
- 迷你播放条与导航栏同宽，底衬是容器色，已播放部分叠一层主题高亮色；
  控件四周留白，两侧还能看见列表从下面穿过。
- 底栏因此改成叠在内容之上的浮动层（不是 Scaffold 的 bottomBar）：
  内容画到屏幕底部，各列表用 `LocalBottomBarsInset` 留出滚动余量。
- 播放中的曲目一旦离开曲库，播放器立刻停止并清空队列，
  避免出现「显示未在播放、声音还在响」的状态。

### 状态归属

- `FollowAppState` 由进程级单例 `AppState` 持有，自带进程级协程作用域。
  分享进入与桌面启动若各起一个 Activity 实例，共享的仍是同一份曲库与播放视图，
  不会出现「这个实例加了歌、那个实例看不到」，也不会互相覆盖磁盘上的曲库。
- `MainActivity` 只在新创建时消费分享意图，重建时不再重复解析同一条链接。
