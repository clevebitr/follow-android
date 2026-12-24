# 调试面板

- 设置页仅在 `buildInfo.debugToolsEnabled` 为真时挂载 `DebugGroup`。这个标记来自主清单
  `dev.follow.music.DEBUG_TOOLS` meta-data，由 Gradle 占位符注入：debug 与 profile 为 true，
  release 为 false；不要用 `isDebug`（debuggable 标记）判断，否则 release 级性能包看不到调试面板。
- 面板内容分四组：构建与设备来自 `appBuildInfo()` 与 `deviceDiagnostics()`；运行状态读取当前曲库、
  播放快照与会话缓存计数；性能调试控制每秒采样与叠加层；调试操作打开应用内日志面板、写入测试日志
  或复制诊断摘要。
- 播放状态用 `collectAsState()` 订阅 `state.playback`；会话缓存计数不是 Compose 状态，
  只在面板因其它状态变化重组时刷新，不要把它当成实时指标。
- 调试摘要同时写入构建版本、设备型号、Android 版本、ABI、日志开关、当前播放、曲库队列与会话缓存。

# 日志文件与 logcat 镜像

- `AppLog.write` 在 `enabled` 为真时同时写日志文件并调用 `writePlatformLog` 镜像到 logcat；
  关闭运行日志后文件与 logcat 都不再输出。Android 侧固定标签为 `Follow`，
  使用 `adb logcat -s Follow` 过滤，消息前缀保留原日志 tag。
- 日志镜像包在 `runCatching` 中，平台日志失败不能影响业务流程；平台日志不读写文件。
- 调试包首次安装默认开启日志：`LogSettingsStore.load(defaultEnabled)` 在
  `StartupPreload` 与 `FollowApplication` 两处都传 `appBuildInfo().isDebug`，两处必须保持一致；
  用户关闭过日志后会保存 false，之后以保存值为准。发布包默认仍为关闭。

# 性能采样与叠加层

- 帧数据来自 Android 的 `Window.addOnFrameMetricsAvailableListener`（`FrameMetrics.TOTAL_DURATION`），
  由 `PerformanceWindowMonitor` 从 `MainActivity` 绑定窗口；仅在 `buildInfo.debugToolsEnabled` 时
  调用 attach，窗口销毁时调 detach。`profile` 构建自己用 `src/profile/AndroidManifest.xml` 声明
  `<profileable android:shell="true"/>`，因此能在 R8 优化后仍被 simpleperf 采样。
- 采样只在性能日志或应用内叠加层开关任一个开启时运行，两个都关时移除帧回调并停止每秒任务；
  开关状态只存在当前进程，重启后恢复关闭，不要把它当作持久化设置。
- 指标每秒采样一次：FPS 是区间内渲染帧数 / 区间时长，帧耗时为平均与最大值，
  卡顿帧是单帧耗时超过当前刷新率一帧预算的次数；内存取进程 PSS，CPU 用
  `Process.getElapsedCpuTime()` 的增量占单核百分比（可超过 100%）。静止页面没有新帧时
  FPS 与帧耗时接近 0 属于实际渲染帧统计，不是采样失败。
- 性能日志固定写 `AppLog` 的 `perf` 标签，从而同时进入日志文件与 logcat；首次开启性能日志会自动
  开启运行日志，之后用户关掉运行日志会使 perf 日志停写，但采样仍继续供叠加层使用。
- `PerformanceMonitor.metrics` 是 StateFlow，`PerformanceOverlay` 只订阅它并在独立组合内更新，
  不把每秒指标读进根组合，避免整页跟着重组。叠加层全屏容器自身不拦截触摸，卡片可拖动、点按在
  两行详情与 36dp 圆点之间切换；位置只用当前组合的 remember 保存，关闭开关或重启后回到右上角。
