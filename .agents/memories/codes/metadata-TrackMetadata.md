# 接口与字段提取

- 网易云取的是音乐百科块接口 `GET https://music.163.com/api/song/play/about/block/page?songId=<id>`，
  带 `Referer: https://music.163.com/` 即可，不需要 weapi/eapi 加密。
- 只读 `code == "SONG_PLAY_ABOUT_SONG_BASIC"` 的块：`songTag` 的 resources 是曲风
  （如「流行-华语流行」），`songBizTag` 是推荐标签，`language` 与 `bpm` 在 `textLinks` 里；
  字段大量为 null，解析类型一律可空。
- 网易云接口要歌曲 id，先复用 `NeteaseProvider.search` 搜候选，再按标题
  （相同或包含）、时长差与作者命中挑一条；时长差超过 12 秒直接丢弃，宁可缺标签也不贴错。
- QQ 兜底走 `music.pf_song_detail_svr/get_song_detail_yqq`（`u.y.qq.com/cgi-bin/musicu.fcg`），
  曲风名在 `info.genre.content[].value`，语种名在 `info.lan`，BPM 在 `track_info.bpm`；
  部分曲目 BPM 为 0 表示未知。
- QQ 的搜索结果里其实已经带 `bpm`/`genre`/`language`，但曲风只有数字 id，
  需要名称时仍要再查一次详情。
- 网易云字段齐全（曲风、BPM、语种都有）就不再请求 QQ，否则用 QQ 补缺失项，
  不整段覆盖网易云的标签。

# 请求时机与失败处理

- 播放时懒补：`beginListening` 里调用 `ensureMusicMetadata`，在后台请求并写回曲库，
  不阻塞播放；导入新曲时顺带触发，本地批量导入按顺序逐首补齐并保留间隔。
- `Track.musicMetadataFetched` 在请求结束后置真，即使没有任何数据：
  否则每次播放同一首都会重新发请求。
- 标题或作者被修改、匹配元数据后，旧标签不可信：`replaceTrack` 清空四项字段并重置
  `musicMetadataFetched`，等下次播放或导入再重新获取。
- `mergeMetadata` 用接口返回刷新曲目时必须保留已保存的音乐标签字段，
  否则重新解析音轨会把标签清空。
- 请求失败只记日志，不向界面报错；`metadataFetching` 防止播放与导入同时触发同一首的重复请求。

# 歌曲背景来源

- 歌曲简介、唱片公司、发行时间与专辑名复用 QQ 歌曲详情 `get_song_detail_yqq`：
  `info.intro`、`info.company`、`info.pub_time`、`track_info.album.name`；与音乐标签共用搜索与候选匹配。
- B 站视频简介来自投稿者文案，可靠性低，不再作为简介来源；视频分页与标题仍只用于曲目标识。
- 专辑介绍仍走网易云专辑接口与目录缓存；QQ 缺少简介时界面按专辑介绍与「暂无简介」降级。
