# 聚合块的入场与高度约束

- 聚合块（`ui/library/HomeHeader.kt`）是 `LazyColumn` / `LazyVerticalGrid` 的一项，
  滚出视野就会被销毁；入场标记必须提升到页级（`TracksPage` 的 `homeEntered`），
  放在块内会每次滚回来都重播一次动画。
- 入场进度用一条 420ms 的 `Animatable`，三段各取子区间做 alpha 与 6dp 上移；
  进度只在 `graphicsLayer` 的 lambda 里读，逐帧只走绘制，不触发组合与测量。
- 渐层不能放进列表项里：列表横向 `contentPadding` 20dp 会把全宽渐层裁出两侧硬边。
  渐层由 `TracksPage` 画在列表背后的同尺寸 `Box` 里，高 260dp 固定、向下淡到 `surface`；
  聚合块自身不带横向留白，对齐交给列表的 `contentPadding`。
- 聚合块不新增持久化字段：续播、最近添加、常听艺人分别由 `resumePositionMs` /
  `addedAtMs` / `artistStats` 经 `core/LibraryQuery.kt` 的纯函数派生，并按
  `tracks` / `artistStats` 用 `remember` 缓存；`topListenTrackForArtist` 只在
  `artists` 与 `tracks` 变化时重算头像封面。
- 续播点判定（不足 3 秒、距结尾不足 5 秒算没有）只有 `core/LibraryQuery.kt` 一份，
  `FollowAppState.resumePointOf` 委托给它；两处阈值漂移会让「继续收看」与行菜单的
  「继续上次」互相矛盾。

# 首次进入页面的搜索与导入入口

- 搜索关键词是页内 `rememberSaveable`，不落盘；切到歌单页时清空，避免回来残留过滤条件。
- 过滤与排序结果按 `tracks` / `query` / `sort` 三键 `remember`，输入框每敲一字重建一次。
- 顶栏 `＋` 走 `openImportSheet()` 打开未提交态的面板：`ImportMusicSheet` 之前假定
  已有 `rawInput`，不补 `session.trackId == null` 分支时点开会是一片空白。
- 当前播放行的进度订阅收在 `PlaybackLine` 小组合里，`enabled` 跟随
  `LocalTabContentVisible`；订阅放在 `TrackRow` 里会让每次进度刷新重组整行。
