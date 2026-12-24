# 播放器缓存与旧系统限制

- 在线曲目先解析音轨地址，再用 `HttpURLConnection` 下载到 `filesDir/follow-tv/audio-cache/<id>.m4a`；
  下载先写同目录 `.part` 文件，完成后改名，失败或切歌时删除临时文件。
- 下载请求带桌面 Chrome UA 与哔哩哔哩 Referer，连接超时 10 秒、读取超时 25 秒；
  切歌或停止时通过递增的 `requestToken` 中断分块读写循环。
- `MediaPlayer` 只用 `setDataSource(file.absolutePath)` 播放本地文件，先 `setAudioStreamType(STREAM_MUSIC)`，
  再 `prepareAsync()`；准备完成后自动开始播放并启动 500 毫秒周期的进度回调。
- 不保留也不持久化音频直链；缓存已存在且非空时跳过下载直接播放本地文件。
- 进度与时长读取失败时以 0 或曲目元数据时长作为保底；播放错误通过 `fail` 释放播放器并回传中文提示。
- 未在 API 14 真机验证：`MediaPlayer` 对分片 m4s 内容（缓存后缀固定 `.m4a`）可能报 media type not supported；
  Android 4.0 系统 TLS 对现代 HTTPS 接口可能不兼容。真机确认前不要假设在线播放可用，必要时降级为直链流式播放或换音轨。
