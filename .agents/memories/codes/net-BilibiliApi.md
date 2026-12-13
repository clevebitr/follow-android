# 短链跳转与错误提示

- `b23.tv/<7 位码>` 是通用短链，只有访问后拿到 302 的 `Location` 才知道真身；
  它可能跳到 `/video/BV...`、`/video/av...`，也可能跳到 `/opus/...`（动态）或 Fund 页面。
- Ktor + OkHttp 默认在引擎层自动跟随重定向，跟随之后 `response.call.request.url`
  仍然指向原始短链，取不到最终地址；必须绕开 Ktor，用关闭自动跟随的 OkHttp 逐跳读 `Location`。
- 失效短链返回 200 加 JSON 体 `{"code":-404}`，不是 404 状态码，只看状态码会误判成成功。
- `b23.tv/BVxxxxxxxxxx` 与 `b23.tv/avxxxx` 这类短链本身就是视频路径，不必联网也能识别。
- BV 号前缀固定大写、后十位大小写敏感，规范化时只改前缀，不能整串转大写。
