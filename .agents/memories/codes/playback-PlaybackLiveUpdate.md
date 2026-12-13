# 为什么不能合并媒体通知

- Android 16 的实时活动要求通知使用 `ProgressStyle` 才能被提升为状态栏胶囊；
  音乐类应用还需要 `MediaStyle` 才会出现在锁屏媒体控件、车机与耳机回连里。
  两者互斥，`Notification.Builder.setStyle` 只能取其一，合并必然丢一边。
- 所以本应用保持两条通知：媒体通知负责控制，进度通知负责胶囊。
  进度通知不带按钮、走独立的低重要性渠道、`setOngoing(true)` 且 `setOnlyAlertOnce(true)`。
- `ProgressStyle.setProgress()` 的取值范围由分段长度决定，不给分段时上限是 100，
  因此传百分比而不是毫秒。
- 是否允许提升由 `NotificationManager.canPostPromotedNotifications()` 决定，
  用户可能在系统设置里关掉；发布前必须问，不能直接假定可用。
- 暂停时收起进度通知：胶囊的语义是「正在自己往前走」，
  暂停后仍挂一条常驻通知既不符合语义，也无法被用户划掉。
