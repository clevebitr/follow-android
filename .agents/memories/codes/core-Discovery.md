# 查询与候选筛选

- `discoveryQueries` 只读取艺人统计与曲目元数据：优先取收听最高的两位艺人，再按播放次数与收听时长加权取两个标签/曲风叶子名；
  没有数据时回退到曲库标签或「华语流行」，避免空查询。
- `selectDiscoveryEntries` 用归一化标题排除曲库已有曲目，再按归一化标题与首艺人去重；标题比较沿用 `normalizeMatchText` 的括号剔除规则，
  因此「新歌（Live）」会被视为与「新歌」重复。
- 搜索结果全部来自网易云元数据，不包含音频地址；点击条目走 `RemoteMediaSheet`，引导到哔哩哔哩搜索或复制关键词，不在后台下载音源。
- `NeteaseDiscover.fetch` 串行查询多个关键词并交错合并结果，单个关键词失败只记日志；全部失败才抛出最后一个错误。
- 发现页状态在 `FollowAppState.discovery`，由 `loadDiscovery` 后台刷新；失败时保留旧条目，界面只在没有旧条目时展示失败卡片。
