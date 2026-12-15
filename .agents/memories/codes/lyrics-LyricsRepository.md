# 七天缓存与过期回退

- `CachedLyric.savedAtMs` 记录写入时刻，有效期七天（`LYRIC_CACHE_TTL_MS`）；
  没有时间字段的旧缓存按已过期处理，下次播放会重新匹配一次。
- 过期不等于删除：`autoMatch` 先尝试联网重取，取不到时退回旧缓存；
  只有 `cached()` 会严格要求未过期。不要让过期缓存直接变成「没有歌词」。
- 换源（`invalidate`）与手动搜索 `load` 都走同一个 `save`，写入时统一打时间戳。
