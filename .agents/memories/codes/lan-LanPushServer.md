# 内嵌服务与范围响应

- Ktor Server 使用 CIO 引擎，commonMain 只依赖 `ktor-server-core` 与 `ktor-server-cio`；
  Android JVM 目标与桌面端共用同一份 `LanPushServer`。端口从 47831 起逐个尝试后续 9 个，全部被占用时抛错，
  由状态中枢写入设置页错误提示。
- 服务只在接收开关开启且应用前台时启动，并由 `FollowLanHost` 同时注册 mDNS；开关关闭或退后台时在 IO 线程
  停止服务并清空媒体令牌。接收开关关闭时 `/follow/push` 返回 403（若 DLNA 已按需拉起服务）。
- 请求体先看 `Content-Length`，超过 1MB 直接 413；无长度或分块请求通过 `receiveChannel()` 按 16KB 块累加，
  超过 1MB 立即中断并返回 413，不把超限请求体整包读入内存。
- `/dlna/audio/{token}` 同时提供 `GET` 与 `HEAD`；HEAD 不写响应体，返回与 GET 相同的状态、MIME 与 `Content-Length`，
  使用自定义 `OutgoingContent.NoContent` 携带长度，避免 Ktor 把空体写成 chunked。
- 媒体流通过 `respondBytesWriter` 写入，`contentLength` 由媒体响应提供；必须保留 `finally` 关闭 `LanByteSource`，
  否则 HEAD/空响应的 `openMedia` 已打开的本地流或上游通道会泄漏。
- 推送回调不能直接改 Compose 状态：`onPush` 回调在宿主侧切到 Main 作用域写入待确认队列，
  队列已满（默认 8 条）时返回 false，服务回应 429 让发送端提示稍后再试。

- 互联端点 `/follow/link/*` 复用同一服务与 1MB 正文上限：路由只把方法、路径、请求头（键小写）、正文与来源地址
  封装为 `LanLinkHttpRequest` 交给共享层处理，鉴权、业务与错误码均在共享层实现，未传处理器时返回 404。
