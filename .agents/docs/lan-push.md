# 局域网推送与 DLNA 投送

## 综述

在 Android 与桌面端之间推送歌曲或歌单信息，并支持把单曲投送到同一局域网中的 DLNA 渲染器。
Follow 设备通过 mDNS（`_follow._tcp.local`）互相发现，推送内容经内嵌 HTTP 服务以 JSON 传输；
DLNA 设备通过 SSDP 发现，经 AVTransport 的 `SetAVTransportURI` 与 `Play` 控制，音频流由本机代理转发。

推送只携带标题、艺人、专辑与来源页面链接，不传音频文件与临时直链。
接收端必须由用户确认后才写入数据：单曲或多选曲目进入曲库，歌单新建歌单并保留顺序。
本功能为后续 TV 端导入歌曲复用同一套载荷与接收流程。

## 目录

- 分层与模块
- 设备发现
- 推送协议与接收规则
- DLNA 投送与媒体代理
- 状态中枢与前台生命周期
- 界面入口
- 设置项
- 边界与未实现

## 细节

### 分层与模块

- `core/LanPush.kt`：载荷模型、校验、载荷构建与接收合并纯函数。
- `lan/LanDiscovery.kt`、`lan/LanMedia.kt`、`lan/LanPushServer.kt`、`lan/DlnaControl.kt`、`lan/LanMediaProxy.kt`：
  发现接口、Range 解析、Ktor 内嵌服务、AVTransport SOAP 与本地媒体响应。
- `shared/src/jvmCommonMain/.../lan/JvmLanDiscovery.kt`：JmDNS 与 SSDP 的 JVM 共享实现，Android 与桌面端复用。
- `platform/LanMediaFiles.kt`（androidMain / desktopMain）：本地音频长度、MIME 与范围读取。
- `data/LanPushStore.kt`：接收开关与本机随机设备标识，存入 `kv` 表。
- `ui/state/FollowLanHost.kt`、`ui/state/FollowLanActions.kt`、`ui/state/LanUiState.kt`：状态、宿主、发送与接收动作。
- `ui/library/PushPanelSheet.kt`、`ui/library/IncomingPushSheet.kt`、`ui/settings/SettingsLanGroup.kt`：界面；推送与互联共用同一张设置分组与状态展示。
- Android 侧额外声明 `ACCESS_WIFI_STATE` 与 `CHANGE_WIFI_MULTICAST_STATE`，扫描与广告期间持有 WifiManager 多播锁。

### 设备发现

- Follow 设备在接收开关开启且应用前台时注册 mDNS 服务，TXT 记录包含 `id`、`name`、`platform`、`proto`；
  扫描端按 `proto` 校验版本并过滤本机设备。
- DLNA 设备经 SSDP 向 `239.255.255.250:1900` 发送 MediaRenderer 与 AVTransport 两种搜索目标，
  读取设备描述 XML，定位含 `AVTransport` 的 service 与其 `controlURL`。
- 网卡选择优先站点本地 IPv4 与非点对点接口，跳过蜂窝（`rmnet`/`ccmni` 等）、虚拟网卡与本地回环，
  避免组播误走流量或容器网桥；组播锁只覆盖单次广告或扫描。
- 扫描在推送面板打开时进行，mDNS 与 SSDP 并发、约 2.6 秒超时；关闭面板会取消尚未完成的扫描，
  SSDP 接收循环每 100ms 检查协程取消，文件名正则与组播细节见代码级记忆。

### 推送协议与接收规则

- 端点：
  - `GET /follow/info`：返回本机设备信息；
  - `POST /follow/push`：接收载荷，请求体上限 1MB（无长度请求按块读取到上限）、最多 500 首；
    待确认队列满 8 条返回 429。
  - `GET`/`HEAD /dlna/audio/{token}`：DLNA 媒体代理。
- 接收开关关闭时 `/follow/push` 返回 403；载荷版本高于当前支持、字段超长、曲目列表为空或格式错误返回 400。
- 歌声/歌单载荷中的每条曲目包含 `title`、`artist`、`album`、`pageUrl`、`bvid`；
  `bvid` 为空但 `pageUrl` 为哔哩哔哩链接时仍可解析，`pageUrl` 为空且无 `bvid` 时接收端创建 `pendingSource` 占位条目。
- 接收合并按来源链接（`bvid` 或 `pageUrl`）或归一化标题与艺人复用已有曲库曲目；
  单曲推送只补充曲库，歌单推送新建歌单并保留条目顺序，全部拒绝时不写入任何数据。
- 收到推送后进入待确认队列，界面逐条展示发送方、条数与曲目清单，由「接收 / 拒绝」明确操作。

### DLNA 投送与媒体代理

- 仅单曲推送提供 DLNA 投送入口；歌单或多选推送时 DLNA 设备行禁用并标注仅支持单曲。
- 投送前先确认可播放源：本地曲目直接使用本地 URI，在线曲目若没有有效直链会先解析并写入短期直链缓存，
  解析失败不发送 SOAP 指令，直接提示用户。
- 媒体地址为 `http://<本机局域网地址>:<端口>/dlna/audio/<随机令牌>`，令牌只在本次进程会话内映射曲目 id。
- 代理优先使用本地音频或音频缓存文件并自行处理 Range：长度已知时返回 200/206/416 与 `Content-Range`；
  在线曲目转发客户端的 Range 头与上游的 `Content-Length`/`Content-Range`，按哔哩哔哩音轨需要补 Referer 与 Cookie；
  已知直链失败时重新解析一次，新直链写入短期缓存。
- DIDL-Lite 元数据包含标题、艺人与 MIME；本地音频 MIME 从 Android ContentResolver 或文件扩展名推断并归一化，
  在线音轨默认 `audio/mp4`。

### 状态中枢与前台生命周期

- `FollowLanHost` 串行同步内嵌服务与广告：应用前台且接收开关开启时启动 HTTP 服务并注册 mDNS；
  开关关闭或退到后台时停止服务、撤广告并清空媒体令牌表。
- DLNA 投送与互联配对通过 `ensureServer` 按需拉起内嵌服务，不注册 mDNS；媒体令牌只在本次前台会话内有效。
- 推送载荷入库统一走状态中枢的 `applyLanPushPayload`，接收确认、互联推送、拉取歌单与接管播放共享同一份合并与持久化逻辑。
- Android 在 `MainActivity.onStart/onStop` 通知前台状态；桌面端随 `DesktopApp` 组合进入前台、退出前
  `DesktopShutdown` 在 IO 线程停止 LAN 服务再关闭数据库。
- 收到推送或发送结果一律经状态中枢写回，服务回调线程通过主作用域投递，避免在 Ktor 工作线程直接改界面状态。
- 发送结果、解析失败与 SOAP 失败通过底部提示条展示，原因尽量转换为中文说明。

### 界面入口

- 曲库长按曲目进入多选后，动作条新增「推送到…」，支持多选批量推送。
- 歌单卡片长按弹出操作面板、卡片更多菜单与歌单详情更多菜单都提供「推送到…」。
- 解析歌曲面板的操作区新增「推送到…」，关闭导入面板后打开推送面板。
- 推送面板展示推送摘要、扫描进度、Follow 设备分组与 DLNA 设备分组，支持重新扫描；
  发送中禁用其他设备行，完成后显示已发送标记。

### 设置项

- 设置页「局域网互通」分组中提供「允许推送歌曲/歌单到本设备」开关，与互联共用本机监听地址、权限入口与状态展示。
- 设置持久化在数据库 `kv` 表，首次读取生成随机设备标识用于 mDNS 去重。

### 边界与未实现

- 局域网内不做账号鉴权与加密，依赖同一局域网内可互信；仅在前台运行接收服务，不常驻后台。
- 未接收的网络来源不做主动防护；不要把推送端口暴露到公网。
- 歌单推送中的占位条目不会自动联网补全元数据，需用户在曲库导入对应链接认领。
- TV 端可作为后续独立客户端复用 `LanPushPayload` 与 `/follow/push` 协议。
