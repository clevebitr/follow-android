# 可读性改造拆分计划

## 综述

本轮改造目标是提升代码可读性，不改变对外行为与持久化格式。
工作按「先改小问题、再提公共方法、再拆大文件」推进，每一步单独验证，
避免一次性大规模搬迁导致排查困难。

约束：

- 只提取至少两处使用的公共方法；仅一处调用时不拆方法。
- 枚举只用于互斥且含义明确的少量状态，不修改已写入文件的字符串值。
- 移动代码时一并保留原说明注释与 `agents see:` 指针。
- 每完成一批运行 `./gradlew :shared:testAndroidHostTest`。

## 目录

- 第一批：枚举与机械清理
- 第二批：重复方法提取
- 第三批：独立功能文件拆分
- 第四批：界面巨型文件拆分
- 第五批：状态中枢与平台服务拆分
- 验证方式

## 细节

### 第一批：枚举与机械清理

1. 新建 `ui/player/PlayerPage.kt`，以 `PlayerPage { Cover, Lyrics, Stats }`
   取代 `App.kt` 的三个页面数字常量与 `PlayerScreen.kt` 的私有 `PlayerTab`。
2. `FollowAppState.kt` 中 `SyncState` 的三个布尔字段改为单一状态枚举
   `SyncAction { Idle, Testing, Uploading, Restoring }`，同步简化 `startSync` 参数。
3. 修正 `PlayerScreen.kt`、`App.kt`、`ArtistDetailScreen.kt`、`AlbumDetailScreen.kt`
   的缩进错位，修正 `FollowAppState.kt` 挂错对象的类说明与 `TimeFormat.kt` 的注释缩进。

### 第二批：重复方法提取

1. `formatBytes` 移到 `core/TimeFormat.kt`，删除 `SettingsScreen.kt` 与
   `FollowAppState.kt` 两份私有实现。
2. `App.kt` 与 `PlayerScreen.kt` 相同的切歌封面/文字过渡移到
   `ui/components/TrackTransitions.kt`。
3. 七个 Store 的 JSON 读写样板移到 `data/JsonFileStore.kt`；特殊逻辑
   （如歌词样式字重归一化、曲库旧数据补齐）留在各自 Store。
4. 文本归一化与名字双向包含判断移到 `core/TextMatch.kt`；字符集略有差异的
   `LyricsRepository`、`ArtistProfiles` 保留各自规则。
5. `filterNot { it.pendingSource }` 统一为 `List<Track>.playableOnly()`。
6. `sweepBrush` 移到 `ui/lyrics/LyricBrush.kt`，用参数区分羽化方向。
7. 其余两处以上重复：`earlierTimestamp`、`stripWrapper`、七天缓存常量与
   新鲜度判断、网易云 Referer 常量集中到 core/net 工具文件。

### 第三批：独立功能文件拆分

1. `FollowAppState.kt` 开头的界面状态数据类移到 `ui/state/FollowUiState.kt`。
2. `SettingsScreen.kt` 的浮动歌词、音频、存储、外观、WebDAV 五个分组各自成文件。
3. `OnboardingScreen.kt` 的四个图示与示意控件移到 `OnboardingIllustrations.kt`。
4. `LyricSources.kt` 拆为接口与注册、网易云、QQ 音乐、B 站字幕四个文件。

### 第四批：界面巨型文件拆分

1. `App.kt` 拆出 `MiniPlayer.kt`、`ScrubLyric.kt`、`FloatingNavBar.kt`；
   队列列表参数重复抽成页面内包装函数。
2. `PlayerScreen.kt` 拆出 `PlayerPanels.kt` 与 `PlayerControls.kt`。
3. `AppleMusicLyrics.kt` 拆出 `LyricRows.kt` 与 `LyricDraw.kt`。
4. 底部弹窗外壳统一为 `components/FollowSheet.kt`；
   歌词搜索与元数据匹配共用候选搜索面板组件。

### 第五批：状态中枢与平台服务拆分

1. `FollowAppState.kt` 按已有分区注释拆出播放与队列、歌手与详情、批量与元数据、
   歌单与分享、歌词与设置同步等扩展文件；共享字段由 `private` 改为 `internal`，
   保留 `AppState.get()` 作为唯一入口。
2. `FollowPlaybackService.kt` 拆出交叉淡化与通知工具；
   `FloatingLyricsWindowHost.kt` 拆出窗口触摸处理；
   `FloatingLyricsService.kt` 拆出通知构建。
3. 平台侧集中通知编号、目录名与状态码常量；`LocalAudioPicker` 与
   `SharedPlaylistPicker` 的相同启动/回调骨架合并为小工具。

### 验证方式

- 每批修改后运行 `./gradlew :shared:testAndroidHostTest`。
- 涉及播放、队列、歌词与界面动画的拆分需对照现有预览与真机路径检查。
- 不在同一批中同时做格式调整与逻辑改动；出现失败时先回退当前批次再排查。
