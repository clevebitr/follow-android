# 网络客户端与旧系统限制

- 不得使用高于 API 14 的平台或 JVM API：字符集用 `Charset.forName("UTF-8")`，不用 `StandardCharsets`；
  不用 `java.nio.file`、`java.util.Base64`、`java.util.function`/stream、`java.time`；
  布局间距用 `rightMargin`，不用 `marginEnd`；返回键覆写 `onBackPressed`。
- 不引入 AndroidX、Compose、Ktor、JmDNS 与协程库；运行时依赖只有 `kotlin-stdlib`。
  `org.json` 在设备上由系统提供，JVM 单元测试显式依赖 `org.json:json`。
- `HttpLite` 基于 `HttpURLConnection` 同步调用：`get`（连接超时 8 秒、读超时 15 秒）、
  `postJson`（默认 `application/json; charset=utf-8`）与 `resolveRedirect`（最多 5 跳，逐跳读取 `Location`，
  用于 b23.tv 短链，跳转目标非 HTTP/HTTPS 时原样返回）。
- `HttpLite` 对 HTTP 错误状态照常返回 `HttpLiteResponse(code, body, location)`，网络异常包装为
  `HttpLiteException` 中文说明；全链路默认桌面 Chrome UA，音轨 CDN 会拒绝移动端 UA。
- `BilibiliClient.resolve` 先识别 BV/av 或跟随短链，再请求 `x/web-interface/view`、
  `x/player/playurl`（`fnval=4048&fourk=1`）与 `x/player/v2` 字幕；音轨优先 AAC/FLAC，避开杜比 ec-3，
  没有 `dash` 时退回 `durl`；接口请求带 Referer，`cookie` 非空时附加 Cookie。
- `LyricsRepository` 只处理整行 LRC 与翻译，不做 QRC 解密；匹配顺序为「本地缓存 → 查询词 → 网易云 → QQ」。
- 网易云搜索主用 `/api/cloudsearch/pc`，失败回退 `/api/search/get`，用互斥锁与 400 毫秒间隔串行节流；
  歌词走 `/song/lyric/v1`；QQ 走搜索、`fcg_query_lyric_new.fcg` 与 `musicu.fcg`（`PlayLyricInfo` 传 `qrc=0`）。
- 候选搜索依次查询网易云与 QQ 音乐，单家失败不影响另一家；歌词匹配要求至少 4 行，曲目时长已知时
  末行时间与曲目时长之差不超过 max(20 秒, 时长两成)；图片地址统一升级为 https，封面下载按域名补 Referer。
- TLS 风险：Android 4.0 系统可能不支持现代 HTTPS 接口要求的 TLS 1.2 及以上套件，尚未在真机验证。
