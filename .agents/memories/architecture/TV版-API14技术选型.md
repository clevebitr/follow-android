# TV 版 API14 技术选型

## 背景

TV 版需要在 Android 4.0（API 14）等旧设备上运行，同时不改动现有手机与桌面的 KMP + Compose 主工程。
实现落在独立应用模块 `tvApp`，并在 `settings.gradle.kts` 中增加 `include(":tvApp")`。

## 结论与处置

### 构建与依赖

- AGP 9.4 自带 Kotlin 编译，`tvApp` 只应用 `com.android.application`，不再套 Kotlin Android 插件；
  Java 与 Kotlin 字节码目标均为 1.8。
- 运行时依赖只有 `kotlin-stdlib:2.4.21`；测试依赖 JUnit 4 与 `org.json:json:20240303`。
  `org.json` 在 Android 设备上由系统提供，JVM 单测需要显式依赖实现。
- `minSdk 14`、`compileSdk 37`、`targetSdk 35`：满足应用商店最低目标要求并避开 API 36+ 预测返回手势的
  lint 检查，compileSdk 与 targetSdk 的差值保留为 `OldTargetApi` 警告。
- 支持 `-PfollowVersionName/-PfollowVersionCode` 注入版本号，默认版本与安卓端一致；release 暂不开启混淆。
- 产物按 ABI 拆分：`splits.abi` 仅包含 `armeabi-v7a` 与 `arm64-v8a` 且关闭通用包；不能同时配置
  `ndk.abiFilters`，否则 AGP 9.4 会报 `Conflicting configuration`。后续原生 `.so` 放 `jniLibs/<abi>/`
  或 CMake 产物，即随对应拆分包打入；目前无 `.so`，两份包代码相同。

### 不引入现有跨平台依赖

- JmDNS 对旧系统行为不可控且需要额外依赖，改为手写 `MdnsWire` 与 `MdnsResponder`，
  只覆盖设备发现需要的 PTR、SRV、TXT、A 记录与查询解析。
- Ktor Server 依赖协程与较高的最低 API，TV 端只用 `ServerSocket` 实现推送服务的两个端点。
- 不使用 AndroidX 与 Compose，界面由平台经典 View 拼装；用 `Handler` 与 `ExecutorService` 代替协程。
- 存储使用 JSON 文本文件而非 SQLite，避免引入数据库依赖；写入采用临时文件改名保证完整。

### 兼容与代价

- 自研 mDNS/HTTP 必须与手机、桌面端的 JmDNS/Ktor 实现保持一致的服务名、TXT 字段、端口、路径与状态码；
  开发期曾用临时 JmDNS 客户端与 HTTP 冒烟核验，脚本未入库。
- 旧系统风险集中在 TLS 1.2 与 `MediaPlayer` 对分片 m4a 的支持，需真机确认后再决定降级路径。
- 相关约束见 `.agents/docs/tv-version.md` 与 `.agents/memories/codes/tv-API14与网络客户端.md`。
