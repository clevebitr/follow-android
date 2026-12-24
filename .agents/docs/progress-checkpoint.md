# 进度断点：TV 版初版

## 综述

记录 Android 4.0（API 14）TV 版第一阶段的完成情况与剩余风险，便于后续继续或交接。

- 分支 `main`，基线提交 `97bb087`（局域网推送修复）；TV 初版改动包含新增 `tvApp` 模块、
  `settings.gradle.kts`、CI 工作流与 `.agents` 文档/记忆，已按提交规范组织（完成验证后提交）。
- 技术口径：独立 `tvApp` 模块（`dev.follow.tv`，`minSdk 14`、`targetSdk 35`、`compileSdk 37`），
  平台经典 View + Kotlin，仅依赖 `kotlin-stdlib` 与平台 `org.json`；不引入 AndroidX、Compose、Ktor、JmDNS、协程库。
- 功能口径：完整曲库核心版——局域网推送接收与确认导入、曲库/歌单浏览与播放、在线解析并缓存播放、
  整行歌词与翻译、导入 B 站链接、元数据匹配、本地筛选、设置与缓存清理；去除悬浮歌词、通知、WebDAV、备份、账号、统计/趋势等。
- 推送兼容层：纯 `ServerSocket` HTTP 服务 + 手写 mDNS 响应器，复用现有 `LanPushPayload` JSON 协议、
  `_follow._tcp.local.`、端口 47831 起、`/follow/info`、`/follow/push`，与手机/桌面端互通。

## 已完成

- 工程：`settings.gradle.kts` 引入 `:tvApp`；`tvApp/build.gradle.kts` 使用 AGP 9.4 内置 Kotlin，
  `minSdk 14`、`targetSdk 35`、Java/Kotlin 目标 1.8，支持版本注入与共用发布签名配置（`-PfollowDebugSigning=true` 可调试签名）。
- 清单与资源：网络/组播锁权限、launcher 与 leanback launcher 双入口、`tv_version` 深色 Holo 主题、
  `drawable-*/tv_banner.png` 多密度横幅、`tv_row_background.xml` 状态选择器。
- 代码位于 `tvApp/src/main/kotlin/dev/follow/tv/`：
  - `core/`：模型、组织者拆分、匹配、链接识别、`LanPush` 协议与合并规则、`JsonCodec`、`LrcParser`、`LyricQueryBuilder`。
  - `storage/TvStorage.kt`：`filesDir/follow-tv` 下 JSON 原子存储（曲库/设置/歌词/封面/音频缓存路径）。
  - `net/HttpLite.kt`、`BilibiliClient.kt`、`LyricsRepository.kt`：HttpURLConnection 客户端、B 站解析与网易云/QQ 歌词搜索。
  - `push/MdnsResponder.kt`、`HttpPushServer.kt`、`PushReceiver.kt`：手写 mDNS 响应/公告、HTTP 推送端点与 Android 启停管理。
  - `playback/TvPlayer.kt`：平台 `MediaPlayer` 队列播放，在线曲目解析并缓存为 `audio-cache/<id>.m4a` 后播放。
  - `AppController.kt`、`ui/MainActivity.kt`、`ui/CoverLoader.kt`：状态中枢、全平台 View 界面、曲库/歌单/播放/歌词/设置/推送确认/元数据匹配。
- 文档：`.agents/docs/tv-version.md`、`.agents/docs/app-architecture.md` 增补；代码级记忆
  `tv-播放器缓存与旧系统限制.md`、`tv-mDNS响应器与HTTP服务.md`、`tv-API14与网络客户端.md` 与架构记忆
  `TV版-API14技术选型.md`，对应代码已加指针注释。
- CI：debug/release 工作流增加 `tvApp` 构建与两个 ABI（`armeabi-v7a` / `arm64-v8a`）拆分包命名上传，
  产物为 `follow-tv-<version>-<short>-armeabi-v7a-[dr].apk` 与 `follow-tv-<version>-<short>-arm64-v8a-[dr].apk`；
  test 工作流增加 `:tvApp:testDebugUnitTest` 与 `:tvApp:lintDebug`。

## 验证记录

- `:tvApp:lintDebug` 通过（0 errors，剩余警告为 OldTargetApi/清单低版本属性/依赖版本提示等）。
- 单元测试 6 个测试类 40 项通过：CoreTest、LanPushEdgeTest、LrcParserEdgeTest、HttpLiteTest、
  HttpPushServerTest、MdnsWireTest；另由子代理用真实 JmDNS 3.6.5 客户端验证了 mDNS 互操作（临时测试未入库）。
- `:tvApp:assembleDebug` 与 `:tvApp:assembleRelease -PfollowDebugSigning=true` 均成功，并产出
  `armeabi-v7a` 与 `arm64-v8a` 两个 ABI 拆分包（当前无 `.so`，两份包内容相同）。
- Android API 37 模拟器（`Medium_Phone`，调整为 1920x1080 / density 320 模拟 TV 960x540dp）实测：
  开启接收显示监听 `10.0.2.15:47831`；`/follow/info`、`/follow/push` 返回正确 JSON；
  收到单曲与歌单推送显示全屏确认层；接受后单曲入曲库、歌单新建并复用已有曲目、缺链接条目待补源；
  点击曲目完成在线解析、下载约 12.5MB 音频缓存并用 `MediaPlayer` 播放；网易云歌词自动匹配并随进度高亮；
  暂停/继续可用；Home 退后台端口停止响应、回前台恢复；曲库/歌单界面与导入链接弹窗正常打开。
- 现有共享层与 `androidApp`/`desktopApp` 未改动逻辑；本轮未重新打包手机/桌面端（仅验证 `:tvApp`）。

## 未完成与风险

1. **API 14 真机/模拟器未测**：目前仅 Android 37 模拟器验证。Android 4.0 上的系统 TLS（B 站/网易云等现代 HTTPS）
   与 `MediaPlayer` 对分片 `m4s` 缓存为 `.m4a` 的播放支持未知，可能 `media type not supported`；失败需考虑 HTTPS 兼容层/
   代理或换用可播放音轨/格式。
2. **实体遥控器未走查**：模拟器验证了触摸、DPAD_DOWN 与 HOME，未在真实电视遥控器上验证全部方向键路径与焦点恢复。
3. **产品缺口**：本地音频文件导入没有界面（模型与播放支持已有）；元数据匹配覆盖层的真实联网/遥控输入交互未人工走查；
   在线曲目已有本地缓存时不会重新解析补齐封面（首次解析会补齐封面、时长与专辑）。
4. **发版状态**：TV 改动尚未执行 `git push` 或打 TV 发布标签；后续需要生成 TV 调试/正式包时按仓库约定处理。

## 下一步候选

1. 在 Android 4.0 设备/可用的 API 14 模拟器安装 `tvApp`，重点验证 HTTPS 请求、在线缓存播放、组播锁与 mDNS 发现、休眠/前台 lifecycle。
2. 若旧系统 TLS/MediaPlayer 不兼容，补降级路径（例如 HTTPS 失败提示与重试、换音轨策略或服务端代理方案），并补对应记忆。
3. 如需完整本地曲库体验，补本地音频导入界面（API 14 无 SAF，可评估路径输入/外置存储扫描）。
4. 回归手机与桌面端构建/单测，按需推送 main 并打 TV 调试标签产出两份 TV ABI APK。
5. 后续引入 FFmpeg 等原生库时，将 `.so` 放入 `tvApp/src/main/jniLibs/<abi>/`（或 CMake 产物），
   现有 ABI 拆分只会把对应 ABI 的原生库打入对应包。

## 环境备忘

- 本机：Windows；项目 `F:/Projetcs/follow-windows/follow-android`；SDK `F:/runtime/android-sdk`；
  JDK 21（Android Studio/Gradle 可用）；Gradle wrapper 9.9.4，AGP 9.4.0，Kotlin 2.4.21。
- 模拟器：AVD `Medium_Phone`（Android 37.0 x86_64，Play Store 镜像），可用
  `%ANDROID_HOME%/emulator/emulator.exe -avd Medium_Phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect` 启动；
  `adb` 位于 `F:/runtime/android-sdk/platform-tools/adb.exe`。
- 模拟 TV 分辨率：`adb shell wm size 1920x1080 && adb shell wm density 320`（960x540dp）；测完用 `wm size reset`/`wm density reset` 还原。
- 宿主机 47831 端口可能被正在运行的桌面 Follow 占用；adb 转发换端口：
  `adb forward tcp:47832 tcp:47831` 后访问 `127.0.0.1:47832`。
- 本机多个虚拟网卡（VMware/VirtualBox/Hyper-V/ZeroTier/Radmin）；IPv4 选择跳过虚拟/蜂窝/回环地址。
