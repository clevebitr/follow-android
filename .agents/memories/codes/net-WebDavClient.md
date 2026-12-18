# 方法与环境

- Ktor 没有内置 PROPFIND 与 MKCOL，用 `HttpMethod("PROPFIND")` 自建，
  并且必须显式设 `Depth: 0`，否则部分服务器会返回整棵目录树。
- 上传前不保证父目录存在：PUT 返回 409 或 404 时先 MKCOL 再重试一次，按路径逐级建目录；
  目录已存在时多数服务器返回 405，坚果云返回 409，两种都按已存在处理。
- 坚果云对父目录不存在的 GET 和 PROPFIND 也返回 409 而不是 404：GET 的 409 按「远端还没数据」
  处理，否则首次上传在 MKCOL 之前就被读文件拦下；PROPFIND 的 409 提示地址路径不存在。
- 认证用 Basic，凭据由 `io.ktor.util.encodeBase64()` 编码；
  匿名服务器可以不填用户名与密码，此时不发 Authorization 头。
- `verify()` 只认 200 与 207（Multi-Status）：PROPFIND 对 WebDAV 服务器返回 207，
  但少数实现会直接回 200，两种都算连接可用；失败直接抛异常，不再返回 `Result`，
  否则外层 `runCatching` 会把它当成成功，测试连接永远提示可用。
- PROPFIND 目录时地址带末尾斜杠，避免服务器先 301 到带斜杠的地址。
- 引擎对 PROPFIND、PUT 不保证跟随 301/302，跟随也可能改掉方法：
  WebDAV 客户端建引擎时关掉重定向，3xx 响应取 `Location` 后按原方法手动重放，
  最多三跳，并先读掉旧响应体释放连接。
- 手动重放只允许同主机，禁止 https 降级到 http：每跳都带 Basic 凭据与待上传正文，
  跟到其他主机或明文地址会泄露凭据。后续请求改用 `httpEngine(followRedirects = false)`，
  其他接口仍用默认的跟随重定向。
- 正文用 `TextContent` 连同 Content-Type 一起交出，不手写 Content-Type 头，避免重复头与丢长度。
- 单次操作结束必须 `close()`，否则 HttpClient 的连接与线程会一直占着。

# 明文与地址

- 局域网 NAS 的 WebDAV 多为 HTTP，Android 9 起默认拦截明文请求，
  清单里 `usesCleartextTraffic="true"` 保留，但运行时由设置页的「允许不加密的 HTTP 连接」开关把关：
  `WebDavConfig.allowInsecureHttp` 默认关闭，未开启时 HTTP 地址不能用于测试、上传与恢复。
- 地址未写协议时补 `https://`，统一去掉末尾斜杠再拼路径，避免双斜杠与缺协议导致的连接失败。
- 每次响应都要读掉正文，尤其是重定向与错误响应，否则 OkHttp 连接无法复用并可能泄漏。

# 凭据存放

- 密码以明文存在应用私有目录的 `webdav.json` 里：目录只有本应用可读，
  云备份与换机迁移规则（`backup_rules.xml`、`data_extraction_rules.xml`）已排除该文件；
  为此引入加密库不划算；设备被 root 或装了同签名调试包时凭据可能被读到，
  这一点在设置页与文档里都写明，不做静默承诺。
- `webdav.json` 属于设置类文件，写入走 `LocalFiles.writeAtomic`，避免写到一半被杀读成默认值。
