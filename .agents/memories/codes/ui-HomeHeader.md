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

# 渐层头图与切换页面的状态

- 环境色场复用播放页的流体背景（`ui/theme/Backdrop.kt` 的 `AmbientBackdrop`），
  是 `LibraryScreen` 最底层一块固定高度（560dp）的绘制层，不是某个列表项：
  放在列表项里会随内容滚走、还会被列表的横向 `contentPadding` 裁出硬边；
  放在 `HorizontalPager` 内则会被分页容器裁掉，且只有曲目页有、歌单页没有。
- 顶栏是不透明的 `surface`，色场若只在顶栏下方出现，顶栏下沿就是一道硬边。
  `FollowTopBar` 的 `overAmbient = true` 让展开态背景透明、折叠后仍回到不透明
  `surface`，色场才能从页首连续淡下来。
- 色场上下沿与两侧靠 `DstIn` 遮罩淡出，遮罩与 `Offscreen` 合成策略等细节见
  `ui-Theme.md#分区页复用流体色场`；`paused` 要带上 `LocalTabContentVisible`，
  播放页盖住或切到别的分区时停掉 80ms 的相位推进。透明度动画值只在 `graphicsLayer`
  里读，不在组合期读。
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
