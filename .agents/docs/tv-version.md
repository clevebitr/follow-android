# TV 版（Android 4.0）架构

## 综述

TV 版是面向 Android 4.0（API 14）设备的独立变种，以独立模块 `tvApp` 交付，应用包名为 `dev.follow.tv`。
界面只使用平台经典 View（`LinearLayout`、`ListView`、`TextView` 等）与 Kotlin 编写，不依赖 AndroidX、Compose、
Ktor、JmDNS 与协程库，运行时第三方依赖只有 `kotlin-stdlib`。

功能范围为「完整曲库核心版」：接收手机与桌面端的局域网推送并确认导入、浏览曲库与歌单、在线解析并播放哔哩哔哩曲目、
显示整行歌词与翻译、手动选择歌词、按曲目调整歌词偏移、导入哔哩哔哩链接、匹配并自动获取元数据、设置（推送接收开关与缓存清理）。
不包含悬浮歌词、媒体通知、WebDAV 同步、备份、账号、统计、趋势榜、DLNA 投送，也不提供推送发送端界面。

## 目录

- 模块与分层
- 数据与文件布局
- 局域网推送与设备发现
- 与手机/桌面端协议的关系
- 在线解析、缓存与播放
- 歌词与元数据
- 界面与方向键操作
- 前台生命周期与接收开关
- API 14 约束与构建配置
- 已验证与未验证项

## 细节

### 模块与分层

- `core/`：模型与存储结构 `Models.kt`、JSON 编解码 `JsonCodec.kt`、链接识别 `BilibiliLinks.kt`、
  推送载荷与合并规则 `LanPush.kt`、行级歌词解析 `LrcParser.kt`、查询词与文本归一化 `LyricQueryBuilder.kt`、
  `TextMatch.kt`、`ArtistNames.kt`。均为纯 Kotlin 或仅依赖 `org.json` 的纯函数。
- `storage/TvStorage.kt`：应用私有目录下的 JSON 读写与缓存路径，见下一节。
- `net/`：`HttpLite.kt` 基于 `HttpURLConnection` 的同步请求；`BilibiliClient.kt` 解析视频、音轨与字幕；
  `LyricsRepository.kt` 对接网易云与 QQ 音乐的歌词、搜索候选与封面；`TrackMetadataRepository.kt` 获取曲风、标签、BPM 与语种。
- `push/`：`HttpPushServer.kt` 纯 `ServerSocket` 的推送端点；`MdnsResponder.kt` 手写 DNS wire 响应与公告；
  `PushReceiver.kt` 管理服务启停、组播锁与状态回调。
- `playback/TvPlayer.kt`：平台 `MediaPlayer` 播放、队列与音频缓存下载。
- `ui/MainActivity.kt`：唯一 Activity，多屏状态机与歌词选择、歌词偏移、元数据、推送确认覆盖层；`ui/CoverLoader.kt`：封面内存与磁盘缓存。
- `AppController.kt`：状态与业务入口，持有曲库、设置、收件队列与播放器；公共方法经 `ExecutorService` 在后台执行，
  结果统一用主线程 `Handler` 写回界面；界面回调集合为 `AppListener`。

### 数据与文件布局

- 根目录为 `filesDir/follow-tv`，全部为 UTF-8 JSON 文本：
  `library.json` 保存曲库与歌单，`settings.json` 保存接收开关与设备标识，
  `lyrics/<曲目 id>.json` 保存歌词，`covers/` 为封面缓存，`audio-cache/` 为音频缓存。
- 曲目 id 与文件名做字符白名单处理并附加哈希后缀，避免特殊字符与重名；
  音频缓存固定为 `audio-cache/<曲目 id>.m4a`。
- 曲库、设置与歌词写入先写同目录 `.tmp` 再改名；改名失败时删除旧文件重试，仍失败则直接覆盖写入并清理临时文件，
  避免留下半截 JSON。
- 首次读取设置时若 `deviceId` 为空，生成 32 位十六进制随机值并保存，用于 mDNS 实例名与设备去重。
- `TvTrack` 只保存元数据与来源页链接，不保存音频直链；`localAudioPath`、`pendingSource` 字段保留，
  其中待补源占位曲目不参与列表展示与推送匹配。

### 局域网推送与设备发现

- mDNS：监听 `224.0.0.251:5353`，服务类型 `_follow._tcp.local.`，实例名与主机名均为
  `follow-<设备 id 前 16 位>`，TXT 记录包含 `id`、`name`、`platform`、`proto=1`，TTL 120。
  响应支持 `_services._dns-sd._udp.local.`、服务类型 PTR、实例 SRV/TXT 与主机 A 查询，
  答案按需附带 Additional 记录；解析查询时兼容压缩指针与末尾点并忽略 QR=1 的响应报文。
  启动后立即公告，1 秒后再次公告，之后每 60 秒定期公告。实现细节见 `.agents/memories/codes/tv-mDNS响应器与HTTP服务.md`。
- HTTP：从 47831 起依次尝试 10 个端口绑定 `0.0.0.0`；`GET /follow/info` 返回设备信息 JSON，
  `POST /follow/push` 接收载荷。请求体上限 1MB（有长度先判长度，无长度按块读到 EOF 并累计判断）；
  状态码覆盖 200、400、403、404、405、413、429、500，响应统一为 JSON 并以 `Connection: close` 关闭。
- 载荷模型与手机/桌面端一致：`version`、`senderName`、`tracks`、`playlist`；歌单推送以 `playlist.tracks` 为准。
  版本高于 1、条目为空或超过 500 首、字段超长（文本 300 字符、歌单名 120、简介 1000、链接 2048）均拒绝。
- 收到合法载荷后进入待确认队列，队列上限 8 条，已满时 `onPush` 返回 false 并回 429。
  界面以全屏覆盖层展示发送方、来源地址与曲目清单，由用户选择「接收」或「拒绝」。
- 接收合并规则与手机端一致：优先按 `bvid` 或来源页匹配已有曲目，其次按归一化标题与艺人匹配可播放曲目；
  歌单推送新建歌单并保留顺序、去重 id；无来源链接的条目保存为待补源占位并计数；
  全部条目被拒绝时不写入数据。
- 接收开关默认关闭；设备名取 `Build.MODEL`，为空时使用 `Android TV`；`platform` 固定为 `Android TV`。

### 与手机/桌面端协议的关系

- 手机与桌面端的内嵌服务、发现实现见 [lan-push.md](lan-push.md)。TV 端沿用同一套 JSON 载荷字段、
  端点路径、端口起点与服务类型，因此两端可互相发现并向 TV 推送。
- 区别在于实现层：手机/桌面端使用 Ktor Server 与 JmDNS（含 DLNA 媒体代理），TV 端用 `ServerSocket`
  与手写 mDNS 响应器，只实现发现与推送接收所需的最小记录与状态码；不提供 `/dlna/audio/{token}` 与 DLNA 投送，
  也没有发送端扫描与投送界面。
- TV 端数据独立存放在 `filesDir/follow-tv`，不与手机端的 `filesDir/follow` 数据库互通。

### 在线解析、缓存与播放

- `BilibiliClient.resolve` 从分享文案、短链或 BV/av 号解析视频：先跟随 `b23.tv` 短链跳转，
  再依次请求 `x/web-interface/view`、`x/player/playurl`（`fnval=4048&fourk=1`）；解析流程还会请求
  `x/player/v2` 取站内字幕地址，当前尚未使用该地址。
- 音轨优先选择 AAC（`mp4a`）与 FLAC，避开 TV 解码兼容性较差的杜比 `ec-3`，其它编码作为保底；
  没有 `dash` 时退回 `durl` 第一条。封面地址统一升级为 https。
- 播放队列为当前曲库或歌单上下文中的可播放曲目，支持上一首、下一首、播放/暂停与前后 10 秒跳转；
  本地路径存在时直接播放本地文件，在线曲目本地缓存缺失时按 `pageUrl` 解析并下载。
- 在线曲目先下载到 `audio-cache/<id>.m4a`（临时 `.part` 改名），下载请求带桌面 Chrome UA 与哔哩哔哩 Referer，
  之后以 `MediaPlayer.setDataSource(file.absolutePath)` 与 `prepareAsync()` 本地播放，不保留直链；
  进度每 500 毫秒由主线程 `Handler` 回调；有下一首时在播放结束后自动切换，已是最后一首则停在末尾。
- 解析、下载与播放通过递增的 `requestToken` 防止切歌后的旧结果写回界面；错误转成中文提示并释放播放器。
- 本地音频字段 `localAudioPath` 已有模型与播放支持，但尚未提供导入界面。

### 歌词与元数据

- 仅处理整行 LRC 与翻译，不解析逐字歌词，不做 QRC 解密；`LrcParser` 支持标准时间标签、`[offset:]` 与译文合并。
- 自动匹配顺序为本地缓存、按标题生成的查询词、网易云、QQ 音乐；网易云搜索主用 `/api/cloudsearch/pc`，
  失败回退 `/api/search/get`，用互斥锁与 400 毫秒间隔串行节流；QQ 先取 `fcg_query_lyric_new.fcg`，
  再回退到 `musicu.fcg` 的 `PlayLyricInfo`。
- 匹配候选按标题相似度与时长差打分；歌词需至少 4 行，曲目时长已知时末行时间与曲目时长之差不超过
  20 秒与时长两成中的较大值；结果写入 `lyrics/` 缓存，播放页「选择歌词」可手动搜索并替换缓存。
- 播放页歌词展示当前行前后各两行，当前行加粗放大并高亮，当前行与下一行可显示译文；歌词时间 = 播放位置 - 曲目偏移。
- 歌词偏移按曲目保存，支持粗调（±0.5/0.1 秒）、细调（±5/10 毫秒）、手填毫秒与重置，范围 ±60 秒；
  偏移覆盖层调整后立即生效并写入 `library.json`，重启与换曲后沿用。
- 元数据匹配覆盖层用同一套候选搜索（依次查询网易云与 QQ，单家失败不影响另一家），选中后回填标题、艺人、专辑、
  封面与时长，删除旧歌词缓存并在当前曲目上立即重取歌词，同时更新播放队列中的曲目副本但不中断播放。
- 音乐标签由 `TrackMetadataRepository` 匹配候选后读取网易云音乐百科与 QQ 详情，合并曲风、标签、BPM 与语种；
  播放开始时自动补取一次，元数据覆盖层也可手动刷新并展示结果。

### 界面与方向键操作

- 单 Activity 多屏：`LIBRARY`（曲库与本地筛选）、`PLAYLISTS`（歌单列表）、`PLAYLIST_DETAIL`（歌单详情）、
  `PLAYER`（播放与歌词）、`SETTINGS`（接收开关、设备信息、清空缓存与存储路径）。
- 曲库与歌单列表使用 `ListView` + `BaseAdapter` 并持有焦点；按确认键播放或进入，按右方向键或菜单键弹出曲目/歌单操作
  （播放、加入歌单、匹配元数据、移除；歌单支持重命名、删除与播放全部）。
- 顶部操作栏为可聚焦按钮；播放页顶栏提供返回、选择歌词、歌词偏移、元数据与曲库入口；返回键按层级退回
  （覆盖层、播放页、歌单详情、歌单/设置、曲库），收到推送确认层显示期间返回键不关闭。
- 界面使用深色渐变背景、圆角面板卡片、焦点描边按钮与自定义进度条；右下角常驻 TV 徽章，应用图标与横幅也使用安卓端四条声波 logo 并在右下角带 TV 徽章。
- 文本输入与确认使用平台 `AlertDialog` 与 `EditText`；提示使用 `Toast`；界面锁定横屏，主题为 Holo 深色。
- 收到推送确认、元数据、歌词选择与歌词偏移使用 `FrameLayout` 覆盖层叠在内容之上，覆盖层随状态刷新重建。

### 前台生命周期与接收开关

- `MainActivity.onStart/onStop` 通知 `AppController.setForeground`；`onDestroy` 调用 `shutdown` 停止推送、播放与线程池。
- `PushReceiver` 只在 `foreground && receiveEnabled` 时启动 HTTP 服务与 mDNS 响应器并持有 `WifiManager.MulticastLock`；
  任一条件不满足时在单线程控制线程依次停止两者并释放组播锁。
- 期望状态用锁保护并带版本号，控制线程循环比较版本，避免连续切换前后台或开关时旧状态覆盖新状态。
- 本地 IPv4 优先站点本地地址与非点对点接口，跳过 `rmnet`、`ccmni`、`tun`、`docker`、`virbr` 等虚拟/蜂窝网卡与回环、
  链路本地地址；找不到时用 `DatagramSocket.connect` 探测默认路由地址作为保底。
- 服务状态变化经主线程回调 `PushStatus`，设置页显示监听地址、端口或错误原因；后台或锁屏后服务停止，TV 需保持应用在前台。

### API 14 约束与构建配置

- 仅用 API 14 可用的平台与 JVM API：字符集用 `Charset.forName("UTF-8")`，不使用 `StandardCharsets`、
  `java.nio.file`、`java.util.Base64`、`java.util.function`/stream、`java.time`；布局间距用 `rightMargin`，
  不用 `marginEnd`；返回键覆写 `onBackPressed`。
- `tvApp/build.gradle.kts` 使用 AGP 9.4 内置 Kotlin 编译，不应用 Kotlin Android 插件；`minSdk = 14`、
  `compileSdk = 37`、`targetSdk = 35`，Java 与 Kotlin 字节码目标均为 1.8。
- 依赖只有 `kotlin-stdlib:2.4.21`；测试依赖 JUnit 4 与 `org.json:json`（单测环境需要 `org.json` 实现）。
- `targetSdk = 35`：满足应用商店最低目标版本要求，避开 `ExpiredTargetSdkVersion`；同时避开 API 36+ 的
  预测返回手势检查 `GestureBackNavigation`（当前返回键实现仍走 `onBackPressed`）。compileSdk 37 与 targetSdk 35
  的差值会保留一条 `OldTargetApi` 警告。
- 图标与横幅使用多密度 PNG（`mipmap-*` 与 `drawable-*`），不依赖 API 21+ 矢量绘制；应用图标与横幅右下角带 TV 徽章。
- 清单声明 INTERNET、ACCESS_NETWORK_STATE、ACCESS_WIFI_STATE、CHANGE_WIFI_MULTICAST_STATE 权限，
  `android:usesCleartextTraffic="true"`（API 23+ 生效），launcher 与 leanback launcher 双入口，banner 适用于 API 21+。
- 版本号支持 `-PfollowVersionName/-PfollowVersionCode` 注入，默认值与安卓端一致。

### 发布与 CI

- `androidApp` 与 `tvApp` 共用同一套发布签名 Secrets：`FOLLOW_KEYSTORE_BASE64` 还原到
  `androidApp/keystore/follow-release.jks`，口令与环境变量 `FOLLOW_KEYSTORE_PASSWORD`、`FOLLOW_KEY_ALIAS`
  保持一致；本地构建可用 `-PfollowDebugSigning=true` 交调试签名验证 release 流程，缺少密钥时为未签名包。
- TV 版启用 ABI 拆分：只生成 `armeabi-v7a`（32 位 ARMv7）与 `arm64-v8a`（64 位 ARMv8）两个 APK，
  不产出通用包。当前没有原生 `.so`，两份包代码相同，仅 ABI 筛选元数据不同；后续加入原生库时，
  按 `tvApp/src/main/jniLibs/<abi>/` 或 CMake 构建产物放入对应 ABI 目录即可被拆分包自动收录。
- debug 工作流在调试标签（`vX.Y.Z-d`）下同时构建手机与 TV 调试包，产物命名为
  `follow-<版本>-<短哈希>-d.apk`、`follow-tv-<版本>-<短哈希>-armeabi-v7a-d.apk` 与
  `follow-tv-<版本>-<短哈希>-arm64-v8a-d.apk`，上传到同一 artifact 与 prerelease。
- release 工作流的 Android 任务同时构建手机与 TV 正式 APK，产物命名为
  `follow-<版本>-<短哈希>-r.apk`、`follow-tv-<版本>-<短哈希>-armeabi-v7a-r.apk` 与
  `follow-tv-<版本>-<短哈希>-arm64-v8a-r.apk`。
- 单元测试工作流运行 `:shared:testAndroidHostTest` 与 `:tvApp:testDebugUnitTest`，并执行 `:tvApp:lintDebug`。

### 已验证与未验证项

已验证：

- `:tvApp:lintDebug` 通过（0 errors，仅剩 `OldTargetApi`、清单属性低版本不生效、Gradle 依赖版本提示等 warning）。
- 单元测试 7 个测试类共 44 项通过：`CoreTest`（载荷编解码与校验、歌单合并占位、曲库 JSON 与新增字段、LRC）、
  `LanPushEdgeTest`（歌单与字段边界、去重、id 冲突）、`LrcParserEdgeTest`（多时间戳、offset、翻译 800ms 边界）、
  `HttpLiteTest`（本地 HTTP 模拟服务与非法 URL）、`TrackMetadataParserTest`（网易云百科与 QQ 详情解析）、
  `HttpPushServerTest`（info/push 状态码 200/400/403/404/405/413/429）、
  `MdnsWireTest`（名称编解码、压缩指针、查询解析、TXT/SRV/PTR/A 记录与响应结构）。
- 开发过程中用真实 JmDNS 3.6.5 客户端验证 mDNS 响应可解析出实例名、端口、地址与中文 TXT。
- Android API 37 模拟器（1920x1080 / density 320，模拟 TV 逻辑尺寸 960x540dp）实测：
  设置页开启接收后显示监听 `10.0.2.15:47831`；`/follow/info` 与 `/follow/push` 返回正确 JSON；
  收到推送弹出全屏确认层并显示来源、曲目与缺链接提示；接受后曲目入库并持久化、歌单推送新建歌单并复用已有曲目、缺链接条目为待补源；
  在线曲目 `BV1dp421Z7U5` 解析并缓存为约 12.5MB 的 `.m4a` 后由 `MediaPlayer` 播放；
  网易云整行歌词自动匹配并随进度高亮；暂停按钮生效；按 Home 退后台后端口停止响应，重新回到前台后恢复监听。
- `:tvApp:assembleDebug` 与 `:tvApp:assembleRelease -PfollowDebugSigning=true` 均产出两个 ABI 拆分包：
  `tvApp-armeabi-v7a-<variant>.apk` 与 `tvApp-arm64-v8a-<variant>.apk`。

未验证与已知缺口：

- 尚未在 Android 4.0（API 14）真机或模拟器运行；系统 TLS 对现代 HTTPS 接口（B 站/网易云/QQ）与
  `MediaPlayer` 对分片 m4s 缓存 `.m4a` 的兼容性仍未知，失败时需要在真机验证后决定降级方案。
- 实体电视遥控器焦点走查未做；模拟器验证了触摸、方向键下移与 HOME/返回生命周期。
- 本地音频文件导入界面未实现；元数据匹配覆盖层的真实联网交互与实体遥控输入未测（底层搜索/回填逻辑已实现）。
- 后续计划加入原生库；当前尚无 `.so`，所以两个 ABI 拆分包内容相同，尚未验证含原生库时的 ABI 打包行为。
- 在线曲目已有缓存文件时不会再解析补齐封面；首次解析时会补齐曲库缺失的封面、时长与专辑。
- TV 端只作为接收播放端，不包含 DLNA 投送、推送发送端、通知、悬浮歌词、同步等手机/桌面功能。
