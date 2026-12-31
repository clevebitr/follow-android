# 数据源与逐字标签

- 元数据匹配与歌词筛选的每条候选都要标出数据源名称（`lyricProvider(provider)?.displayName`），
  用通用的小型徽标 `TagBadge`；不要把来源拼在艺人·专辑的说明文字里省掉。
- 歌词筛选里 `candidate.wordSync` 为真时加一枚主色容器的「逐字歌词」徽标，
  与次级容器的来源徽标并排；逐字标记只在手动歌词搜索时探测，元数据匹配不探测。
- 封面由候选自带的 `coverUrl` 渲染：网易云的封面在 Provider 搜索阶段已批量补齐，
  QQ 搜索接口原本就带封面，所以两边都能直接显示。
- 两个搜索面板共用 `SearchCandidateItem` 通用条目组件：左封面、中标题/标签行/副标题、
  右等宽数字时长；时长前留 14dp 间距并保底 40dp 宽，避免贴住正文。
  弹层里不要再各自堆 Surface/ListItem 写两套候选行；工程里已有 `ListSectionItem`（设置分组条目）与
  `RemoteSongRow`（远程曲目列表条目），新列表优先复用现有组件，缺能力再抽通用件。

# 标题分词与元数据搜索

- 手工元数据匹配（`openMatch`）不再直接搜索：先打开 `MatchState.phase = Segment` 的分词窗口，
  `openMatch` 只准备词表，不发起任何搜索请求；确认后才 `runMatch` 并切到 `Search` 阶段。
- 分词词表由艺人与标题分词两部分组成（`MatchToken.fromArtist` 区分），默认全不选；
  用户点按词块切换选中，`matchQueryFromSelection` 按词表原顺序拼接选中词，未选中的词不会进入检索词。
- 分词窗口提供「全选」「清空」与「搜索元数据」；搜索阶段标题栏提供「重新分词」返回词表，
  返回时递增 `matchRequestToken` 取消在途搜索并保留上次选择。
- 分词结果接入 `TitleSegmentation.segmentTitleWords`；Android 用 ICU 分词，桌面端与测试走通用词典回退，
  详见 `core-TitleSegmentation.md#回退与词典`。
