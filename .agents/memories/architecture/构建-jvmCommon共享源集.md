# 自定义共享源集

## 背景

Android 目标与桌面 JVM 目标都需要 JmDNS、SSDP 组播与 Socket 能力，不能放在 `commonMain`，也不希望复制两份实现。

## 结论与处置

### jvmCommonMain 共享源集

在 `shared/build.gradle.kts` 中创建 `jvmCommonMain`，令 `androidMain` 与 `desktopMain` 都依赖它，
把 `jmdns` 依赖与 `JvmLanDiscovery` 放在该源集。`createLanDiscovery` 的 actual 位于 `jvmCommonMain`，
由两个目标共同编译。

默认层级模板检测到显式 `dependsOn` 后会输出「Default Kotlin Hierarchy Template Not Applied Correctly」警告，
但实际编译与测试链路正常（`androidHostTest` 仍能访问共享层主代码）。若要消除警告，只能在关闭默认模板后手工补齐
`commonTest` 等全部层级，收益不大，因此保留警告。

### Ktor Server 在 Android 上运行

DLNA 代理与接收推送需要应用内 HTTP 服务；选择 Ktor Server CIO 引擎，与现有 Ktor 3.6.2 客户端保持同一版本。
`ktor-server-core` 与 `ktor-server-cio` 放入 `commonMain`，Android JVM 目标与桌面端共用；不引入 Netty 或 Jetty。
服务只在前台启动，端口冲突时向后尝试 9 个端口。

### Android 发布包规则

R8 发布包中 Ktor Server 会暴露两类问题：

- `io.ktor.util.debug.IntellijIdeaDebugDetector` 引用 `java.lang.management.ManagementFactory` 与 `RuntimeMXBean`，
  Android 上不存在，需要 `-dontwarn java.lang.management.**` 否则 `minifyReleaseWithR8` 直接失败。
- Ktor Server 通过 `ServiceLoader` 加载配置解析器与模块，需要保留 `io.ktor.server.**`；
  `androidApp/proguard-rules.pro` 已补上对应 keep 与 dontwarn。

### 组播锁平台差异

Android 部分机型必须持有 `WifiManager.MulticastLock` 才能稳定收到 mDNS/SSDP 响应，桌面端直接返回 null；
`acquireLanMulticastLock` 的 actual 分别位于 `androidMain` 与 `desktopMain`，扫描与广告结束时必须关闭。
