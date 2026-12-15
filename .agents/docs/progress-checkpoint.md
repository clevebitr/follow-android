# 进度断点

## 综述

本文记录性能调优轮次的开发断点：已完成的部分、验证数据、已知问题与下一步候选。
用于换一台机器或隔天继续时恢复上下文，不必回溯会话记录。

断点位置：`main` 分支，工作区有未提交改动；目标是把最新版编译到真机并做全场景性能调优
（歌词页、启动与曲库、播放页/悬浮歌词、后台播放与内存）。
已完成歌词页首批优化与粒子圆角修复；悬浮歌词、音频处理与启动复测尚未开始。

## 目录

- 已完成
- 测量方式与数据
- 工作区改动
- 关键约束
- 已知问题
- 下一步候选
- 环境备忘

## 细节

### 已完成

| 模块 | 改动 |
| --- | --- |
| `ui/player/PlayerScreen.kt` | 控制面板不再用 `Surface` 的圆角 shape 裁剪，改为 `drawWithCache` 自绘圆角底色与描边，星尘传 `maskShape` |
| `ui/player/ControlPanelStardust.kt` | 画布先 `clipRect` 裁掉溢出光晕，再 `saveLayer`，用「整矩形减圆角面板」的外部路径 `BlendMode.Clear` 抠圆角；外部路径按尺寸缓存 |
| `ui/lyrics/SmoothPosition.kt` | 外推状态写入封顶 60fps（120Hz 屏隔帧写） |
| `ui/lyrics/AppleMusicLyrics.kt` | 没有词级时间表的行不读时间状态，不再逐帧失效重画 |
| `ui/theme/Backdrop.kt` | 流体背景加 `graphicsLayer` 缓存，渐变刷移到 `drawWithCache` 预生成；遮罩并入流体层，静态档遮罩单独成层 |
| `ui/library/LibraryScreen.kt` | `PlayingBars` 改为绘制阶段 30fps 的 Canvas 动画，不再逐帧 relayout；按可见性启停 |
| `ui/components/BottomBars.kt`、`App.kt` | 新增 `LocalTabContentVisible`：分区被播放页盖住或不在当前页时为 false |
| `ui/components/PlaybackProgress.kt` | 迷你播放条进度在分区不可见时停止订阅，避免圆角层持续重绘 |

### 测量方式与数据

测量环境：OnePlus NE2210（Android 16 / SDK 36），1440×3216 120Hz；曲库已有 4 首曲目与缓存歌词，
固定从曲库点曲目进播放页播放《夜に駆ける》（有 yrc 逐字歌词）。APK 为 release（未混淆）
用本机 debug keystore 重签名，安装后 `cmd package compile -m speed -f dev.follow.music` AOT。

| 指标 | 基线（改动前） | 当前 |
| --- | --- | --- |
| 播放页歌词进程 CPU | 约 109–114% | 约 62–66% |
| 线程分布 | 主线程 28% / RenderThread 43% / hwuiTask 16% | 主线程 35% / RenderThread 45% / 音频约 10% |
| 帧率 | 120fps | 约 80fps |
| gfxinfo 第 50 帧耗时 | 21ms | 17ms |
| gfxinfo GPU 第 50 | 10ms | 9ms |
| gfxinfo Janky / Slow UI / deadline missed | 0 / 0 / 0 | 13–25% / 约 10 次每秒 / 同步 |
| 暂停播放页进程 CPU | 约 4.5% | 待复测 |
| 冷启动（release AOT） | 约 440ms（debug 约 1.6s） | 待复测 |

定位记录：
- hwuiTask 的软件蒙版（`render_sw_mask` / `SkPixmap::erase`）来自控制面板 `Surface` 圆角 shape 裁剪包着 30fps 重绘的星尘层；改为自绘圆角并去掉形状裁剪后该线程归零。
- 星尘粒子溢出圆角的原因：`DstIn` 只作用于绘制几何覆盖的像素，用圆角路径做 `DstIn` 抠不掉路径外的像素；改为外部区域路径 + `Clear` 后四角已对齐页面背景（抽像素对比过）。
- 已排除：星尘 `saveLayer`、流体背景层缓存不是 janky 上升的原因；暂时最大嫌疑是 `SmoothPosition` 60fps 封顶让帧产出节奏与 120Hz vsync 不齐，需真机体感确认后再定去留。

### 工作区改动

未提交改动共 9 个文件（`androidApp/` 与 `shared/` 源码，见 `git status`）。`AndroidManifest.xml`
里为 simpleperf 临时加过的 `<profileable android:shell="true" />` 已还原；设备上已装的 APK 仍带该标记，
如继续用 simpleperf 可直接采样，重新构建前需再次临时加入。

### 关键约束

- 圆角裁剪包着高频重绘内容会触发 HWUI 软件蒙版；高频层的圆角应走「矩形裁剪 + 离屏层 + Clear 外部路径」。
- `DstIn` 不能用来抠掉路径之外的区域，只能覆盖已绘制几何。
- `PlayingBars` 之类可见性驱动的动画读取 `LocalTabContentVisible`，不可见时停帧循环；不要再用 `rememberInfiniteTransition` + 每帧改尺寸。
- 流体背景是整屏大面积渐变，必须成层缓存；渐变刷放 `drawWithCache` 预生成，逐跳只改位移。
- 控制面板底色与星尘的圆角区域必须一致；面板底色仍画圆角路径，不要恢复 shape 裁剪。

### 已知问题

- gfxinfo janky 计数与「Slow UI」相对基线有回归（见上表），需在真机确认是否体感卡顿，再决定保留或回退 60fps 封顶。
- 内存文档待补：`ui-ControlPanelStardust.md` 的「圆角裁剪会生成软件蒙版」小节已写入；
  `ui-AppleMusicLyrics.md`（60fps 封顶与无词级时间不读时间）、`ui-Theme.md`（流体成层与画刷缓存）、
  `ui-App.md`（`LocalTabContentVisible`）、`ui-PlayerScreen.md`（控制面板自绘）仍需补。
- 悬浮歌词未测未改：`FloatingLyricsCanvas` 每帧 `withFrameNanos` 写 `frameMs`，暂停/静止也重绘；
  `drawBehind` 里 `clipPath(panelPath)` 与 `clipPath(mask)` 会走软件蒙版；行切换每 100ms 轮询。
- 音频路径未改：`LoudnessNormalizerProcessor.queueInput` 每块分配 `ProcessorConfig`/`BlockStats`/`StatsSnapshot`
  并多次 `synchronized`；逐样本 `ByteBuffer.getShort(index)` 读写；均衡与律动分析各扫一遍 PCM。
- 启动与曲库未复测：`MainShell` 的 `HorizontalPager(beyondViewportPageCount = tabs.lastIndex)` 会组合全部 4 个分区，
  启动与首屏成本未量化；曲库滚动与内存（`dumpsys meminfo`）未测。
- 工作区未提交，尚未跑最终 `./gradlew :shared:testAndroidHostTest`。

### 下一步候选

1. 解决 janky 回归：真机看播放页体感；若确认是 60fps 封顶引起，要么回退封顶改为优化逐帧绘制成本，
   要么保留并确认只是系统统计口径；再补一次精简复测。
2. 悬浮歌词：开启悬浮窗测 CPU → 帧循环降频/空闲不刷、去 `clipPath` 软件蒙版、播放时再轮询行。
3. 音频处理：`LoudnessNormalizerProcessor` 与 `AudioRhythmAnalyzer` 合并扫描、去分配与锁、顺序读取 ByteBuffer；
   改完跑单元测试。
4. 启动与曲库：release 冷启动分段、曲库滚动 gfxinfo、内存；必要时减少非当前分区组合成本。
5. 收尾：补上述 memories 小节与代码指针；全量单测；按 conventional commits 拆分提交（如需要）。

### 环境备忘

- JDK：`JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot`；SDK：`F:\runtime\android-sdk`（`local.properties` 已设）。
- 设备：`adb -s e3be9d51`；Git Bash 下带 `/sdcard` 等路径的命令要加 `MSYS_NO_PATHCONV=1`。
- release 重签名：`$ANDROID_HOME/build-tools/36.0.0/apksigner.bat sign --ks ~/.android/debug.keystore --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey`，与设备上的 debug 签名一致，`adb install -r` 可保留曲库与缓存。
- 临时脚本在 `C:\Users\xiaol\AppData\Local\Temp\`：`bi.sh`（release 构建/签名/安装/AOT 编译）、`measure2.sh`（打开播放页、top、3 段 gfxinfo、simpleperf）。
- 截图与裁剪可用 PowerShell `System.Drawing`；`python` 不可用。
- 测量前先 `input keyevent 224` 唤醒并 `svc power stayon true`；`simpleperf record --app dev.follow.music -f 500 --duration 5` 需 profileable 或 debuggable。
