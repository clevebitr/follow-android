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
