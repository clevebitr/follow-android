# 导入面板与加载指示器

- 粘贴、输入框与系统分享最终都走 `submitInput`：立即弹出底部 `ImportMusicSheet`，
  解析中嵌通用 `LoadingIndicator`；成功后曲目已写入曲库，不再自动播放或跳页，
  由面板里的唱歌操作、歌单勾选、编辑信息、匹配元数据与歌词状态完成后续管理。
- 解析与歌词协程用 `importToken` / `importLyricToken` 世代号守卫；关闭面板会取消任务并复位，
  旧回调即使被取消后落到 `onFailure` 也不会改新会话的状态。
- 面板里的歌单用 `FilterChip` 直接勾选与取消，新建歌单复用 `openPlaylistEditorFromPicker`；
  编辑信息与匹配元数据复用已有弹层（匹配先经过标题分词窗口），App 中 `ImportMusicSheet` 必须排在这些弹层之前。
- 面板把曲目 id 存在会话里、标题封面每次从曲库读，元数据改动后卡片自动刷新。

# 通用加载指示器

- `LoadingIndicator` 是圆形进度加主文案与可选说明的横向组件，默认跟随主题配色；
  面板、卡片里复用，不要各自再写一枚 `CircularProgressIndicator` 加文字的拼装。

# 元数据变更后自动重搜歌词

- 取词失败时把曲目 id 记进 `lyricFailedTrackIds`，取词成功即移除；手动编辑或匹配元数据后，
  之前失败过的曲目会用新标题与艺人重搜：当前播放走 `loadLyrics`，导入面板走
  `fetchImportLyrics`，其余情况静默预取写入缓存。
- 已经成功加载过歌词的曲目不自动重搜，避免覆盖用户手动选定的歌词源。
