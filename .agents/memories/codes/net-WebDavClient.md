# 方法与环境

- Ktor 没有内置 PROPFIND 与 MKCOL，用 `HttpMethod("PROPFIND")` 自建，
  并且必须显式设 `Depth: 0`，否则部分服务器会返回整棵目录树。
- 上传前不保证父目录存在：PUT 返回 409 或 404 时先 MKCOL 再重试一次，
  目录已存在时多数服务器返回 405，按成功处理。
- 认证用 Basic，凭据由 `io.ktor.util.encodeBase64()` 编码；
  匿名服务器可以不填用户名与密码，此时不发 Authorization 头。
- `verify()` 只认 200 与 207（Multi-Status）：PROPFIND 对 WebDAV 服务器返回 207，
  但少数实现会直接回 200，两种都算连接可用。

# 凭据存放

- 密码以明文存在应用私有目录的 `webdav.json` 里：目录只有本应用可读，
  为此引入加密库不划算；设备被 root 或装了同签名调试包时凭据可能被读到，
  这一点在设置页与文档里都写明，不做静默承诺。
