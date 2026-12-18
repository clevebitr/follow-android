# 底层接口与建表

- 数据库用 Android 系统自带的 SQLite：`FollowDb` 是 expect/actual 的三方法接口
  （`open` / `query` / `exec` / `transaction`），共享层只写 SQL，不引入 SQLDelight 或 Room，
  也就没有额外的构建插件与版本兼容风险。库文件是 `filesDir/follow/follow.db`。
- 表结构集中在 `FollowDatabase.schema`，每句都写成 `CREATE TABLE IF NOT EXISTS`：
  升级时先整体执行一遍补齐新表，再执行 `migrate` 返回的改表语句。
- 参数一律以字符串传递；Android 侧 `rawQuery` / `execSQL` 直接绑定。
  老系统自带的 SQLite 版本较低，不使用 `ON CONFLICT DO UPDATE` 之类的 UPSERT 语法，
  统一用 `INSERT OR REPLACE`。
- 设置类小对象放 `kv(key, value, updated_at)`，值为 JSON 文本；表由 `readDbJson` / `writeDbJson` 读写。

# 曲库分表与增量写回

- 曲目、歌单、播放记录、艺人统计各占一张表，内容列 `payload` 存 JSON，另带 `position`
  （排序）、`started_at`（记录时间）等用于排序的列；当前曲目、视图模式与排序方式存在
  `kv['library.meta']` 一行里。
- `LibraryStore.save` 与上次写入的快照比对，只改内容或位置变过的行，删掉不在快照里的行，
  整次写回在一个事务里；不再像 JSON 文件那样每次改动都重写整库。
- 进程内缓存的上次快照只在 `load()` / `save()` 时更新，其他模块绕过 `LibraryStore` 直接改库会失效。

# 旧文件迁移

- 旧版把每类数据写成 JSON 文件，`readDbJson` 与各 store 在数据库里读不到对应数据时，
  会先读旧文件、写入数据库、再删除旧文件；远端目录缓存由启动预读调用
  `RemoteCatalogStore.importLegacyFiles()` 一次性导入。
- 迁移只在「数据库里没有这条数据」时发生，删除曲库后旧文件不会再把它带回来。

# 远端目录缓存

- 目录缓存存在 `remote_cache(kind, key, fetched_at, payload)`：歌手、专辑按网易云 id 作 key，
  按名字查找的结果直接用归一化文本作 key，不再用哈希，也就没有哈希冲突取错条目的事。
- 有效期仍是七天，过期只表示需要刷新，网络失败保留旧数据。
- 清理入口仍并入「清理媒体缓存」，`RemoteCatalogStore.clear()` 整表删除。

# 音频直链缓存

- `audio_source(track_id, url, saved_at, expires_at)` 存解析出的音频直链，有效期 20 分钟，
  比直链本身的保质期短，避免播到一半失效。
- 播放前依次检查：会话内缓存 → 音频文件缓存 → 直链缓存 → 重新解析。
  解析成功后写入直链表；播放器报错说明直链可能过期，`onPlaybackEvent` 里清掉该曲目的直链记录。

# 音频文件缓存

- `AudioCache` 在解析出直链后后台下载音频本体到 `filesDir/follow/audio-cache/`，
  索引在 `audio_cache(track_id, bytes, used_at)`；再次播放同一首直接播本地文件，离线可用。
- 容量上限 512MB，按 `used_at` 从旧到新淘汰，正在播放的那一首刚更新过时间，不会先被删掉。
- 文件名只保留字母、数字、连字符与下划线，超长时追加哈希，避免不同曲目 id 归一后重名。
- 下载失败只写日志，不打断正常播放；清缓存走 `StorageAdmin.clearMediaCaches()` 与
  `AudioCache.clear()`。
- 下载刻意延后 1.5 秒（`DOWNLOAD_START_DELAY_MS`）再开始：冷启动点歌时解析完直链就立刻下载，
  网络、写盘与内存分配会和胶囊入场、播放页展开抢资源，实测动画掉帧。缓存晚到不影响播放。
- 音频按 64KB 分块边下边写（`AudioCacheFiles.openWriter`，先写 `.tmp` 再改名），
  不要退回 `readRawBytes()` 整首读进内存，那样每首歌都会留下几 MB 的瞬时分配。
