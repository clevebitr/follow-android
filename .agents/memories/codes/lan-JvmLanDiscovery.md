# 网卡选择与组播

- Follow 发现使用 JmDNS，服务类型固定 `_follow._tcp.local.`，TXT 记录包含 `id`、`name`、`platform`、`proto`；
  中文设备名依赖 TXT 的 UTF-8 编解码，不要改成纯 ASCII 名称。
- JmDNS 注册与扫描都绑定选定的 IPv4 网卡；Android 上需要持有 `WifiManager.MulticastLock`，
  扫描完成后在 `finally` 里关闭临时 JmDNS 并释放锁，否则部分机型收不到组播响应且持续耗电。
- 扫描不能调用阻塞式 `list(type)`，否则超时前一直阻塞在解析线程；只用 `addServiceListener` 并在 `serviceAdded`
  中调用 `requestServiceInfo`，等待超时后取 `serviceResolved` 收集的设备。
- JmDNS 会从缓存重复发出缺少 TXT 记录的 `serviceResolved` 事件（`getTextString()` 为空，`id`/`name`/`platform` 均为 null），
  绝对不能用 `info.name`（实例名）回退充当 `id` 或设备名，否则会把本机广告当成另一台设备并产生重复条目；
  解析设备时必须要求 `id` 与 `proto` 属性存在且非空，缺失时直接忽略该事件。
- 网卡选择不能只连 `8.8.8.8` 取默认路由：手机双网时可能选到蜂窝或 VPN。实现先遍历接口，
  跳过 `rmnet`/`ccmni`/虚拟网桥等名字，优先站点本地 IPv4 与非点对点接口，最后才回退默认路由。
- SSDP 搜索同时发送 MediaRenderer 与 AVTransport 两个目标，`LOCATION` 去重后并发读取设备描述；
  描述请求必须设置 2 秒左右超时，否则一个无响应设备会把整个扫描拖到 15 秒。
- 设备描述 XML 用正则匹配时必须把标签边界写成 `(?:\s[^>]*)?>`，排除前缀相同的标签，
  否则 `<serviceList>` 或 `<serviceType>` 会被误当成 `<service>` 块，导致找不到 AVTransport 控制地址。
- SSDP 接收循环要把 `soTimeout` 控制在 100ms 左右并在每轮检查协程取消，
  `fetchRenderer` 等挂起路径捕获异常时要重新抛出 `CancellationException`；否则关闭推送面板后仍会持有组播锁与套接字直到超时。
