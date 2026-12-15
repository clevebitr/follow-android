# 缩略图与七天缓存

- 图片地址统一走 `imageUrlFor(url, sizePx)`：先 `secureImageUrl` 升 https；
  网易云图床（`music.126.net`）按需加 `param=WxH` 取缩略图，只有大图（播放页信息封面、
  专辑页封面）传 `thumbnailSizePx = null` 取原图；其他图床不支持缩放，只加版本号。
- 末尾附加 `ttl=<天数分桶>`，七天换一次地址，等于让图片库自然换键重新下载；
  Coil 会按容量淘汰旧文件，不需要自己清理。原地址已带 `param=` 时不再重复追加。
- 列表缩略图用 `ImageThumbSmall`（160），卡片与头像用 `ImageThumbMedium`（400），
  模糊背景用 `ImageThumbLarge`（640）；取色解码也走 400 缩略图，不下载原图。
- 新增图片请求时不要直接 `AsyncImage(model = rawUrl)`，一律经过 `imageUrlFor`，
  否则既没有七天过期也没有缩略图。
