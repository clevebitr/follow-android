# MusicRhythmTracker 频段划分与归一化

## 背景

`MusicRhythmSnapshot` 从三个量（响度、低频、脉冲）扩展为六个量（响度、低/中/高频段、低频起拍、高频起拍）。
Android 从 PCM 取样，桌面端从 JavaFX 频谱回调取样，两端必须使用同一套频段边界与归一化区间，
否则同一段音频在两端显示的粒子律动强弱会不一致。

## 频段划分

- 低频：约 20–250 Hz，对应鼓点与贝斯。
- 中频：约 250–2000 Hz，对应人声与主旋律。
- 高频：约 2000 Hz 以上，对应镲片与泛音。

Android 侧用两个一阶低通滤波器拆分：250 Hz 低通输出为低频；2000 Hz 低通减去低频为中频；
原始信号减去 2000 Hz 低通为高频。窗口约 20ms，各段求均方根后转 dB。

桌面端 JavaFX `AudioSpectrumListener` 的频带按对数频率均分（20 Hz–20 kHz），
32 个频带按比例切分：前 36% 为低频，接着 30% 为中频，其余为高频。
每段先把 dB 转为线性功率求平均，再转回 dB，避免对数域平均低估能量。

## 归一化区间

区间定义在 `MusicRhythmRange`：响度 -45..-6 dB、低频 -42..-4 dB、中频 -45..-8 dB、高频 -50..-10 dB。
平台实现只做「dB → 归一化」与频段拆分，平滑、慢基线、起拍阈值与衰减全部在 `MusicRhythmTracker` 内统一完成。

## 界面侧

- `MusicRhythmSmoother`（`core/MusicRhythm.kt`）是粒子与光晕共用的第二层平滑：
  更慢的起落时间、频段 smoothstep、脉冲幂曲线，单帧响应受限；新增频段时同步修改该类的字段与 `isSettled`。
- `ControlPanelStardust` 的粒子按颜色组响应不同频段：主色粒子跟随低频（位移与光晕），
  辅色粒子跟随中频（漂移与摆动速度），基色粒子跟随高频（闪烁速度与高频起拍脉冲）。
- 动态背景光晕（`Backdrop.kt` 的 `FluidField`）用同一平滑器驱动三团柔光的半径与透明度，
  与漂移共用 80ms 节拍，只在 `backdropRhythmEnabled` 开启时更新。

## 涉及文件

- `shared/src/commonMain/kotlin/dev/follow/music/core/MusicRhythmTracker.kt`
- `shared/src/commonMain/kotlin/dev/follow/music/core/MusicRhythm.kt`
- `shared/src/androidMain/kotlin/dev/follow/music/playback/AudioRhythmAnalyzer.kt`
- `shared/src/desktopMain/kotlin/dev/follow/music/player/DesktopPlayerController.kt`
- `shared/src/commonMain/kotlin/dev/follow/music/ui/player/ControlPanelStardust.kt`
