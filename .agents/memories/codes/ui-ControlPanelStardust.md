# 性能约束

- 控制面板的星尘粒子背景（`ControlPanelStardust.kt`）只负责绘制，不参与任何业务状态：
  时间、响度、低频与起拍脉冲放在 `StardustMotion` 的 `mutableFloatState` 里，
  由协程按 32ms（约 30fps）推进；这些值只在 `Canvas` 的绘制 lambda 里读取，
  因此每次跳动只重绘，不重组上层控制面板。
- 暂停后最多再跑 30 拍把包络收回到 0 就停掉协程并 `settle()`，面板保持静态不耗电；
  恢复播放或页面销毁时 `LaunchedEffect` 自然重建/取消。不要改成 `withFrameNanos`
  或 `InfiniteTransition`，那会强迫每帧满刷。
- 粒子池（42 颗）与配色在 `remember` 里按封面种子预分配；逐帧只做算术与一次
  `drawCircle(brush=..., radius=1f, alpha=...)`，光晕用预生成的单位圆径向渐变画刷，
  靠 `withTransform { translate; scale(radius) }` 移到目标位置与大小——画刷尺寸恒为 1，
  ShaderBrush 缓存住唯一一个 Shader，不会逐帧重建，也不用 `Modifier.blur`、不建离屏层。
  不要用多层同心实心圆叠光晕：那只能画出硬边圆盘。
- 粒子运动来自各自的速度（纵向缓慢上升、横向漂移）与正弦摆动，越界前在边缘淡出再回卷；
  低频只按每颗粒子自己的方向与响应系数给一点位移，不要乘到全部粒子坐标上，
  否则观感是整层画布在缩放而不是星尘在漂浮。
- 颜色取自 `rememberFluidColors`（封面取色的三槽位），种子由三色 RGB 打包哈希得到：
  同一张封面布局固定，换曲换种子；封面无可用色相时回落到主题色。

# 律动数据与设置联动

- 音频侧在 `LoudnessNormalizerProcessor` 里顺路喂 `AudioRhythmAnalyzer`（约 20ms 一窗）：
  250Hz 一阶低通算低频，整体 RMS 与低/中/高频 RMS 按 dB 映射到 0..1 并做快起慢落平滑，
  低频相对慢基线抬高即触发一次起拍脉冲，发布到 `MusicRhythm` 的 `@Volatile` 快照。
  不要经 Compose 状态或 Flow 发布，50Hz 的更新会把整棵播放页拖进重组。
- 界面侧统一用 `MusicRhythmSmoother` 再平滑一次：起落时间比音频侧更长，频段经 smoothstep 曲线、
  脉冲经幂曲线压低小值；粒子公式里的频段与脉冲调制系数保持较小，避免响度跳变让粒子位移与亮度剧烈抖动。
  修改曲线时粒子和光晕会一起变化，不要只在单个界面里另写一套平滑。
- 交叉淡化时有两个处理器同时跑音频：只有当前活跃播放器才发布律动
  （`publishesRhythm` 开关），交接时旧处理器关、新处理器开，避免两路快照互相覆盖。
- 暂停、播完、服务销毁时服务调用 `MusicRhythm.silence()` 与 `resetRhythm()`；
  否则重新播放时会带着暂停前的旧响度冲一下。
- 设置项 `panelRhythmEnabled` / `panelRhythmIntensity` / `backdropRhythmEnabled` 存在 `appearance.json` 的
  `AppearanceSettings` 里，设置页「外观 → 动态效果」；任一律动开关开启时通过 `MusicRhythm.setAnalysisEnabled`
  置为 true，两者都关闭时才停止音频分析并清空快照。面板律动关闭时只跳过粒子绘制，不影响光晕律动。

# 圆角裁剪会生成软件蒙版

- 症状：播放页控制面板打开星尘后，进程里 `hwuiTask0/1` 各占约 8%，栈顶在
  `render_sw_mask` / `SkPixmap::erase`；暂停后仍存在。原因是面板外层 `Surface` 的圆角
  shape 裁剪包着每 32ms 重绘一次的星尘层，HWUI 每次都重新生成一张圆角软件蒙版。
- 处理：面板底色与描边改为 `drawWithCache` 里直接画圆角路径，星尘画布自己收边：
  先 `clipRect` 裁掉画出画布的光晕（矩形裁剪是解析裁剪，不走软件蒙版），
  再 `saveLayer`，最后用「整矩形减去圆角面板」的外部区域路径 `BlendMode.Clear` 抠掉圆角外区域；
  外部路径按画布尺寸与形状缓存。不要再把星尘放进圆角 shape 裁剪的层里。
- 别用 `DstIn` 的圆角路径做蒙版：`DstIn` 只作用于绘制几何覆盖到的像素，圆角路径之外的
  像素原样保留，四角会留下矩形溢出；要清掉外部区域必须画「外部区域」的几何并用 `Clear`/`DstOut`。


# 由无到有的渐显

- 过渡结束重新出现时不能直接满亮度弹出：进入组合后用 860ms 的 `EmphasizedEasing`
  把绘制透明度从 0 推到 1，更新节拍跟 `PlayingTickMs`（32ms）一致，只在 Canvas 绘制阶段读强度；
  不要用每帧驱动的 `Animatable` 读取，否则会把 30fps 的粒子层拉成 120fps 全量重绘。
- 只做入场渐显：页面收起/隐藏时直接卸载组合，不做退场动画。
