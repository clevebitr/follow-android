# 哔哩哔哩音轨的请求约束

- 音轨地址绑定来源页，缺少 `Referer: https://www.bilibili.com/` 一律 403；
  必须在数据源层统一注入，播放器本身无需感知。
- 直链带时效，不能落盘；重启后按 bvid 重新解析，因此曲库只存元数据。
- `playurl` 的 `dash.audio` 有多条码率，取 `bandwidth` 最大的一条；
  不要加 `platform=html5`，那样接口只返回含画面的 durl，拿不到纯音轨。
- `MediaSessionService` 的 `onTaskRemoved` 要在「没有播放内容」时主动停止，
  否则后台常驻通知会一直挂着。
