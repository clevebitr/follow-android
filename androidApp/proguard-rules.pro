# 应用与依赖的混淆收缩规则。
# kotlinx.serialization 的通用规则随依赖自带，这里只补充依赖未覆盖的项。

# 保留 Ktor 服务包并忽略 JDK 管理类缺失
# agents see: .agents/memories/architecture/构建-jvmCommon共享源集.md#Android发布包规则
# 内嵌 Ktor 服务通过 ServiceLoader 加载配置解析器与引擎组件，保留服务包避免发布包启动失败。
-keep class io.ktor.server.** { *; }
-dontwarn io.ktor.server.**
# Ktor 的调试器检测引用 JDK 桌面/管理类，Android 上没有这些类且运行时不进入该分支。
-dontwarn java.lang.management.**
