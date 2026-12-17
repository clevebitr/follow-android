# 代码审查报告

## 综述

本文记录对 Follow for Android 从头开始的逐批代码审查结果。审查自顶向下推进：
应用入口与根界面 → 状态中枢 → 领域与数据层 → 平台实现 → 界面各页。
每条问题写明位置、现象、影响与修改建议，按「建议优先修 / 建议修 / 以后再说」排列。
审查只记录问题，不直接改动代码。

## 修复记录

| 条目 | 提交 | 说明 |
| --- | --- | --- |
| 第 10 条 | `0ab8e94` | 保存曲库时保留排序方式 |
| 第 11 条 | `45976a0` | 保留批量解析后的播放次数与收听时长 |
| 第 12 条 | `46e143a` | 修正榜单加载中切换榜单的错乱 |
| 第 2 条 | `6c5fb34` | 返回键优先关闭展开的播放队列 |
| 第 1 条 | `6ce9d5e` | 启动读盘移到后台线程 |

## 目录

- 第 1 批：入口与根组合
- 第 2 批：状态中枢
- 第 3 批：核心逻辑、歌词、网络与本地存储
- 第 4 批：Android 平台实现
- 第 5 批：界面各页
- 总体结论与修复顺序

## 第 1 批：入口与根组合

范围：`AndroidManifest.xml`、`MainActivity.kt`、`FollowApplication.kt`、`App.kt`。

### 建议优先修

**1. 启动时在主线程同步读盘**

位置：`FollowAppState.kt` 第 403、499、505、509、513、518 行，由 `App.kt` 启动时创建状态中枢触发。
现象：应用启动即同步读取曲库、网盘设置、外观、音频设置、新手引导、悬浮歌词设置 6 份文件，
读完后还在主线程做艺人信息、艺人统计、首次收听时间三项补全与一次统计计算。
影响：文件一大，启动就卡顿掉帧；与文档中「磁盘初始化已移到后台」的说法不一致。
建议：先以空数据渲染首帧，在后台读取文件与计算统计，完成后回填。

**2. 返回键不关闭展开的播放队列**

位置：`App.kt` 第 332 行、第 795～810 行。
现象：在曲库页展开迷你队列后按返回键会直接退出应用；在其他分区按返回时队列也不会收起。
影响：不符合「返回先关眼前弹层」的直觉，容易误以为数据丢失或应用异常。
建议：把「队列是否展开」纳入返回键处理条件，按返回时先收起队列。

### 建议修

**3. 备份与明文网络配置过宽**

位置：`AndroidManifest.xml` 第 18～19 行。
现象一：`allowBackup="true"` 且没有备份规则，私有目录里的网盘凭据（按文档为明文）会被系统云备份带走。
现象二：`usesCleartextTraffic="true"` 对所有地址放行明文请求，原意只是访问局域网 NAS。
建议：关闭自动备份或排除凭据文件；改用网络安全配置，只对用户自填的局域网地址放行明文。

**4. 打开外部歌单文件整读且无大小上限**

位置：`MainActivity.kt` 第 96～109 行。
现象：收到「打开方式」传来的文件就在主线程整份读成字符串，不限制大小。
影响：大文件导致卡顿或内存不足；外部应用可直接触发该入口。
建议：限制大小（如 1MB），超限拒绝，并改到后台线程读取。

**5. 两处永远执行不到的代码**

位置：`App.kt` 第 750 行、第 1411 行。
现象：第 750 行 `else if` 的条件与上一个 `if` 完全相同；第 1411 行播放页分支不会被分区容器走到，
且缺少必要回调参数。
建议：删除。

### 以后再说

**6. 连续两条相同提示被截断**

位置：`App.kt` 第 248 行。提示以文案字符串为计时键，相同文案再次出现时不重新计时。
建议：提示附带自增序号，用序号作为键。

**7. 用反射给四个标签页起名字**

位置：`App.kt` 第 1289 行。`screen::class.simpleName` 属于反射，违反「克制使用反射」条款；
名字可空，开启混淆后可能四个键重名导致崩溃。建议改为用条件分支返回固定字面量。

**8. 崩溃兜底缺少最后一步**

位置：`FollowApplication.kt` 第 29～35 行。系统原异常处理器为空时错误被吞、进程不退出。
建议：原处理器为空时主动结束进程。

**9. 注释残留**

位置：`App.kt` 第 900 行附近。`settled` 回调里同义注释写了两遍；另有多处旧注释与新注释叠放。
建议：清理时一并删除。

## 第 2 批：状态中枢

范围：`ui/state/FollowAppState.kt`（3118 行），负责曲库保存、播放调度、歌词取用、歌单、同步等核心逻辑。

### 建议优先修

**10. 曲库排序方式从未真正保存**

位置：`librarySnapshot()`（`FollowAppState.kt:3031` 附近）漏掉 `librarySort` 字段。
现象：`selectLibrarySort` 改完排序后调用 `persistLibrary()`，但组装要写入文件的数据时没有带上排序方式，
重建出来的对象回落到默认值「最近添加」。
影响：用户选的排序方式重启后丢失。
建议：快照里补上 `librarySort = library.librarySort`。

**11. 批量「重新解析音轨」会清零每首歌的播放次数与累计时长**

位置：`mergeMetadata()`（`FollowAppState.kt:2972` 附近）只抄了标题、艺人、时长等字段，
漏抄 `playCount`、`listenedMs`；`processOne(BatchKind.Resolve)` 又把结果写回曲库。
现象：批量重新解析后，接口返回的新曲目记录里播放次数与累计时长为 0，覆盖进曲库。
影响：统计数据丢失。
建议：`mergeMetadata` 补齐这两个字段（以及 `pendingSource`）。

**12. 榜单加载中切换榜单会卡住并显示错榜**

位置：`selectChart()`、`loadChart()`（`FollowAppState.kt:1832~1860`）。
现象：上一个榜单还在加载（`loading=true`）时点另一个榜单，状态里的榜单名换了，但 `loading` 仍是 true，
`loadChart` 直接返回，不发新请求；旧请求回来后把旧榜单内容写进新榜单名下。
影响：看到的榜单与选中的名字不一致，要退出重进才好。
建议：切换时取消上一个请求或用请求号丢弃旧结果。

### 建议修

**13. 从艺术家页点远程歌曲可能点到「占位曲目」**

位置：`playRemoteSong()` 用 `matchLocalTrack(library.tracks, song)`，没有排除分享歌单导入的占位曲目。
现象：库里存在同名占位曲目时会被匹配到，随后用空链接去解析，报错。
建议：改用 `tracksWithSource()` 或过滤掉 `pendingSource`。

**14. 多处异步请求会串位**

- `loadArtistProfile()`：切换歌手后，旧歌手的请求后回来会覆盖新歌手的资料。
- `runMatch()`、`runSearch()`：连开两次搜索，旧结果可能覆盖新结果。
- `applyCandidate()`：应用候选时用的是「此刻正在播放的歌」，不是打开搜索面板时的那首。
建议：都加请求号或记下目标曲目 id，返回时校验。

**15. 队列预解析的结果可能塞回旧队列**

位置：`prepareNext()` 异步解析完成后直接 `appendQueue`，不检查期间队列是否被编辑、清空或删除曲目。
建议：解析完成后核对目标仍是当前上下文的下一首。

**16. 取消批量任务后已完成的修改没写入文件**

位置：`startBatch()` 中 `replaceTrack(..., persist = false)`，取消时跳过循环后的 `persistLibrary()`。
影响：已成功处理的元数据只在内存里，进程被杀后就丢了。
建议：取消也补一次保存。

**17. 点正在播放的那首歌会清掉歌单时长归属**

位置：`play()` 第一行把 `listeningPlaylistId = null`，之后才判断「同一首只切到播放页」。
影响：从歌单起播后到曲库里点同一首歌进播放页，之后听歌时长不再计入歌单。
建议：先判断同一首的提前返回，再清归属。

### 以后再说

**18. 统计重算频繁且可能乱序**

`persistLibrary()` 每次都启动一次后台统计重算，切换网格/排序也会触发；多次重算并发时旧结果可能后写覆盖新结果。
建议：只对影响统计的变更触发，并加版本号或取消旧任务。

**19. 手动换歌词源后的来源标记没有立即保存**

`applyCandidate()` 里 `replaceTrack(..., persist = false)`，只等后续其他保存顺带写入。

**20. 清空曲库或删除曲目时不取消在途任务**

进行中的队列预解析、导入解析、歌单元数据任务可能在清空后继续写入播放器或曲库。
建议：清空/删除时一并作废对应任务。

**21. 歌单元数据任务的忙碌标记没有兜底**

`resolvePlaylistMetadata()` 的 `playlistMetadataBusy` 没有放在 `try/finally`，中途异常会永久禁用入口。

**22. 小冗余**

`upcomingQueue()` 里 `indexOf(...).let { if (it < 0) -1 else it }` 与直接取结果等价；`play()` 重复置空归属字段。

## 第 3 批：核心逻辑、歌词、网络与本地存储

范围：`core/`、`lyrics/`、`net/`、`data/`、`player/PlayerController.kt`。

### 建议修

**23. QQ 歌词缓存是普通 `MutableMap`，会被并发读写**

位置：`lyrics/LyricSources.kt` 的 `QqMusicProvider.qrcCache`。
现象：手动筛选歌词时并发探测多条候选是否含逐字歌词，多个后台线程同时读写甚至 `clear()` 同一个普通 map。
影响：偶发数据错乱或崩溃。
建议：加锁、换并发容器，或限制为单线程访问。

**24. 艺术家与专辑目录的磁盘读写仍在主线程**

`FollowAppState.loadArtistProfile`、`runArtistDetailLoad`、`runAlbumDetailLoad` 等处的
`RemoteCatalogStore.loadXxx` 直接同步读写文件；这几个方法在 `Main.immediate` 协程或事件回调里调用。
建议：统一放到后台线程。

**25. 无调用者的公开方法**

`net/BilibiliApi.kt` 的 `refreshAudio()` 没有任何调用方，属于多余的预留代码。

**26. 统计页的曲目数把占位曲目算进去了**

`core/ListeningStats.kt` 的 `trackCount = tracks.size`，而输入是整库（含分享歌单占位曲目）。
影响：统计页「共 N 首」偏大、平均播放次数偏小。
建议：统计前过滤 `pendingSource`。

### 以后再说

**27. 文件写入失败被静默吞掉**

`data/LocalFiles.android.kt` 的 `write`、`writeAtomic`、`append` 都用 `runCatching` 吞掉异常，
保存曲库失败时界面无感知。

**28. 日志模块的小问题**

`core/AppLog.kt` 用 `throwable::class.simpleName`（反射）；日志在调用线程同步写入，主线程播放事件也会写；
日志满 256KB 时的整体读回与重写也在调用线程进行。

**29. 循环中反复构造正则**

`LyricsRepository.normalize`、`LyricQueryBuilder.terms`、`BilibiliApi.parsePageIndex` 每次调用都新建 `Regex`，
项目其它地方已约定用顶层常量。

**30. 文档与实际不符**

`LyricSources.kt` 顶部注释仍写「QQ 音乐：只有整行 LRC」，实际已支持 QRC 逐字歌词。

**31. 极短边界**

`BilibiliApi.resolve` 在接口未返回 `bvid` 时拼出的 `pageUrl` 不含 BV 号，之后再次按链接解析会失败。

## 第 4 批：Android 平台实现

范围：`shared/src/androidMain`（播放服务、播放控制器、交叉淡化、响度处理、律动分析、实时活动、悬浮歌词服务与窗口、本地音频、存储统计、文件导出、取色、系统栏）。

### 建议修

**32. 双击隐藏悬浮歌词后，锁屏再解锁会自己冒出来**

位置：`FloatingLyricsService` 的 `keyguardReceiver`：`ACTION_USER_PRESENT -> setVisible(true)`。
现象：用户双击浮层隐藏后，只要锁屏再解锁，浮层就被强制重新显示。
建议：区分「因锁屏自动隐藏」与「用户主动隐藏」，解锁只恢复前者。

**33. 缓冲期间按暂停按钮无效**

位置：`AndroidPlayerController.togglePlayPause()` 用 `isPlaying` 判断。
现象：缓冲时 `isPlaying` 为 false 但 `playWhenReady` 为 true，按暂停键会再次调用 `play()`，无法暂停。
建议：按 `playWhenReady` 决定暂停还是播放。

**34. 播放服务连接失败后没有重试**

位置：`AndroidPlayerController.connect()` 失败时只写错误到状态，不再重连。
影响：首次连接失败后应用内所有播放控制都失效，只能重启应用。

**35. 存储统计与清理在主线程遍历目录**

位置：`StorageAdmin.usage()`、`clearMediaCaches()`、`clearImageCache()` 由 `refreshStorage()` 在主线程调用；
清空曲库/打开设置页都会同步遍历、删除目录，文件多时会卡顿。
建议：移到后台线程，界面先显示占位。

**36. 服务退出后资源没有完全释放**

`FollowPlaybackService.onDestroy` 取消了 `serviceScope`，但 `ioScope` 与 `OkHttpClient` 没有关闭；
`AndroidPlayerController.release()` 也没有取消自身的 `scope` 与连接中的 future。

### 以后再说

**37. 悬浮歌词后台取词后刷新不及时**

`observePlayback` 只在播放状态或进度变化时把 `state.lyrics` 推给画布。
缓冲或暂停期间歌词加载完成后，没有新的进度上报，浮层要等下一次进度变化才更新。

**38. 悬浮歌词通知被无意义地反复重建**

`notifyState` 用 `notificationTrack === track` 做引用比较；曲库每次落盘都会生成新的曲目对象，
播放中每 10 秒落盘一次就会重建一次通知。

**39. 本地音频拿不到持久化权限时无提示**

`LocalAudioPicker.deliver` 对 `takePersistableUriPermission` 的失败直接忽略，仍把 URI 交给导入流程；
重启后该文件无法播放，用户不知道为什么。

**40. 播放服务启动时在主线程读文件**

`LoudnessStore.load()`（逐曲响度缓存可能较大）与 `AudioSettingsStore.load()` 都在服务 `onCreate` 主线程同步读取。

**41. 暂停时的歌词加载链路**

悬浮歌词服务 `ensureLyrics` 会调用整个应用状态中枢的 `loadLyrics`，若此时进程里还没有状态中枢，
会顺带触发状态中枢的初始化与全部同步读盘（与第 1 条同源）。

## 第 5 批：界面各页

范围：`ui/` 下各屏幕（播放页、曲库与歌单、设置、统计、趋势、新手引导、悬浮歌词画布与通用组件）。
这一层以 Compose 界面为主，抽查重点为状态读取、用户操作链路与列表键值。

### 建议修

**42. 趋势页的本地匹配同样没有排除占位曲目**

位置：`ui/trends/TrendsScreen.kt` 的 `localMatches` 用 `matchLocalTrack(state.library.tracks, entry)`。
现象：与第 13 条同源，曲库里存在同名占位曲目时，趋势页会把「在曲库播放」显示出来，点了却解析失败。
建议：统一使用 `tracksWithSource()`，或在 `matchLocalTrack` 内排除占位曲目。

### 以后再说

**43. 进入设置页会重复扫描两次存储**

`App.kt` 的 `LaunchedEffect(state.screen)` 与 `SettingsScreen` 的 `LaunchedEffect(Unit)` 都会调用
`state.refreshStorage()`，各遍历一次目录；而目录遍历本身仍在主线程（见第 35 条）。

**44. 播放页整页订阅整份播放快照**

`ui/player/PlayerScreen.kt` 用 `state.playback.collectAsState()` 读取整份快照，缓冲、队列变化、
错误提示都会重组整页 1700 行。项目的其它位置已改为按字段拆分订阅，这里没有同步。

**45. 界面层直接调用播放控制器**

`PlayerScreen`、`App` 的迷你播放条、悬浮歌词服务都直接调用 `Playback.controller`，
状态中枢并非播放控制的唯一入口，行为分散在界面各处，不方便统一测试与改动。

**46. 新手引导按返回键会被记为「已看过」**

`ui/onboarding/OnboardingScreen.kt` 在第 0 页按返回键会调用 `onFinish()`，
而 `finishOnboarding()` 会写入「已完成」，用户误按一次返回以后就不会再看到引导。
如果这是有意的「返回即跳过」，建议在文档或交互提示里写明。

**47. 悬浮歌词样式页的选项点击即写盘**

`ui/floating/FloatingLyricsStyleScreen.kt` 的字重、颜色、对齐、暂停淡出选项每次点击都走
`updateFloatingLyricsStyle` 立即保存并刷新浮层；滑杆已正确使用「拖动预览、松手保存」。连续点选时写入偏多。

**48. 大文件可维护性**

`ui/state/FollowAppState.kt`（3118 行）、`App.kt`（2615 行）、`PlayerScreen.kt`（1766 行）、
`AppleMusicLyrics.kt`（1637 行）都远超单文件可读范围；虽然内部有分区注释，仍建议按职责拆分为多个文件。

## 总体结论与修复顺序

共记录 48 条：建议优先修 5 条、建议修 20 条、以后再说 23 条。整体架构清晰、分层与文档较完整，
主要风险集中在四类：主线程读盘与遍历、状态中枢的异步竞态与字段遗漏、占位曲目口径不统一、
悬浮歌词与后台服务的状态同步。

### 建议的修复顺序

1. 数据正确性：第 11 条（批量解析清零统计）、第 10 条（排序不落盘）、第 12 条（榜单切换错乱）。
2. 启动与卡顿：第 1 条（主线程同步读 6 份文件）、第 35 条与第 43 条（存储统计遍历）。
3. 用户可见行为：第 2 条（返回键与队列）、第 32 条（悬浮歌词解锁后自动弹出）、第 33 条（缓冲时无法暂停）、
   第 13 与第 42 条（占位曲目匹配）。
4. 竞态与健壮性：第 14、15、16、20 条（请求串位、队列残留、未落盘、未取消任务）、第 23 条（QQ 歌词缓存并发）。
5. 安全与配置：第 3 条（备份与明文流量）、第 4 条（外部文件无上限）。
6. 其余低优先级项与风格项按批次清理。

### 测试补充建议

项目已有 24 个单元测试，覆盖歌词解析、同步合并、统计、链接识别等纯逻辑。本次发现的高优先级问题
大多落在「状态中枢的字段完整性」与「异步结果校验」上，可优先补三类测试：
`FollowAppState.librarySnapshot()` 的字段完整性、`mergeMetadata()` 保留全部本机字段、
榜单与搜索请求的过期结果丢弃逻辑。
