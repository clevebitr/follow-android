# 前台生命周期与开关

- `FollowLanHost.sync` 用互斥锁串行结算期望状态，期望值在拿锁后再从状态中枢读取；
  连续切换前后台或开关时，旧协程不会用过期目标覆盖新状态。
- 前台且启动数据就绪、接收开关开启时启动内嵌服务并注册 mDNS；开关关闭或退到后台立即停止服务、撤广告并清空 DLNA 媒体令牌表。
- DLNA 投送与互联配对前调用 `ensureServer` 按需启动内嵌服务（不注册 mDNS），关闭接收开关时也会随之停服。
- 接收确认、互联推送、拉取歌单与接管播放统一调用 `applyLanPushPayload` 合并曲库并持久化，只在有新增曲目或歌单时写入。
- JmDNS 注销与 Ktor 停服都是阻塞调用，必须在 `Dispatchers.IO` 中执行；设备名与网卡地址的解析也不能放在主线程，
  否则 `onStop` 切换前后台会卡顿，并且与 DLNA 请求的 Main 读取互相等待。
- Android 前台回调放在 `MainActivity.onStart/onStop`，桌面端在 `DesktopApp` 的 `LaunchedEffect`/`DisposableEffect` 中通知；
  `bootLoaded` 前只记录前台标记，待快照应用后再同步服务。Android 切后台、锁屏或切换到桌面 PC 测试时会进入 `onStop`，
  监听端口 47831 与 mDNS 都会关闭，表现为另一台设备连接被拒绝、搜索不到本机。
- 桌面退出前 `DesktopShutdown.run` 在 IO 线程调用 `AppState.stopLanIfCreated()`，先停 LAN 服务再关闭数据库。
- 发送回调写回面板前要同时校验 `lanScanToken` 与 `sendingKey` 仍是本次发送，避免关闭后重开面板被旧结果串改。

# DLNA预解析与代理令牌

- DLNA 只接受单曲载荷且必须带有 `push.trackId`；歌单推送或多选推送不显示可用入口。
- 投送前先解析在线曲目并写入 `resolved` 与 `AudioSourceStore`，解析失败不发 SOAP；
  本地曲目直接用本地 URI，DIDL MIME 由平台读取 ContentResolver 或扩展名后归一化。
- 媒体令牌由 `DlnaMediaRegistry` 在打开面板时登记，映射曲目 id；服务停止/退后台时清空。
  关闭推送面板不能清空令牌，渲染器会在 SOAP 接受后才开始拉取媒体流。
- `openDlnaMedia` 只在主线程读取曲库/直链内存状态，音频缓存索引与直链缓存的 SQLite 访问放 IO；
  本地代理按文件长度解析 Range 并返回 206/416，长度未知的 content URI 退回 200 完整内容。
- 推送面板发送中禁用所有设备与重新扫描；扫描任务被取消时要重新抛出 `CancellationException`，
  不能把它当普通失败吞成空列表。
- 在线曲目代理复用 `LanStreamHttp`（不设整体超时），转发 Range 与上游长度/范围头，
  并补上哔哩哔哩音轨需要的 Referer、Cookie 与桌面 Chrome UA；已知直链失败时重新解析一次并更新短期缓存。
