# 聚合块的入场与高度约束

- 聚合块（`ui/library/HomeHeader.kt`）是懒网格的一项，滚出视野就会被销毁；
  入场标记必须提升到页级（`TracksPage` 的 `homeEntered`），放在块内会每次滚回来都重播一次动画。
- 入场进度用一条 420ms 的 `Animatable`，三段各取子区间做 alpha 与 6dp 上移；
  进度只在 `graphicsLayer` 的 lambda 里读，逐帧只走绘制，不触发组合与测量。
- 聚合块不新增持久化字段：续播、最近添加、常听艺人分别由 `resumePositionMs` /
  `addedAtMs` / `artistStats` 经 `core/LibraryQuery.kt` 的纯函数派生，并按
  `tracks` / `artistStats` 用 `remember` 缓存；`topListenTrackForArtist` 只在
  `artists` 与 `tracks` 变化时重算头像封面。
- 续播点判定（不足 3 秒、距结尾不足 5 秒算没有）只有 `core/LibraryQuery.kt` 一份，
  `FollowAppState.resumePointOf` 委托给它；两处阈值漂移会让「继续收听」与行菜单的
  「继续上次」互相矛盾。
- 最近添加与常听艺人的格子不要整格 `clip(RoundedCornerShape)`：圆角会把下方的标题与
  艺人名在两侧裁断，格子只留 `clickable`，圆角交给封面自己裁。
- 主卡不随续播点消失：没有可续播曲目时退到最新加入的一首，标题换成「开始收听」，
  进度条隐藏；否则首屏头部会在刚加入歌曲时缺一块。
- 主卡色调取 `rememberFluidColors(LocalArtworkPalette.current)`，跟的是当前播放曲目
  而不是主卡展示的那一首（两者通常一致，暂停后也一致）；不要为色调另跑一次封面取色。
- 今日收听方块自己读 `state.stats`，让统计快照的刷新只重组这一颗；迷你柱状图按窗口
  内峰值归一，全零时保底 3dp 高度。
- `shuffleAll()` 要排除当前曲目：抽到同一首时 `play()` 会走「同一首」分支只跳播放页，
  看着像随机播放没生效。

# 渐层头图与切换页面的状态

- 环境色场是整窗级的（`App.kt` 根容器 + `AmbientBackdrop`），不再放在
  `LibraryScreen` 里：分区页会被分页容器裁掉、宽度受限，且只有曲目页有。
  顶栏恒透明、内容上沿的渐隐、滚动期间暂停等衔接约束见
  `ui-Theme.md#整窗环境色场与滚动衔接`。
- 曲目页的列表与网格共用同一个 `LazyVerticalGrid` 与同一份 `rememberLazyGridState`：
  切换排列只改列数（`Fixed(1)` / `Adaptive`），换成两个独立的懒容器时滚动位置会丢，
  表现就是切一下跳回顶部。
- 搜索关键词是页内 `rememberSaveable`，不落盘；切到歌单页时清空，避免回来残留过滤条件。
  过滤与排序结果按 `tracks` / `query` / `sort` 三键 `remember`。
- 顶栏 `＋` 走 `openImportSheet()` 打开未提交态的面板：`ImportMusicSheet` 之前假定
  已有 `rawInput`，不补 `session.trackId == null` 分支时点开会是一片空白。

# 当前播放行的进度底色

- 当前播放行用 `primaryContainer` 底色，进度改成从左侧铺开的强调色填充（`PlaybackFill`），
  不再画底部细线；填充由 `drawBehind` 画在内容背后，随外层 `Surface` 的圆角裁切。
- 进度订阅收在 `PlaybackFill` 这个小组件里，`enabled` 跟随 `LocalTabContentVisible`；
  订阅放在 `TrackRow` 里会让每次进度刷新重组整行。

# 被播放页遮挡时的快照冻结

- 起播瞬间 `beginListening` 会整体替换 `library`（新 `tracks`、`artistStats`、`history`），
  进度落盘每十秒也会替换一次；被播放页盖住的曲库页若继续订阅这些快照，会在展开动画与
  滑动切换歌词页的帧上整页重组。
- `TracksPage` 与 `HomeHeader` 读 `LocalTabContentVisible`：可见时才读取 `state.library`
  与 `state.stats` 并写入 `remember` 数组缓存，隐藏期间沿用上一次可见快照，
  可见性翻转时重新读取最新值。统计墙使用同一模式（`StatsWall`）。
- 冻结的是读取入口，不改变写入：播放次数、收听时长与统计仍照常落盘；
  回到分区时列表与头部会自动拿到最新快照。
