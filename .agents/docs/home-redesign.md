# 曲库首页改版

## 综述

首页即曲库分区的曲目页（`ui/library/LibraryScreen.kt`）。现状结构为：折叠大标题、曲库/歌单两枚 chip、
折叠导入条、曲库标题行、52dp 封面平铺列表，底部为悬浮胶囊与胶囊导航。主要问题：

1. 首屏第一个视觉重心是导入条，内容退居其后。
2. 全页只有一种节奏：20dp 边距、8dp 间距、等宽等高行，缺少体块对比。
3. 首页没有色彩：背景能力只在播放页启用（`FollowBackdrop`），首页为纯 `surface`。
4. 缺少检索与排序，也没有「继续收听」「常听艺人」这类聚合入口。
5. 空库时空状态提示与已展开的导入面板内容重复。

改版目标与边界：

- 只改造曲库页头部与曲目列表，不新增分区，导航栏仍为四项；聚合内容随列表滚走，
  沿用「分区里不再套分区」的既有约定。
- 不改变分层：纯函数在 `core`，持久化在 `data`，界面在 `ui`；不引入第三方组件与新图片资源。
- 新增状态只有排序方式与搜索关键词；其余聚合内容全部由既有字段派生
  （`addedAtMs`、`resumePositionMs`、`lastPlayedAtMs`、`artistStats`、`stats`）。

## 目录

| 文件 | 改动 |
| --- | --- |
| `core/LibraryQuery.kt`（新增） | 排序枚举、关键词过滤与排序的纯函数 |
| `data/LibraryStore.kt` | `LibraryState` 增加 `librarySort` 字段 |
| `ui/state/FollowAppState.kt` | 排序状态、导入面板空态入口；续播点判定委托给 core |
| `ui/library/HomeHeader.kt`（新增） | 继续收听卡、最近添加与常听艺人横排 |
| `ui/library/LibraryScreen.kt` | 页头重组、渐层背景、搜索入口、排序菜单、导入入口归位、空库引导 |
| `ui/library/ImportMusicSheet.kt` | 补未提交时的输入分支，承接原页面内导入面板 |
| `androidHostTest/.../LibraryQueryTest.kt`（新增） | 过滤与排序的单元测试 |

## 细节

### 信息层级

```
┌────────────────────────────────────┐
│ Follow                     🔍  ＋  │  LargeTopAppBar：搜索与导入
├────────────────────────────────────┤
│ ░░ 渐层头图（封面取色，向下淡出） ░░ │
│  继续收听                           │
│  ┌──────────────────────────────┐  │
│  │ 大封面 │ 曲名 / 艺人          │  │  无续播点时整块不出现
│  │        │ ▬▬▬▬▬▬ 01:12  续播  │  │
│  └──────────────────────────────┘  │
│  最近添加   [方][方][方][方] →      │  addedAtMs 倒序取前 10
│  常听艺人   (圆)(圆)(圆)(圆) →      │  artistStats 前 10
├────────────────────────────────────┤
│ 曲库 128 首 · 8.4 小时        ⇅ 排序 │
│ [曲目] [歌单]                       │  chip 下移到聚合块之下
│ ┌────────────────────────────────┐ │
│ │ 行（紧凑）                      │ │
└────────────────────────────────────┘
```

- 两枚 chip 移到聚合头部之下、列表之上，避免顶部出现两套导航。
- 顶栏两个动作：搜索、导入；歌单页仍为新建与更多菜单。

### 聚合头部

- 渐层：`LocalArtworkPalette` 已在 `App.kt` 全局提供，取 `rememberFluidColors` 中已校色的主色，
  在列表背后铺一层高 260dp、向下淡出到 `surface` 的纵向渐变；不使用整页流体背景，
  也不放进列表项里（列表横向 contentPadding 会把全宽渐层裁出硬边）。
  无封面时退回 `DefaultSeedColor` 的同族低饱和色。
- 继续收听：取 `resumePositionMs > 0` 且 `lastPlayedAtMs` 最近的一首，卡片含封面、曲名、续播点与进度，
  点击调用既有 `resumeFrom`。
- 最近添加：`addedAtMs` 倒序前 10，横向滚动，点击直接播放；格子不整体裁圆角，避免下方文字被裁断。
- 常听艺人：`artistStats` 前 10，圆形头像取该艺人最常听曲目（`topListenTrackForArtist`）的封面，
  点击进入既有 `openArtist`。
- 曲库为空时聚合块整块不渲染，由空库引导占据首屏；派生列表以 `remember` 缓存，组合期不做遍历。
- 列表与网格共用同一个懒网格与同一份滚动状态，切换排列只改列数，不跳回顶部。

### 可用性补齐

- 搜索：顶栏放大镜在 chip 上方展开输入框，实时过滤标题、艺人、专辑，保留列表与网格两种视图；
  关键词非空时隐藏聚合块只留结果，清空后恢复。关键词不落盘，切到歌单页时清空。
- 排序：`LibraryHeader` 右端放图标按钮加下拉菜单，四项为最近添加、名称、艺人、时长；
  默认最近添加，选择写入 `librarySort` 随曲库落盘，WebDAV 同步自然覆盖该字段。
- 导入入口：曲库非空时页面内不再出现折叠导入条，改由顶栏 `＋` 打开底部面板；
  面板需补「未提交」分支（输入框、粘贴与导入本地歌曲按钮，从 `ImportPanel` 迁入并共用）。
  曲库为空时保留页面内引导，与 `EmptyLibraryHint` 合并为三步说明加两个大按钮。
- 批量任务横条与多选逻辑不动。

### 视觉层次

- 体块对比：聚合区用 `FollowRadius.extraLarge` 卡片与 `surfaceContainerLow/High` 分层，
  列表行保持紧凑且行间距由 8dp 收到 6dp。
- 当前播放行：底色由 `secondaryContainer` 改为 `primaryContainer`，已播放部分用强调色填充行背景，
  封面由 52dp 增至 56dp，右侧时长让位给 `PlayingBars`。
- 大字标度：`LibraryHeader` 的曲目数与累计时长用 `FollowTypeEmphasized.headlineSmall`，
  次信息用 `labelMedium`；首页此前未使用 display/headline 档，此为 M3E 的主要辨识特征。
- 空状态：说明文字并入引导卡片，`GraphicEq` 缩小为卡片内图标。

### 动效与性能

- 聚合块的进入只做一次错落淡入，延迟不超过 90ms，只动 `alpha` 与 `translationY`，不做整屏缩放。
- 聚合块仅在曲库或统计变化时重新派生；排序与搜索视为列表重建，只保留 `animateItem` 的行位移，
  不叠加其他转场，避免整屏重排。
- 面板与引导的展开沿用 `animateContentSize`；所有动画只用 `FollowMotion` 既有弹簧与时长，
  不新增缓动曲线。
- 聚合块位于懒网格的首项，随列表滚出视野，不常驻绘制；渐层是固定绘制层，透明度只在绘制阶段读。

### 数据结构与接口

- `enum class LibrarySort { Recent, Title, Artist, Duration }`，默认 `Recent`。
- `filterTracks(tracks, query)` 与 `sortTracks(tracks, sort)` 放在 `core/LibraryQuery.kt`，
  纯函数、可单测；关键词匹配沿用 `artistKey` 的空白归一规则，大小写不敏感。
- `LibraryState.librarySort` 为 `@Serializable` 枚举字段，缺省由老数据反序列化时取默认值。

### 分期

1. 可用性：排序字段与纯函数、排序菜单、搜索过滤、导入入口归位、空库引导合并。
2. 视觉层次：当前播放行、大字标度、间距与卡片层级。
3. 聚合头部：渐层、继续收听、最近添加、常听艺人。

一期无视觉依赖，可先行合入；二、三期各自独立，互不阻塞。
