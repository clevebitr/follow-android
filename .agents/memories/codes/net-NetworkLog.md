# 统一出口与脱敏

- 所有网络请求在传输层统一写 `AppLog`（标签 `net`）：`FollowHttp` 与 `WebDavClient`
  安装 `NetworkLogPlugin`；短链跳转与播放器音频流的 OkHttp 客户端挂 `NetworkLogInterceptor`；
  Coil 图片加载器由 `configureImageLoader()` 改用 `FollowHttp`，不再另起一套客户端。
- 每条请求记录方法、脱敏目标、状态码与耗时；2xx/3xx 记 `info`（手动处理重定向是正常步骤），
  4xx/5xx 记 `warn`，抛异常时记异常说明与耗时。不要在业务调用点再写一份重复的请求日志。
- 目标地址必须去掉查询串、片段与 `user@`：音频直链查询串带签名，搜索接口带关键词，
  WebDAV 重定向可能带凭据。失败细节取异常的 `message`，不读取响应正文，避免消费流。
- 网络日志在 Android 侧交给单线程 `network-log` 队列写 `AppLog`，请求线程与主线程不碰日志文件；
  `AppLog` 写入本身用 `synchronizedLog` 串行化，文件操作包在 `runCatching` 中，
  宿主单测没有应用上下文时日志失败不能影响请求本身。
- 清空日志必须走 `StorageAdmin.clearLogs()`：先用 `flushNetworkLogs()` 等排队日志写完，
  再调用 `AppLog.clear()` 重置近似长度并删文件；直接删文件会让排队中的旧日志重新出现。
- 新增网络路径时优先复用 `FollowHttp`；必须自建 OkHttp 客户端时加 `NetworkLogInterceptor`，
  自建 Ktor `HttpClient` 时安装 `NetworkLogPlugin`，否则日志里会出现盲区。
