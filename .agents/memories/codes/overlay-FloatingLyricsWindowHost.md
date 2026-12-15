# 悬浮窗口的几条硬约束

- 锁屏画不上去。Android 26 起 `TYPE_APPLICATION_OVERLAY` 的层级低于 keyguard，
  `FLAG_SHOW_WHEN_LOCKED` 对非 Activity 窗口在 27 之后也不再生效。
  想锁屏看歌词只能另做一个 `setShowWhenLocked` 的 Activity，浮窗做不到。
- 服务里跑 Compose 必须自带生命周期宿主：`ComposeView` 需要 `LifecycleOwner` 与
  `SavedStateRegistryOwner`（缺一个就在 `setContent` 处崩）。最小实现是挂上即 RESUMED、
  移除即 DESTROYED，并清空 `ViewModelStore`。
- 位置存屏幕分数，不存像素。转屏、分屏、折叠屏切换都会换分辨率，
  存像素的结果是浮层跑到屏幕外，而且没人能复现。分数是窗口**中心**，
  换回 `params.x/y` 时必须按窗口实际宽高减半个窗口，换算见 `core-FloatingLyricsGeometry`。
- 窗口尺寸由画布通过 `onContentSize`（`SideEffect` 里调）显式写入 `params.width/height`，
  与 x/y 同一次 `updateViewLayout`；`placeWindow` 算偏移要用 `params` 的宽高，
  不能用 `view.width/height`（尺寸是我们给的，视图可能还没按新尺寸布完）。
- 即便如此，**播放期间不要反复改窗口尺寸**：窗口帧与缓冲区由系统与应用两侧分别提交，
  尺寸一变就有一帧对不上，用户看到的是按变化方向跳一下。因此画布报上来的是
  「整篇歌词的最大排版尺寸」，一首歌只报一次。
- API 30 起用 `createWindowContext(TYPE_APPLICATION_OVERLAY, null)` 取 WindowManager：
  用 Activity 的 Context 加窗口会随 Activity 销毁一起塌掉，用 Application Context 则拿不到
  正确的显示信息。同时 `setFitInsetsTypes(0)`，否则系统会按系统栏再缩一次，
  自己算的分数位置会偏。
- 浮层的歌词时间轴要减掉曲目的 `lyricOffsetMs`，与播放页同一个口径；
  偏移只在读取位置时相减，时钟本身照旧跟着原始播放位置外推，
  否则调过偏移的歌曲在桌面上会差几百毫秒。偏移改一次，下一帧绘制就生效。
- 双击隐藏只把窗口设成 `GONE`，不停止服务：通知栏里要留「显示」的入口，
  否则用户把浮层藏起来之后没有回到它的路。
- 位置锁定用 `FLAG_NOT_TOUCHABLE`，也就是彻底点击穿透。好处是看歌词时不会挡住桌面上的点击，
  代价是浮层自己再也收不到任何触摸：锁图标、双击、拖动全部失效，
  因此解锁入口必须留在浮层之外（设置页开关 + 通知栏动作），锁定状态也必须写盘。
  锁定那一瞬必须当场提醒解锁入口在哪（文字 toast + 通知栏常驻「解锁」）：
  浮层已经点不到了，没提示的结果就是用户认为「锁上之后再也解不开」。
- 浮层里没有真正的控件：拖动、点击、双击都在窗口的 `OnTouchListener` 里判定，
  锁图标的点击靠它自己的矩形热区（尺寸与绘制共用 `FloatingLyricsLockMetrics`）。
  小锁挂在歌词块右侧、竖直居中，热区就取窗口右边缘那一小块并外扩，别按「右上角」算。
  单击要延后 280ms 再生效，否则每次点一下都会先闪一下锁图标再被双击吞掉。
- 拖动坐标必须用 `event.rawX/rawY`。窗口会跟着手指移动，局部坐标跟着窗口一起挪，
  用 `x/y` 算位移会得到「走一步就停」的假死效果。
- 拖动期间禁止一切「按分数重摆」，松手坐标也从按下点按原始坐标重算、不读当前 `params`。
  分数只在松手时更新，拖动中它还停在旧值；转屏广播、改样式任意一次重摆都会把窗口扯回原位，
  手指若已停住不动，松手时存下的就是这个错位，表现成「拖完弹回去」。
- 锁定切换后不要重建窗口：`updateViewLayout` 改 `flags` 就够了，
  重建会让已经跑起来的 Compose 组合与拖动状态一起丢掉。
