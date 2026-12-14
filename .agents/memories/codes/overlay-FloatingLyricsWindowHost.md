# 悬浮窗口的几条硬约束

- 锁屏画不上去。Android 26 起 `TYPE_APPLICATION_OVERLAY` 的层级低于 keyguard，
  `FLAG_SHOW_WHEN_LOCKED` 对非 Activity 窗口在 27 之后也不再生效。
  想锁屏看歌词只能另做一个 `setShowWhenLocked` 的 Activity，浮窗做不到。
- 服务里跑 Compose 必须自带生命周期宿主：`ComposeView` 需要 `LifecycleOwner` 与
  `SavedStateRegistryOwner`（缺一个就在 `setContent` 处崩）。最小实现是挂上即 RESUMED、
  移除即 DESTROYED，并清空 `ViewModelStore`。
- 位置存屏幕分数，不存像素。转屏、分屏、折叠屏切换都会换分辨率，
  存像素的结果是浮层跑到屏幕外，而且没人能复现。
- API 30 起用 `createWindowContext(TYPE_APPLICATION_OVERLAY, null)` 取 WindowManager：
  用 Activity 的 Context 加窗口会随 Activity 销毁一起塌掉，用 Application Context 则拿不到
  正确的显示信息。同时 `setFitInsetsTypes(0)`，否则系统会按系统栏再缩一次，
  自己算的分数位置会偏。
- 窗口 `WRAP_CONTENT` 就能随内容自动长高变宽，不需要自己算尺寸后 `updateViewLayout`；
  只有拖动与样式改位置时才需要写 `params.x/y`。
- 双击隐藏只把窗口设成 `GONE`，不停止服务：通知栏里要留「显示」的入口，
  否则用户把浮层藏起来之后没有回到它的路。
