# 累计口径与补齐

- 艺人统计以 `artistKey`（去空白、转小写的名字）为键存在 `LibraryState.artistStats`，
  随曲库落盘；播放次数在换曲 `beginListening` 时记，收听时长在 `flushProgress` 结算时按
  曲目涉及的全部艺人各加一份，一首多艺人合作曲对每位艺人都算一次播放与时长。
- 老曲库没有这份统计：`LibraryStore.load` 的 `withArtistStatsBackfill` 用曲目已有的
  时长、次数、首次时间按艺人聚合补一份，已有键不重算，后续只做增量。
- 「听得最多的音乐」不单独存字段，按曲库里的曲目实时求：`topListenTrackForArtist`
  先比 `listenedMs` 再比 `playCount`；曲目被删除后这首歌自然退出，但艺人的总时长
  与首次收听仍保留在艺人统计里。

# 同步合并

- 艺人统计进入 `SyncPayload.artists`，载荷版本随之升到 2。
- 合并规则与曲目统计一致：累计时长与次数取大值，首次收听取较早非零，最近取较晚；
  远端独有的艺人也并入，不要求本机曲库还有这位艺人的歌。
