# 动态配色不要在组合期生成

- `rememberDynamicColorScheme` 是同步的：换一个种子色就要重算四十来个颜色。
  换曲时封面种子色一变，它正好卡在播放页入场动画的那几帧里，观感就是掉帧。
- 因此首屏用默认色记住一份，之后每次种子变化交给 `produceState` 在
  `Dispatchers.Default` 上算，算完再替换整套配色；配色晚一两帧到达看不出来，
  但主线程不再被一次调色板生成卡住。
- 封面取色同理：`Palette.from(bitmap).generate()` 要遍历整张位图，
  必须 `withContext(Dispatchers.Default)`，不能留在组合用的主线程上。
- 替代方案是把配色做成过渡动画，但那会把「一次重算」变成「每帧重算」，
  反而更糟，所以这里只做线程切换，不做颜色插值。

# 封面取色只跑一次

- 配色种子与流体背景都要封面颜色。两条路径各解一次图，等于每换一首歌解码两次、
  遍历两遍像素，且两边的缓存键还不同，第二次解码不会命中第一次的结果。
- 因此取色收敛为一个入口 `rememberArtworkPalette`：一次解码、一次 `Palette.generate()`，
  同时返回种子色与背景色相，再由 `App` 用 `LocalArtworkPalette` 下发。
- 解码边长压到 320px。`Palette` 内部本来就会把位图缩到 112 见方再统计，
  解大图只是白付采样时间；种子色在 480px 与 320px 下的差异无法用肉眼分辨。
- 用 `compositionLocalOf` 而不是 `staticCompositionLocalOf`：前者只让读取方重组，
  后者会让整个主题子树跟着换曲重组。

# 封面取色为何总落在回落色

- 症状：换什么歌背景都跟主题同色，颜色从不跟着封面变。原因是拿到的位图是
  `Bitmap.Config.HARDWARE`。coil 在 Android 8 以上的默认配置就是 HARDWARE，
  hardware 位图不支持 `getPixels` 与 `createScaledBitmap`，调色板一进去就抛异常。
- 抛出的异常又被 `runCatching` 吃掉，于是「取色失败」和「封面没有可用色相」
  走同一条回落路径，界面上看不出区别。种子色也一样——主题从封面取色一直是哑的。
- 处理：解码请求显式 `.bitmapConfig(Bitmap.Config.ARGB_8888)`，取到后再判一次
  `config == HARDWARE` 并 `copy(ARGB_8888, false)`（内存缓存可能把别的请求的位图交回来）。
  失败与结果都写进 `AppLog`，标签 `artwork`，下次这种哑失败能直接从日志里看到。

# 流体色场为何要校色

- 封面上的 swatch 明度跨度很大：高光与浅色封面取出来的颜色饱和度很低，
  直接铺满屏幕会发白；深色 swatch 又容易被遮罩吃掉。
- 所以 `refineFluidColor` 统一抬高饱和度下限到 0.45、把明度夹进 0.32～0.58，
  色相保持不变。色相是「背景认得出是哪张封面」的唯一依据，不能动。
- swatch 之间还要拉开距离：通道距离小于 60 的两个色铺到屏幕上会糊成一团，
  因此按「主色、次色、基底色」的顺序挑，选满三个就停。
- 挑不满三个时按已有色相派生（次色向白、基底色向黑），不借用主题色。
  派生色不再过一遍夹取，否则会被拉回同一个明度，三个槽位又变成一块色。
  主题色可能来自系统壁纸或预制方案，混进去背景就和当前封面无关了。
- 只有封面一色都挑不出来时才整组回落到主题色，这条路同时兜住了「没有封面」与「取色失败」。

# 明暗模式与配色来源

- 明暗三档互斥，由 `AppearanceSettings.themeMode` 决定：跟随系统读 `isSystemInDarkTheme()`，
  浅色与深色是显式指定。解析只在 `FollowTheme` 里做一次，结果通过 `LocalIsDarkTheme`
  下发；页面需要按明暗选遮罩时读 `currentIsDarkTheme`，不再自己读系统开关。
- 动态配色与系统取色都吃解析后的明暗：`dynamicColorScheme(isDark = dark)`、
  `systemColorScheme(dark)` 在 Android 12 起取 `dynamicLightColorScheme` 或
  `dynamicDarkColorScheme`。`produceState` 的键要带上 `dark`，否则切明暗后配色不重算。
- 系统栏与窗口底色由 `systemBars(isDark, background)` 同步给平台：显式指定浅色时
  系统深色开关可能仍是深色，交给系统默认判断会让状态栏图标与背景同色。
- 浅色档不改光斑与封面的取色算法，只加厚遮罩：静态档 0.72→0.94、流体档 0.60→0.92，
  并把流体底层色场压淡；否则按深色观感调的背景托不住深色文字。
- 播放页前景色统一走 `playerForeground(alpha)`（即 `onSurface.copy`），
  不再写死白色；播放键取 `onSurface` 底、`surface` 图标，深浅两档都成立。

# 配色来源与背景

- 三套来源互斥，由 `AppearanceSettings.colorSource` 决定：
  封面取色（按封面现算）、系统取色（`dynamicDarkColorScheme`/`dynamicLightColorScheme`，Android 12 起）、
  预制调色板（几组 seed 常量）。系统取色在低版本返回 null，主题自动回落，不能直接崩。
- 系统取色与预制方案都是四十来个颜色的常量替换，不需要 `Dispatchers.Default`；
  只有封面取色要按封面现算，才放到后台线程。
- 外观设置单独存 `appearance.json`，不进曲库：换配色不该触发曲库落盘，也就不会连带重算统计。
- 背景抽成 `FollowBackdrop`，两档实现不同：
  静态是「模糊封面 + 厚遮罩」；流体是「封面色相驱动的三团柔光 + 薄遮罩」。
- 流体档刻意不看 `colorSource`：背景是「这首歌」的表达，主题是「这台设备」的表达，
  两者允许不同族。想统一观感应改配色来源，而不是让背景去迁就主题。
- 静态档仍走 `Modifier.blur` 的 RenderEffect，取样压到 480px，禁止自己写像素循环。

# 流体背景的三条约束

- 模糊层必须保持静止。给带 `Modifier.blur` 的图层做缩放或位移，会让 RenderEffect 每帧重新求值，
  1440×3216 的模糊一帧就要二十几毫秒；流动感交给光斑。
- 光斑用径向渐变自己画柔边，不套 `Modifier.blur`；渐变渲染一次进图层，之后每帧只改绘制参数，
  成本接近贴一张图。
- 驱动量不能用 `InfiniteTransition`：它每帧推进状态，等于强迫整帧重绘（实测空闲帧中位数 25ms）。
  改成 80 毫秒一跳的协程后，每秒只重绘十几次，中位数回落到 16ms 一档。
- 换曲的颜色过渡也挂在这条 80 毫秒的时间线上（720 毫秒走完，约九跳）。
  若改用 `animateColorAsState`，换曲后会有整段满帧重绘，等于把刚省下的开销又还回去。
- 遮罩要按模式分开：静态版需要厚遮罩压住模糊封面的细节，流体版必须薄
  （0.18→0.82），否则光斑会被整片抹平，看起来还是「只是一张模糊封面」。


# 静态模糊背景与换曲换色时机

- 静态档整屏 `Modifier.blur(56dp)` 的 RenderEffect 实测一帧要 14–16ms GPU（120Hz 预算 8.3ms），
  展开期间每帧重合成直接掉帧。现在模糊层按半分辨率布局（`fillMaxSize(0.5f)`）再用
  `graphicsLayer` 以左上角为原点放大 2 倍，模糊半径折半；渲染像素量只有原来的四分之一，
  观感一致。注意缩放的是带 RenderEffect 的图层本身，不要给它再加位移动画。
- 换曲后 `dynamicColorScheme` 虽在后台线程算，但把新配色套到 `MaterialTheme` 会让全应用
  （常驻的四个分区 + 播放页）一起重组；实测 debug 包一次近百毫秒、release 也有三十多毫秒。
  因此 `AppThemeHost` 把封面取色延后到播放页过渡收尾且静置 400ms 后再应用（`appliedUrl`），
  避免正好压在展开动画或切歌淡入淡出上；等待标志取 `!playerTransitionActive && (!keepPlayer || chromeProgress >= 0.999f)`。
  不能直接复用 `playerChromeSettled`：播放页从未打开或已收起时 `chromeProgress` 停在 0，
  在列表里切歌会让配色永远等不到更新。
- 等待标志必须包含播放页打开但覆盖层还没建起来的阶段（冷启动先准备播放页与胶囊入场时
  `keepPlayer` 可能为 false）：早期按 `(!keepPlayer || chromeProgress >= 0.999f)` 判静置，
  会在入场动画中途就套用新配色，一次换色重组把整段动画吃掉；现在以
  `state.screen !is Screen.Player || (keepPlayer && chromeProgress >= 0.999f)` 为准。
- 注意配色不能推迟到播放页关闭后再更新：用户会看到封面/背景已经变色而主题色不跟随，
  表现为「取色坏了」；只能延迟到展开动画结束之后。

# 光晕律动

- 动态流体背景与整窗环境色场的光晕共用 `FluidField.advanceRhythm` 与 `MusicRhythmSmoother`：
  三团柔光分别跟随低、中、高频，半径与透明度只做小幅调制，不做位置抖动，
  并与相位、换色共用 `DriftTickMs`（80ms）节拍，不额外启动重绘。
- 光晕律动由外观设置 `backdropRhythmEnabled` 单独开关，默认关闭；开关关闭时律动回落到零后停止写入状态，
  面板律动关闭也不影响它，两者都关闭才把 `MusicRhythm.enabled` 置 false 停止音频分析。
- 画刷改为不带透明度的径向渐变，透明度量每帧通过 `drawCircle(alpha = ...)` 传入：
  静止时 alpha 仍为原 `FluidBlobSpec.alpha`，律动时只在原值上小幅叠加，不重建 Shader。

# 整窗环境色场与滚动衔接

- 环境色场（`AmbientBackdrop`）是应用级背景：画在 `App.kt` 根容器的第一个子层，
  宽度铺满整窗、高度取屏高的 62%，切分区不重放。它与播放页的流体背景共用同一套
  `FluidField`、三团柔光、底层过渡与遮罩，绘制体抽在 `drawFluidField` 里；
  改动色场观感时两处一起变，不要为分区页另写一份相似实现。
- 环境色场不能直接复用播放页的底色与遮罩：那版底色在 45% 处落回 `surface`、
  遮罩也在 0.45 / 0.8 换段，再叠上峰值遮罩的折点，裁成画面上部一条后几处折点叠齐，
  会在中段显出一道横向色带。环境色场改用 `ambientBaseBrush`（整段单向 base → accent）
  与 `ambientScrimBrush`（两段线性），遮罩只做上满下透明的单调淡出，不设中段峰值。
- 色场按半分辨率绘制（`fillMaxSize(0.5f)` + `graphicsLayer` 放大两倍）再合成：
  柔和的渐变放大后看不出差别，每跳填充量降到四分之一。实测整窗色场全分辨率时
  GPU 50 分位 8ms、99 分位 17ms、8 秒 10 帧 jank；半分辨率后回到 4ms / 12ms / 0 jank。
- 暂停有三个来源：滚动中（根容器挂 `NestedScrollConnection`，把信号丢进容量 1 的
  合并流，`collectLatest` 延迟 260ms 复位，不在滚动帧上写 Compose 状态）、
  详情页盖住、以及当前不是四个分区之一（含播放页，播放页有自己的整屏背景）。
  三者任一成立就跳过 80ms 的相位推进。滚动时不停会让滚动帧和色场重绘抢 GPU。
- 顶栏底色恒为透明（`FollowTopBar`）：分区内容不铺到顶栏下面，顶栏只负责在色场
  之上呈现标题与动作。只要折叠态还画不透明 `surface`，它下沿就会把色场切出一道硬边。
- 内容滚到视口顶边会被直接裁断，在色场上很明显；各分区滚动容器挂
  `Modifier.topEdgeFade()`（`ui/components/EdgeFade.kt`）把上沿 16dp 按 `DstIn`
  遮罩淡出。`DstIn` 同样要 `CompositingStrategy.Offscreen`，否则会把同层之后的界面
  当作遮罩对象。滚动容器的上 `contentPadding` 不得小于渐隐高度，否则静止时首项被压暗。
- 滚动帧耗时（debug 包、折叠屏展开态）：加载内容后 8 秒 814 帧、jank 8.7%，
  与去掉渐隐层时基本持平（8.8%）；纯详情页基线 3.6%，差值来自分区页自身内容。
  静置 8 秒 99 帧（≈12.4fps）、jank 0、帧耗时 50 分位 8ms、99 分位 12ms、GPU 4ms。

# 封面配色的本地缓存

- 冷启动取色要等封面解码与 Palette 分析完成，实测约 1 秒；若此时正逢展开或滑动切页收尾，
  套用新配色会让常驻分区与播放页整棵重组，出现接近两百毫秒的卡顿。
- `ArtworkPaletteCache` 把最近一次取色结果（封面地址、种子色、三个色相）保存到
  `files/follow/artwork-palette.json`，随 `StartupPreload` 预读进内存；
  `rememberArtworkPalette` 在组合期同步命中缓存，后台取色结果与缓存一致时不再写状态。
- 只有存在可用色相时才写缓存，解码失败得到的回落配色不入文件。
- 没有播放中的曲目时，主题封面取首页主卡（继续收听或最近添加）的曲目封面，
  使冷启动首帧就使用与主卡一致的配色；点开这首曲目时封面地址不变，不会再触发换色重组。
- 异步取色与缓存不一致、或切换曲目时，仍由 `AppThemeHost` 等界面稳定后再套用。
