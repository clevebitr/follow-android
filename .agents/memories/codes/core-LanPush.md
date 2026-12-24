# 协议与导入规则

- 推送载荷只携带标题、艺人、专辑、`pageUrl` 与 `bvid`，不携带音频直链与封面地址：
  直链带时效且绑定来源页，接收端需要按链接自行解析。载荷版本高于当前支持或字段超长时拒绝。
- 单首或多选曲目推送时顶层 `tracks` 生效；歌单推送时 `playlist.tracks` 生效并忽略 `tracks`，
  接收端统一通过 `LanPushPayload.items` 读取实际条目。
- 接收合并先按 `bvid`、再按 `pageUrl`，最后按归一化标题与作者匹配可播放曲目；
  占位曲目不参与匹配，避免两条占位互相顶替。匹配命中的曲目直接复用 id，不重复写入。
- 歌单推送新建一张普通歌单（`pendingMetadata = false`），条目顺序按载荷保留并去重；
  单曲推送不新建歌单。所有条目被拒绝时不写入任何数据。
- 曲目无 `pageUrl` 且无 `bvid` 时生成 `pendingSource = true` 的占位条目，只保留元数据；
  新曲目 id 优先用 `bvid`，否则用带种子前缀的 `lan-<seed>`，冲突时追加序号。
- 解析与校验在 `decodeLanPushPayload` 中完成，失败返回 null；合并只做增量返回，持久化由状态中枢负责。

# 跨端默认值省略兼容

- kotlinx.serialization 默认不编码等于默认值的字段，旧版手机/桌面端发送的 `LanPushPayload` 会省略 `version`；
  TV 端用 org.json 手写解析若把缺失 `version` 当非法，会把所有手机端推送拒成 400。两端口径必须一致：
  `version` 缺失按当前 `LAN_PUSH_PROTOCOL_VERSION` 处理，显式 0、负数或高于支持的版本才拒绝。
- 共享层 `LanPushJson` 已开启 `encodeDefaults = true`，后续发送端显式携带 `version` 等默认字段；
  但接收端仍需兼容省略默认值的旧客户端。
