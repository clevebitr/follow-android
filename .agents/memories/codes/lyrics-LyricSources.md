# 两家歌词源的实际差异

- 网易云 `api/song/lyric/v1` 必须带 `yv=-1` 才返回 `yrc`；参数缺省时只给整行 LRC，
  表现为「歌词有了但没有逐字」。
- QQ 返回的歌词是 HTML 转义的，`&#10;` 表示换行，`&amp;` 之类要先反转义再交给解析器，
  否则整份歌词会被当成一行。
- 翻译歌词与主歌词的时间轴有几十毫秒偏差，合并要按「起点 800ms 内就近匹配」，
  不能要求时间戳完全相等。
- 时长相差两成的歌词宁可不用：整段错位比没有歌词更难被用户察觉。
- 两家都是网页端私有接口，必须逐个独立失败，一家挂了不影响另一家。

# 搜索封面与逐字探测

- 曲库搜索接口（`/api/cloudsearch/pc`）直接给出 `al.picUrl`，只有回退到旧搜索接口时
  结果里只有 `picId`，那部分候选用 `api/song/detail/?ids=[...]` 一次批量查回封面。
  正文里不要无条件再查一次详情，那会让手动搜歌词每次都多一条请求。
- 网易云是否能逐字只有取回歌词才知道：`hasWordSync` 用与取词相同的 `api/song/lyric/v1`
  （带 `yv=-1`）看 `yrc` 是否非空且含 `(`；QQ 的 `hasWordSync` 走 `loadQrcPayload`，
  解密 QRC 后看解析结果是否含词级时间轴，没有则返回 false。
- `LyricsRepository.search(markWordSync = true)` 会并发探测候选的逐字情况，仅供手动筛选歌词；
  元数据匹配不需要逐字标记，不要多花这组请求。

# QQ 逐字与 QRC 解密

- QQ 有逐字格式 QRC，但取法与整行 LRC 不同：`music.musichallSong.PlayLyricInfo`
  / `GetPlayLyricInfo` 要传 `crypt:1, qrc:1, lrc_t:0, qrc_t:0, trans:1, roma:0`，
  `req.data.lyric` 返回十六进制密文；无逐字歌词的歌会返回占位密文或空内容。
- 密文不能用标准 DES/JCE：腾讯改了两个 S 盒与置换表，必须用定制 D-E-D 三重 DES 解密，
  去掉尾部零字节再 zlib 解压，从 QRC XML 的 `LyricContent` 属性取出歌词并还原 XML 实体。
  解压失败按没有逐字歌词处理，退回原有整行 LRC 链路，不要当成整体失败。
- QRC 格式是 `[行起始,行时长]文字(词起始,词时长)…`，与网易云 yrc 的「时间戳在前」
  相反，也靠这一点在 `LrcParser` 里区分；词文本里的空格要保留在词列表中，否则逐字拼回去会吞掉空格。
- 探测 `hasWordSync` 与选中取词共用 `qrcCache`（有上限、满即清），避免逐字探测后再取词重复
  请求与解密；解密与解析放 `Dispatchers.Default`，不要卡主线程。选中取词时的翻译仍用
  整行接口的结果，QRC 响应里的 `trans` 可能是罗马音而不是译文。

# QQ 搜索的两套字段名

- 搜索接口带 `new_json=1` 时，曲目字段是 `mid` / `name` / `album.mid` / `album.name`；
  不带时才是 `songmid` / `songname` / `albummid` / `albumname`。
  只认后者会让每条候选的 id 与标题都变成空串。
- 后果不是「搜索无结果」，而是「候选都在但全是空条目」：
  元数据匹配时回填的字段全是空串，取词时拿空 songmid 去请求，接口返回 `retcode:1101`，
  界面上就表现成「该条目没有可用歌词」。
- 因此解析时要两套字段都认，并且丢掉 id 或标题为空的条目。
- 歌词同样有两条路：`fcg_query_lyric_new.fcg` 给明文 LRC（带 `nobase64=1`），
  `musicu.fcg` 的 `GetPlayLyricInfo` 给 base64（POST，参数名是 `songMID`）。
  前者失效时退回后者，解出来不以 `[` 开头的一律当失败。
- 两个接口都可能套一层 JSONP 回调，解析前先按首个 `{` 到最后一个 `}` 截出 JSON。
