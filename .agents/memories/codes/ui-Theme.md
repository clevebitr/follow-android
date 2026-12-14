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

# 配色来源与背景预留

- 三套来源互斥，由 `AppearanceSettings.colorSource` 决定：
  封面取色（按封面现算）、系统取色（`dynamicDarkColorScheme`，Android 12 起）、
  预制调色板（几组 seed 常量）。系统取色在低版本返回 null，主题自动回落，不能直接崩。
- 系统取色与预制方案都是四十来个颜色的常量替换，不需要 `Dispatchers.Default`；
  只有封面取色要按封面现算，才放到后台线程。
- 外观设置单独存 `appearance.json`，不进曲库：换配色不该触发曲库落盘，也就不会连带重算统计。
- 背景抽成 `FollowBackdrop`，`BackdropStyle.Fluid` 是给「封面取色的流动模糊」预留的位置。
  现在两档都走静态模糊；接入流体版本时只改这一层，调用方与版式不动。
- 背景的两条性能约束写在 `Backdrop.kt` 里：取样必须小（480px 而不是整屏原图），
  模糊交给 `Modifier.blur` 的 RenderEffect，禁止自己写像素循环。
