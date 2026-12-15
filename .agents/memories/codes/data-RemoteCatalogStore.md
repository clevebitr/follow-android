# 缓存布局与过期

- 目录缓存统一放在 `filesDir/follow/remote/`：`artists/<id>.json`、`artist-albums/<id>.json`、
  `artist-songs/<id>.json`、`albums/<id>.json`，名字到 id 的解析结果放 `artist-names/` 与 `album-names/`。
- 每条记录带 `fetchedAtMs`，有效期 `TTL_MS` 为七天。过期只代表该刷新：
  页面先展示旧数据，再后台重拉，网络失败保留旧数据；无缓存失败才显示错误与重试。
- 写入一律走 `LocalFiles.writeAtomic`，避免进程中途被杀留下半个 JSON。
- 名字解析的缓存以归一化文本的哈希作文件名，记录里保存原始键，读出时校验，
  哈希碰撞不会拿到别的歌手或专辑。
- 目录属于远端元数据，不进 `SyncPayload`；清理入口并入「清理歌词与封面」，
  由 `StorageAdmin.clearMediaCaches()` 一并删除 `remote/`，不单列占用项。
