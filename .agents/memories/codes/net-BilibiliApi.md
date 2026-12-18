# 短链跳转与错误提示

- `b23.tv/<7 位码>` 是通用短链，只有访问后拿到 302 的 `Location` 才知道真身；
  它可能跳到 `/video/BV...`、`/video/av...`，也可能跳到 `/opus/...`（动态）或 Fund 页面。
- Ktor + OkHttp 默认在引擎层自动跟随重定向，跟随之后 `response.call.request.url`
  仍然指向原始短链，取不到最终地址；必须绕开 Ktor，用关闭自动跟随的 OkHttp 逐跳读 `Location`。
- 失效短链返回 200 加 JSON 体 `{"code":-404}`，不是 404 状态码，只看状态码会误判成成功。
- `b23.tv/BVxxxxxxxxxx` 与 `b23.tv/avxxxx` 这类短链本身就是视频路径，不必联网也能识别。
- BV 号前缀固定大写、后十位大小写敏感，规范化时只改前缀，不能整串转大写。

# 音轨CDN拒绝移动端UA

- 现象：解析能成功拿到 `dash.audio` 地址，但播放立刻失败、音频缓存下载写 HTTP 403；
  用移动端 Chrome UA 请求 `upos-*.bilivideo.com` 同样返回 403（响应头 `x-error: 5`）。
- 排除项：不是缺少 `Referer`（已带 `https://www.bilibili.com/`）、不是缺少 `Origin`/`Accept`
  或范围请求头，也不是没有 `buvid3`；补全 Cookie 与完整移动端浏览器头仍然 403。
- 判据：同一音频地址换成桌面端 Chrome UA（`Windows NT 10.0 ... Chrome/131.0.0.0`）
  且带 `Referer` 即返回 206；接口 `view`/`playurl` 本身在两种 UA 下均正常。
- 处置：`FOLLOW_USER_AGENT` 统一改为桌面端 Chrome UA，接口、字幕、短链、播放与缓存下载共用；
  不要为了“像移动端”改回 Android Mobile Safari UA，否则《群青》等曲目会全部无法播放。
