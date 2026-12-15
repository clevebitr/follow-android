# 本地音频导入与播放

- 选文件走 `OpenMultipleDocuments`，返回时对每个 URI 调用 `takePersistableUriPermission`；
  `Track.localAudioUri` 存持久化 content URI，`pageUrl` 留空。id 由 `localTrackId(uri)` 的
  FNV-1a 哈希推出，同一文件重复导入能跳过。
- 播放不经过站内解析：`playFrom` / `prepareNext` 遇到 `track.isLocal` 直接构造
  `PlayableTrack(track, localAudioUri)`；批量「重新解析音轨」对本地曲目视为成功跳过。
- 标签与时长用 `MediaMetadataRetriever` 在 IO 线程读取；内嵌封面写到
  `filesDir/follow/covers/<id>.jpg|png` 并转成 `file://` 地址，`imageUrlFor` 对非 http
  地址原样返回，不会拼缓存版本参数。
- 封面归属要清理：移除本地曲目、清空曲库、`replaceTrack` 发现封面变化时删掉旧文件，
  避免孤儿封面留在私有目录。
- 导入完成后按 300ms 间隔依次 `autoMatch` 歌词写入缓存，失败的 id 记入
  `lyricFailedTrackIds`，之后手动改元数据会继续触发自动重搜。
- 不做复制兜底：部分文件提供方可能拒绝持久化权限，原文件被移走或删除后由播放器报错提示。
