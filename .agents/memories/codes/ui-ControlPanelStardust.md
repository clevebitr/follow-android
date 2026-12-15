# 性能约束

- 控制面板的星尘粒子背景（`ControlPanelStardust.kt`）只负责绘制，不参与任何业务状态：
  时间、响度、低频与起拍脉冲放在 `StardustMotion` 的 `mutableFloatState` 里，
  由协程按 32ms（约 30fps）推进；这些值只在 `Canvas` 的绘制 lambda 里读取，
  因此每次跳动只重绘，不重组上层控制面板。
- 暂停后只再跑最多 12 拍把包络收回到 0 就停掉协程并 `settle()`，面板保持静态不耗电；
  恢复播放或页面销毁时 `LaunchedEffect` 自然重建/取消。不要改成 `withFrameNanos`
  或 `InfiniteTransition`，那会强迫每帧满刷。
- 粒子池（42 颗）与配色在 `remember` 里按封面种子预分配；逐帧只做算术与三次
  `drawCircle`（外晕、内晕、亮核），不用 `Modifier.blur`、不建离屏层、不生成位图，
  全部走 Compose Canvas 的 Skia GPU 硬件加速路径。
- 颜色取自 `rememberFluidColors`（封面取色的三槽位），种子由三色 RGB 打包哈希得到：
  同一张封面布局固定，换曲换种子；封面无可用色相时回落到主题色。

# 律动数据与设置联动

- 音频侧在 `LoudnessNormalizerProcessor` 里顺路喂 `AudioRhythmAnalyzer`（约 20ms 一窗）：
  140Hz 一阶低通算低频，整体 RMS 与低频 RMS 按 dB 映射到 0..1 并做快起慢落平滑，
  低频相对慢基线抬高即触发一次起拍脉冲，发布到 `MusicRhythm` 的 `@Volatile` 快照。
  不要经 Compose 状态或 Flow 发布，50Hz 的更新会把整棵播放页拖进重组。
- 交叉淡化时有两个处理器同时跑音频：只有当前活跃播放器才发布律动
  （`publishesRhythm` 开关），交接时旧处理器关、新处理器开，避免两路快照互相覆盖。
- 暂停、播完、服务销毁时服务调用 `MusicRhythm.silence()` 与 `resetRhythm()`；
  否则重新播放时会带着暂停前的旧响度冲一下。
- 设置项 `panelRhythmEnabled` / `panelRhythmIntensity` 存在 `appearance.json` 的
  `AppearanceSettings` 里，设置页「外观」分组最下方；关掉时界面不绘制背景，
  同时 `FollowAppState` 把 `MusicRhythm.enabled` 置 false，处理器跳过整段分析。
