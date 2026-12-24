# Windows 桌面端界面（Desktop Shell）

## 综述

桌面端复用 `shared` 的 `commonMain` 业务与界面组件，新增 JVM 目标与 `:desktopApp` 入口。
界面形态为「左侧导航栏 + 中间内容区 + 底部播放条 + 可展开的右侧播放面板」，
视觉语言（种子色主题、环境色场、圆角与弹簧动效）与 Android 版保持一致。

本文只描述桌面端的结构、边界与实现取舍，通用架构见 `app-architecture.md`。

## 目录

- 模块与目标
- 分层与依赖方向
- 桌面外壳结构
- 导航与播放面板
- 快捷键与交互
- 平台实现要点
- 尚未实现

## 细节

### 模块与目标

- `shared` 新增 `jvm("desktop")` 目标，源码集为 `desktopMain`，提供全部 expect 声明的 actual（含桌面新增的二维码编码与鼠标指针）。
- `desktopApp` 是薄壳模块，只有 `Main.kt`：初始化日志与图片加载器、预读状态，然后打开主窗口并组合 `DesktopApp()`。
- 窗口与安装包使用与 Android 端相同的四条声波 logo，但桌面端改用透明背景、放大主体与樱粉 `#D97FA0` 色系（四根音波各用一档纯色，不使用渐变）；Windows 使用独立多尺寸图标集（`shared/src/desktopMain/resources/windows/follow_logo.ico` 与 `windows/icons/follow_logo_*.png`，Windows 构建与运行时窗口图标引用该集合），Linux 使用 `follow_logo.png`；深色圆角背景白色 logo 仅保留给 Android/TV。桌面应用内标题栏左上角不显示 logo。
- 桌面端与 Android 共用同一份状态单例、数据库结构与数据目录布局规则，只是根目录改为 `%APPDATA%/Follow`。

### 分层与依赖方向

- `desktopApp` 只依赖 `shared` 与 Compose Desktop 运行时，不含业务逻辑。
- `shared/commonMain` 新增 `ui/desktop/` 外壳：只使用公共 Compose API 与共享层状态，不引用 Android 或 AWT 类。
- `shared/desktopMain` 存放平台实现：SQLite、文件、网络引擎、播放器、文件对话框、取色等。
- UI 平台差异由既有 expect 处理；桌面端把 `Screen.Player` 映射为右侧面板，而不是独立全屏页。

### 桌面外壳结构

`DesktopApp` 负责主题宿主：按当前封面取色生成主题，提供 `LocalWindowSize` 与 `LocalArtworkPalette`，
并把共享层焦点（提示条、分享文本、引导页）接入 `DesktopShell`。

`DesktopShell` 的布局层次：

1. 底层铺 `AmbientBackdrop` 环境色场；
2. `Column`：上方 `Row`（左侧 `DesktopNavRail` 与右侧内容区），下方 `DesktopPlaybackBar`；
3. 内容区内再并排显示 `DesktopPlayerPanel`（展开时）与详情层 `DesktopDetailLayer`；
4. 最上层为提示条 `NoticeBar` 与弹层集合 `DesktopOverlays`。

弹层（导入、歌词搜索、匹配、编辑、偏移、歌单选择、导出、命名、艺人选择、队列、新手引导）
直接复用共享层的现有组件，队列面板在桌面端同样使用 `FollowSheet` 与 `QueueList`。

### 导航与播放面板

- `DesktopNavRail` 是竖向胶囊导航：整体为一条胶囊，内部四项各为胶囊形按钮，列出曲库、趋势、统计、设置；
  选中高亮沿用 `tabIndexOf`，歌单详情与悬浮歌词样式归入所属分区。
- 展开播放面板的入口是底部播放条的曲目信息区与右侧展开按钮；点击收起按钮或按 Esc 关闭。
- 播放面板与内容区并排成两栏；面板内部是「封面」与「歌词」两个切换视图，每次只显示一个：
  封面页展示大封面、标题、可点击的艺人、专辑与时长，歌词页展示 `AppleMusicLyrics`。
- 面板顶栏提供视图切换器、更多操作菜单（搜索并更换歌词、歌词偏移、编辑歌曲信息、匹配元数据、加入歌单）
  与收起按钮，操作集合与 Android 播放页顶栏一致。
- 面板宽度默认按窗口宽度的 42% 取值（420dp 至 760dp），左侧有 10dp 宽的拖拽手柄与边界线：
  向左拖动加宽、向右拖动收窄，悬停或拖动时边界线高亮加粗；内容区保留至少 360dp，
  松手后宽度保存到本地（`desktop_player_panel`），下次展开沿用。
- 面板背景使用 `FollowBackdrop`，跟随外观设置中的背景样式（静态档为封面模糊，流体档为封面色相驱动的流动色场）；
  配色来源的系统取色在桌面端读取 Windows 强调色（DWM `AccentColor`，缺失时退回 `ColorizationColor`）作为种子，
  读不到时返回 null 由主题回退到封面取色或预设方案。
- 内容区宽度上限取 `window.contentMaxWidth` 与 1120dp 的较小值并居中。
- 底部播放条高 112dp：左侧封面与曲目信息，中间播放控制与紧凑进度条，右侧循环、队列与面板开关。
  进度条为自绘控件（轨道 4dp、滑块 12dp），避免 Material 滑块的最小高度把进度条挤到播放条底部。
  播放条背景使用与 Android 控制面板相同的星尘粒子律动 `ControlPanelStardustBackground`，
  受外观设置中的律动开关与强度控制，形状为顶部圆角的半透明容器。
- 详情页在桌面端且内容区为 Expanded 档位时改为两栏：歌单详情、艺人详情、专辑详情左栏放头部与统计，右栏放列表。
  分栏开关通过 `LocalDesktopLayout` 下发，Android 端保持原单列布局；内容区宽度按扣除导航栏与播放面板后的实际宽度下发，
  面板展开变窄时自动回退单列，底部留白同时计入播放条高度。
- 内容区宽度由 `LocalWindowSize` 提供（窗口宽 − 导航栏 − 展开的面板与手柄），统计列数、曲库网格与详情分栏都随内容宽变化。

### 快捷键与交互

- 快捷键经 `DesktopKeyDispatcher` 由窗口的 `onKeyEvent` 统一分发：按键先交给焦点组件处理，之后才到达全局。
- 空格：播放/暂停；Esc：先触发 `PlatformBackHandler` 注册的返回（新手引导等），再逐级关闭弹层、详情、队列，
  然后收起播放面板，最后返回分区；Ctrl+1..4：切换分区（引导期间屏蔽）；Ctrl+,：打开设置。
- 桌面端 `PlatformBackHandler` 把回调注册到 `DesktopKeyDispatcher` 的返回栈，与 Android 的 `BackHandler` 语义一致。
- 队列拖动手柄与统计墙编辑态手柄在桌面端按下即可拖动（不依赖长按），触屏端保留长按路径。
- 触控专属手势在桌面端没有等价实现：播放面板是开关而非上滑；队列与统计墙拖动已在桌面端改为按下即拖。
- 指针悬停：设置列表条目、统计行、首页磁贴、专辑卡与色板等自定义可点击组件使用自绘圆角悬停底，
  悬停、焦点与按下共用同一层，Android 端保留默认涟漪；封面类条目把底色画在内容上方，避免被不透明封面挡住。
  卡片、曲库列表行与歌单行仍使用 Material 涟漪，但点击层位于圆角 Surface 裁切之内，悬停不再按矩形铺开。
- 歌词页悬停整句歌词时在文字后方显示浅色圆角底，范围为该句全部折行、译文与歌手标签的并集，
  展开的对唱副行也并入同一范围；底色不受非当前行透明度与模糊影响，点击歌词跳转的逻辑保持不变。

### 平台实现要点

- 数据库：`sqlite-jdbc`，所有访问在同一把锁内串行执行，事务支持嵌套复用外层事务。
- 文件与日志：`LocalFiles`、`AudioCacheFiles`、`StorageAdmin` 使用桌面数据目录；日志镜像写到标准错误输出。
- 网络：沿用 OkHttp 引擎与 `resolveHttpRedirect`；日志写入通过单线程队列。
- 播放：`DesktopPlayerController` 基于 JavaFX Media，控制指令与状态监听在 JavaFX 应用线程执行。
  创建播放器后必须立即调用 `play()`，否则不会开始加载、`onReady` 也不会触发；
  远程音频优先等待共享层的本地缓存完成后再播放（JavaFX Media 无法附加 Referer，哔哩哔哩直链会被拒绝），
  超时或失败才回退直链。进度按位置上报，不提供缓冲进度；响度均衡与交叉淡化暂未实现。
- 律动取样：两端共用 `MusicRhythmTracker` 与 `MusicRhythmRange`。快照包含响度、低/中/高频段能量、
  低频与高频起拍脉冲；Android 用两个一阶低通把 PCM 拆成三段，桌面端把 JavaFX 频谱的 32 个对数频带
  按 36% / 30% / 34% 分成三段，各自换算 dB 并归一化后交给共用分析器平滑与检测起拍。
  界面粒子按颜色组响应不同频段：低频驱动位移与光晕，中频驱动漂移与摆动，高频提亮闪烁。
- 取色：解码走 Coil（使用 `coil3.compose.LocalPlatformContext`），按通道高 4 位分桶并加权彩度排序，取代 Android 的 `Palette`。
- 本地音频：文件对话框多选，`jaudiotagger` 读取标签与内嵌封面，封面地址为 `file://`。
- 音频缓存：桌面端缓存文件统一带 `.m4a` 扩展名，旧版无扩展名文件在首次访问时自动改名；
  JavaFX Media 对无扩展名的分片 MP4 会报「media type not supported」。
- 音质信息：`PlaybackState.audioQuality` 携带采样率、位深、码率、编码与声道；桌面端在开始播放时
  用 `jaudiotagger` 读取本地音频头，远程直链无法读取时保持空值；播放面板封面页显示采样率与音质摘要。
- 外部能力：默认浏览器打开哔哩哔哩搜索页；分享改为写入系统剪贴板；日志导出到用户下载目录。
- 系统取色与系统栏：`systemColorScheme` 读取 Windows 强调色生成整套配色，读不到时返回 null；`systemBars` 为空实现。
- 性能采样：`PerformanceMonitor` 由入口的 `DesktopFrameTicker` 逐帧上报时间戳，每秒汇总 FPS、帧耗时、卡顿，
  内存与 CPU 取自 JVM 运行时；性能日志或叠加层关闭时停止采样，不持续请求帧。
- 悬浮歌词：`FloatingLyricsHost` 以状态驱动；入口组合 `FloatingLyricsDesktopHost` 在开启时创建置顶、无边框、透明的独立窗口，
  可拖动，样式与歌词直接读取共享层状态；关闭窗口或在设置里关闭都会停止显示。
- 退出清理：关闭窗口时调用 `DesktopShutdown`，释放已创建的播放器、停止悬浮歌词、写完网络日志并关闭数据库。

### 窗口外壳

- 主窗口为无边框窗口（`undecorated = true`），由 `DesktopTitleBar` 提供应用样式标题栏：标题、可拖拽区域、
  最小化/最大化/关闭按钮与双击最大化；拖拽通过独立线程轮询光标并直接 `SetWindowPos` 移动原生窗口。
- 最小窗口 1000×660dp；初始尺寸 1280×820dp，屏幕可用区域不足时按 92% 收缩并居中。
- Windows 11 通过 DWM 请求系统圆角与深色边框（按 `os.name` 或注册表构建号 ≥22000 判断），Windows 10 保持直角。
- 面板宽度默认按窗口宽度 42% 计算（420–760dp），左侧 10dp 拖拽手柄可调宽，宽度保存到本地。

### 尚未实现

- 桌面端不处理响度均衡与歌曲交叉淡化：设置页已注明仅 Android 生效，桌面端忽略这两个开关。
- 桌面端专属交互：列表右键菜单、Ctrl 点击多选、横向列表滚动条、文本对话框默认焦点等仍沿用触屏路径。
- 签名与发布细节：MSI 未做代码签名；DEB 的桌面运行依赖（GTK、GStreamer）未写入包依赖声明。
