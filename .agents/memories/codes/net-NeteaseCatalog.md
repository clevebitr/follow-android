# 接口字段与专辑解析

- 歌手专辑 `api/artist/albums/{id}?limit&offset` 返回 `hotAlbums`（id、name、picUrl、
  publishTime、size、artists）与 `more`；歌手歌曲 `api/v1/artist/songs?id&offset&limit&order=hot`
  返回 `songs`、`total`、`more`；专辑详情 `api/v1/album/{id}` 返回 `album` 与 `songs`。
- 字段名不统一：歌曲列表接口用旧名 `duration` / `artists` / `album`，
  专辑详情接口用新名 `dt` / `ar` / `al`，解析时两种都认，按存在哪个取哪个。
- 所有图片地址都要过 `secureImageUrl()` 升 https；接口无音频地址，目录只作展示。
- 本地曲目只有专辑名，没有专辑 id：用 `NeteaseSearch.search(type=10)` 搜专辑，
  名称归一后相等优先，其次包含；艺人名对不上且名称只是部分匹配时放弃，
  宁可跳不到也不跳到同名翻唱专辑。解析结果由 `RemoteCatalogStore` 缓存。

# 分页与限流

- 专辑一页 30、歌曲一页 50，按 `offset = 已有条数` 翻页；`more` 缺失时以「本页满额」判断还有下一页。
- 列表按 id 去重后按页累加写回缓存；歌曲接口的 `total` 用于页面显示总数。
- 同一份目录不要一次拉全量：某歌手实测 589 首歌，一次拉完会让页面解析与写盘都变重。
