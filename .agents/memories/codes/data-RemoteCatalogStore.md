# 缓存布局与过期

- 目录缓存已改存数据库 `remote_cache(kind, key, fetched_at, payload)`，按类型与主键寻址：
  歌手与专辑用网易云 id，名字解析结果用归一化文本，不再需要哈希与哈希碰撞校验。
  详见 `data-FollowDatabase.md` 的「远端目录缓存」。
- 每条记录带 `fetchedAtMs`，有效期 `TTL_MS` 为七天。过期只代表需要刷新：
  页面先展示旧数据，再后台重拉，网络失败保留旧数据；无缓存失败才显示错误与重试。
- 目录属于远端元数据，不进 `SyncPayload`；清理入口并入「清理媒体缓存」，
  由 `StorageAdmin.clearMediaCaches()` 调用 `RemoteCatalogStore.clear()` 整表删除。
- 旧版 `remote/` 下的 JSON 文件由 `importLegacyFiles()` 在启动预读时导入后删除。
