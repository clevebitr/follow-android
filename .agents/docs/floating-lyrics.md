# 悬浮歌词

## 综述

悬浮歌词把当前曲目的歌词画在系统桌面之上的一层窗口里，跟随本应用的播放前进，
样式与位置由用户自己调。它只服务本应用的播放：曲目、进度与歌词全部取自进程内的单例状态，
因此不需要通知使用权，也没有第二套在线取词链路。

分层与依赖方向：

```
core（纯 Kotlin）      样式模型、可见行选择、播放时钟      可单测，不碰 Android
ui（Compose）          画布与样式编辑页                 浮层与预览共用同一个画布
androidMain             窗口宿主、前台服务、权限入口      只做平台能力，不放业务规则
设置页 / App            开关、导航与样式入口
```

反向依赖是被禁止的：`core` 不认识 Compose 与 WindowManager，`ui` 不认识服务与窗口。

## 目录

| 文件 | 职责 |
| --- | --- |
| `core/FloatingLyrics.kt` | 样式、位置与开关的序列化模型，含各参数的取值范围 |
| `core/FloatingLyricsWindow.kt` | 按播放位置二分选行，给出当前行与上下文窗口 |
| `core/LyricClock.kt` | 播放时钟：上报之间外推、大偏差重新对齐、暂停冻结 |
| `data/FloatingLyricsStore.kt` | `floating-lyrics.json` 的读写，与曲库分开存 |
| `platform/FloatingLyricsHost.kt` | 权限查询、服务启停、样式刷新（expect/actual） |
| `ui/floating/FloatingLyricsCanvas.kt` | 单画布渲染：排版、逐字扫色、上下文行 |
| `ui/floating/FloatingLyricsStyleScreen.kt` | 样式页：实时预览 + MD3E 参数分组 |
| `overlay/FloatingLyricsWindowHost.kt` | 窗口参数、ComposeView 生命周期宿主、拖动与双击 |
| `overlay/FloatingLyricsService.kt` | 前台服务、通知栏开关、暂停淡出、锁屏隐藏 |

## 细节

### 数据流

```
Playback.controller.state / progress ─┐
AppState.lyrics（曲库与取词）         ├─▶ FloatingLyricsService ─▶ LyricClock
FloatingLyricsStore（样式与位置）     ─┘        │
                                               ├─▶ WindowHost.setLyrics / update / setAlpha
                                               └─▶ 通知栏（曲名、隐藏、关闭）
```

- 服务订阅 `state` 与 `progress` 的合并流，每次进度上报喂给 `LyricClock`。
- 歌词没取过时服务自己发起一次取词：离开应用换歌之后，浮层不能一直停在上一首。
- 样式改动由设置页写盘后调 `FloatingLyricsHost.refresh()`，服务重读设置并 `update` 窗口，
  不重建窗口、不重启服务。

### 窗口与手势

- `TYPE_APPLICATION_OVERLAY`、`WRAP_CONTENT`、`Gravity.TOP|START`、
  `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_NO_LIMITS`；API 30 起用 `createWindowContext` 建窗口上下文，
  并 `setFitInsetsTypes(0)` 自己按分数摆位置。
- 位置存屏幕分数而不是像素：转屏、分屏、换分辨率之后仍落在相对同一处。
- 整块窗口可拖；松手把窗口中心换算回分数写盘。双击隐藏窗口，通知栏「显示」恢复。
- 窗口内容是一个 `ComposeView`，服务里没有生命周期宿主，因此带一个最小实现
  （`LifecycleOwner` + `SavedStateRegistryOwner` + `ViewModelStoreOwner`），挂上即 RESUMED、移除即 DESTROYED。

### 时间与渲染

- 画布只有一层 Canvas，位置在绘制阶段读取：帧时钟写一个状态，且只被 `drawBehind` 读，
  因此推进位置只重画，不重组。
- 当前行按 180ms 轮询判定，只有跨行才触发一次重组；行内推进完全走绘制。
- 扫色按字符时间轴推位置（`charProgressTimes` + `charSweep`），没有词级时间轴时退回按行内比例；
  折行按视觉行分带（`sweepBands`），避免上一行尾部被横坐标裁掉。
- 排版只量当前行与上下文行（最多三行），键为「歌词 + 样式 + 可用宽度 + 当前行」。

### 样式与持久化

- 样式只存数字与色值：字号、字重、文字色、高亮色、底板不透明度与色、圆角、内边距、
  最大宽度比例、行数、对齐、暂停淡出。渲染时才换算成 sp/dp 与 `Color`。
- 默认值按「压在任意桌面背景上都读得清」调：白字、淡紫高亮、32% 深色底板。
- 设置单独存 `floating-lyrics.json`：改样式不该触发曲库落盘，也不该连带重算统计。

### 生命周期

- 播放中不透明；暂停 3 秒后淡到 30%（可关）；恢复播放立刻还原。
- 锁屏隐藏：`SCREEN_OFF` 收起、`USER_PRESENT` 恢复，服务启动时若已锁屏则直接隐藏。
  悬浮窗在 Android 26+ 画不到锁屏之上，因此不做锁屏显示。
- 前台服务类型 `specialUse`：Android 14 起必须声明类型与 `FOREGROUND_SERVICE_SPECIAL_USE` 权限。
- 应用启动时若上次开启且权限仍在，自动恢复浮层；权限被收回则保持关闭。

## 已知限制

- 只跟随本应用播放；接入其他播放器需要通知使用权与外部取词，属于下一阶段。
- 不能显示在锁屏之上（系统层级限制），锁屏时自动隐藏。
- 背景模糊、阴影、自定义字体、旋转角度尚未做，属样式功能的后续档位。
- 浮层依赖应用进程存活：进程被系统回收后浮层随之消失，重启应用会自动恢复。

## 进度与断点

已完成（代码已提交，单测覆盖核心逻辑 8 条）：

- core：样式模型与取值范围、可见行选择、播放时钟（外推 / 大偏差对齐 / 暂停冻结）。
- ui：单画布渲染（逐字扫色、上下文行、空态文案）、样式页（实时预览 + MD3E 参数分组）。
- androidMain：窗口宿主（Compose 生命周期宿主、拖动、双击隐藏、位置分数）、前台服务
  （通知栏开关、暂停淡出、锁屏隐藏、转屏重摆）。
- 设置页：悬浮歌词分组（开关 + 样式入口 + 失败原因）、日志导出到下载目录、崩溃堆栈记录。

待真机确认（当前唯一阻塞项）：

1. 浮层是否真的出现在桌面上。已修一个「窗口在、但宽 0」的隐患（宽度上限改用
   `LocalConfiguration.screenWidthDp` 并对 0 兜底）。若仍不出现，看两处：
   - 设置 → 悬浮歌词 开关下面那行（服务上报的失败原因）；
   - 设置 → 文件与日志 → 导出日志到下载目录 → `Download/follow-log.txt`，
     其中 `floating 窗口已添加：宽x高` 一行直接给出窗口尺寸，`E/floating` 给出异常。
2. 「暂无歌词 → 手动搜索」闪退。`E/crash` 会带完整堆栈。

待办（下一阶段）：

- 跟随其他播放器：需要通知使用权（空 `NotificationListenerService`）+ 外部取词。
- 样式进阶：字体族与自定义字体、阴影、旋转角度、模糊背景、预设保存与命名。
- 锁屏歌词页：Activity + `setShowWhenLocked`（浮层受系统层级限制，画不到锁屏之上）。
- 浮层内快捷操作（上一首/暂停）与点击穿透/锁定模式。
- 服务进程被回收后，应用重启时恢复浮层（目前只在应用启动时拉一次）。
