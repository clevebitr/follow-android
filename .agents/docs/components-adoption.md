# 组件系统选型与改造方案

## 综述

目标是让界面通用控件与统计页等处的「小组件」尽量使用现成实现，减少手写样板代码；
不改设计方向，不引入整套外部设计系统，配色与项目自定的视觉约定保留；歌词页不参与。

现状：Compose Multiplatform `1.13.0` 下 `material3` 实际解析为
`org.jetbrains.compose.material3:1.12.0-alpha03`。该版本的 `commonMain` 元数据把
1.5 Expressive API 标为 `internal`；升级到 `1.13.0-alpha02` 后这些 API 在 `commonMain`
可见（已编译验证）。本轮已接入 Asgard `2.2.0` 改造统计页与首页双联小组件，`minSdk` 由 26 升至 28；
曾把手绘导航改为 `ShortNavigationBar`，因官方样式不如原悬浮胶囊已回退，仅保留播放页页签的语义化改动。

## 目录

- 版本与可用 API
- 本轮结果
- 统计页等小组件
- 通用组件处理粒度
- 第三方库选型
- 后续阶段
- 风险与验收
- 不纳入本次

## 细节

### 版本与可用 API

| 状态 | API |
| --- | --- |
| 当前 `1.12.0-alpha03` 可用 | `ShortNavigationBar` / `ShortNavigationBarItem`、`VerticalDragHandle`、`ListItem`、`TooltipBox`、`SwipeToDismissBox`、`SliderState` / `rememberSliderState`、`SegmentedButton`、`PrimaryTabRow`、`ModalBottomSheet`、`MaterialTheme` |
| 当前不可用，升 `1.13.0-alpha02` 后可用 | `MaterialExpressiveTheme`、`MotionScheme`、`MaterialTheme.motionScheme`、`Typography.*Emphasized`、`Shapes.largeIncreased` 等三档、`LoadingIndicator` 系列、`MaterialShapes`、`ButtonGroup`、`ToggleButton`、`SplitButtonLayout`、`HorizontalFloatingToolbar`、`LargeFlexibleTopAppBar` / `MediumFlexibleTopAppBar`、`SegmentedListItem`、`DragHandle`、`LinearWavyProgressIndicator`、`FloatingActionButtonMenu`、`ExperimentalMaterial3ExpressiveApi` |

验证方式：在 `shared/build.gradle.kts` 临时引入 `org.jetbrains.compose.material3:material3:1.13.0-alpha02`
后，`commonMain` 中使用上表第二行 API 的探针编译通过；依赖移除后项目恢复原状。
因此后续要做 M3E 替换，先把 `material3` 升到 `1.13.0-alpha02`。

### 本轮结果

| 位置 | 改动 | 结果 |
| --- | --- | --- |
| `ui/player/PlayerScreen.kt` 的 `TabSwitcher` | `Row` 增加 `Modifier.selectableGroup()`，标签 `clickable` 改为 `selectable(selected, role = Role.Tab)` | 保留 52dp 自绘视觉，补齐页签语义 |
| `components/FloatingNavBar.kt` | 试换 `ShortNavigationBar` + `ShortNavigationBarItem` | 已回退；官方样式不如原手绘悬浮胶囊，原实现保留 |
| `ui/stats/StatsWall.kt` | TodayHero、MetricCard、WeeklyCard、ArtistCard、TrackCard、RecentCard 改用 `AsgardSectionCard`，列表行改用 `AsgardListRow`，柱状图改用 `AsgardStackedBarChart`，进度与排行条改用官方 `LinearProgressIndicator`；HeatmapCard 保留单块画布自绘（`AsgardCalendarHeatmap` 每格一个节点，语义树过重） | 统计页小组件改由现成组件承载，颜色与形状取自 `MaterialTheme` |
| `ui/library/HomeHeader.kt` | `TodayListeningTile`、`ShuffleTile` 改用 `AsgardStatCard` | 首页双联改为两张指标卡；迷你柱状图与连续天数不再显示在首页，统计页保留 |
| `shared/build.gradle.kts`、`androidApp/build.gradle.kts`、`README.md`、`gradle/libs.versions.toml` | 接入 `com.trinadhthatakula:asgard:2.2.0`，`minSdk` 26 → 28，README 改为 Android 9.0+ | 清单合并通过，debug 包可安装 |

### 统计页等小组件

手写的小组件集中在统计页与首页双联、播放页统计（目前都以 `Surface` + `Column` + 自绘图形拼装）：

| 现写位置 | 形态 | 现成候选 |
| --- | --- | --- |
| `StatsWall.TodayHero` | 今日收听主卡，含进度条 | `AsgardStatCard` 或官方 `Card` + `LinearProgressIndicator` |
| `StatsWall.MetricCard` | 图标 + 数值 + 说明的小指标卡 | `AsgardStatTile` / `AsgardStatCard` |
| `StatsWall.WeeklyCard` | 近七日柱状图 | `AsgardStackedBarChart` 或 Vico / KoalaPlot |
| `StatsWall.HeatmapCard` | 按周对齐的日历热力图 | `AsgardCalendarHeatmap` |
| `StatsWall.ArtistCard`、`TrackCard`、`RecentCard` | 排行条与列表行 | `AsgardListRow` 或官方 `ListItem` |
| `HomeHeader.TodayListeningTile`、`ShuffleTile` | 首页并排小卡 | `AsgardStatTile` |
| `InfoCard`、`MetricCell`、`MetricRow` | 通用信息卡与指标 | 保留，内部可改官方 `Card` / `ListItem` |

候选库 **Asgard**（`com.trinadhthatakula:asgard:2.2.0`，Apache-2.0，Maven Central）：
主题无关的 M3E 组件库，所有颜色、字体、形状取自宿主 `MaterialTheme`；
提供 `AsgardStatCard`、`AsgardStatTile`、`AsgardSectionCard`、`AsgardListRow`、
`AsgardCalendarHeatmap`、`AsgardLineChart`、`AsgardStackedBarChart`、`AsgardProgressRing`、
`AsgardAnimatedNumeral` 等，正好覆盖统计页需要的小组件与图表。

已接入：`commonMain` 引入 `libs.asgard` 后编译通过，其传递依赖把 `material3` 升到 `1.13.0-alpha02`；
统计页与首页双联按上表改造完成，`assembleDebug` 通过并安装到设备（`minSdk 28`）。
注意事项：Asgard 很新（2026-06 创建、单作者），升级时关注 API 变化，必要时按 Apache-2.0 拷源码自管；
`AsgardCalendarHeatmap` 按强度索引映射四档色阶、`AsgardStackedBarChart` 自带槽位与圆角参数，
与原手绘尺寸略有差别，视觉以真机核对为准；首页今日卡片不再显示迷你柱状图和连续天数。

### 通用组件处理粒度

| 处理方式 | 对象 |
| --- | --- |
| 直接使用 API | `SelectionAction`、`ListSectionButton` 两个薄别名可删，直接用官方按钮；`TabSwitcher` 语义已改 |
| 保留封装、内部换 API | `ListSectionItem` 可换 `ListItem`；`PlaybackSlider` 可换 `SliderState` 重载；`LoadingIndicator`、`FollowTopBar`、`SelectionActionBar` 待 `material3` 升至 `1.13.0-alpha02` 后换 M3E 组件 |
| 换第三方库 | `QueueList` 拖拽可换 Reorderable，行内把手配合 `VerticalDragHandle` |
| 保持现状 | `NoticeBar`（胶囊约定）、`TagBadge`（无等价小标签）、`HelpHint`（帮助面板）、`EdgeFade`（无等价 API）、`FollowSheet` / `MediaActionSheet`（已基于 `ModalBottomSheet`）、`FollowTheme` / `FollowTypography` / `FollowShapes` / `FollowMotion`（待版本升级后再换）、`FollowRadius`、`CoverArt`、`InfoCard` 等业务件、`ExpandMorph` / `CoverMorph`（性能耦合）、`WindowSize`、歌词与热力图自绘 |

### 第三方库选型

| 库 | 许可 | 用途 | 结论 |
| --- | --- | --- | --- |
| [Asgard](https://github.com/trinadhthatakula/Asgard) | Apache-2.0 | M3E 主题无关小组件与图表：StatCard、StatTile、SectionCard、CalendarHeatmap、Line/StackedBarChart | 统计页小组件首选候选；`minSdk 28`、项目很新，接入前需确认 |
| [Reorderable](https://github.com/Calvin-LL/Reorderable) | Apache-2.0 | `LazyColumn` / Grid / `Column` 拖拽排序，KMP | 后续采纳，替代队列手写拖拽 |
| [Vico](https://github.com/patrykandpatrick/vico/) | Apache-2.0 | KMP 图表，3.4.x | 图表备选 |
| [KoalaPlot](https://koalaplot.github.io/) | MIT | KMP 绘图与图表 | 图表备选，与 Vico 二选一 |
| Compose Unstyled / Composables UI | Apache-2.0 | 无样式原语与基础可访问组件，无统计小组件 | 不引入 |
| shadcn-multiplatform、Miuix、Pantrix UI、Kontour UI、m3-extended | 各自开源 | 整套设计系统或非 M3 风格组件 | 不采纳；Orbit Compose 已归档 |

### 后续阶段

1. 统计页与首页双联的真机核对；如需要可把播放页统计卡片也改用 Asgard 的 `AsgardStatCard` / `AsgardSectionCard`。
2. 当前 `material3` 已随 Asgard 升到 `1.13.0-alpha02`，后续可接入 `MaterialExpressiveTheme`、
   `MotionScheme.expressive()` 与 emphasized 排版，替换 `LoadingIndicator`、`FollowTopBar` 等仍在用旧 API 的组件。
3. 队列拖拽接 Reorderable，行内把手换 `VerticalDragHandle`。
4. 预览与文档：`ComponentsPreview.kt` 增加对照页，同步 `.agents/docs/app-architecture.md`。

每阶段结束运行 `./gradlew :androidApp:assembleDebug`；涉及逻辑改动时补跑
`./gradlew :shared:testAndroidHostTest`。

### 风险与验收

- **版本**：当前 `material3:1.12.0-alpha03` 的 commonMain 元数据不公开 M3E；
  升级到 `1.13.0-alpha02` 已实测可编译，升级后需处理 Slider 等弃用重载的告警。
- **Asgard 接入**：`minSdk` 已由 26 升到 28，Android 8.x 不再支持（README 已同步）；
  库龄短、单作者，后续升级需关注 API 变化，必要时按 Apache-2.0 拷源码自管。
- **统计页视觉**：卡片标题与图标位置、柱状图槽位、热力图色阶均由 Asgard 组件决定，
  与旧手绘版有差异，按真机预览确认。
- **视觉验收**：替换统计页小组件后与现版逐项对照；Asgard 样式由 `MaterialTheme` 决定，
  但尺寸与留白会按官方默认值变化，需要看预览与真机。
- **无障碍**：改用官方 `selectable`、`ListItem`、`Surface(onClick=)` 后不要在外层重复叠加 `clickable`。
- **验收**：`ComponentsPreview.kt`、`DesignSystemPreview.kt`；真机确认统计页、首页双联、
  播放页展开收起、底部弹层与歌词页动画不掉帧。

### 不纳入本次

- 不更换配色来源与背景方案，不改 `NoticeBar` 的胶囊条形态。
- 不引入整套外部设计系统，不做桌面小组件（AppWidget / Glance）。
- 不改动歌词页的排版、手绘与动画实现。
