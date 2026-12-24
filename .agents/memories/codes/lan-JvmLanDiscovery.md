# 手写mDNS与本地网络权限

- 发现与广告改用自带 DNS wire 收发器（`MdnsWire`），不再用 JmDNS 收发组播：
  设备存在虚拟网卡 `vgate0`/VPN 时默认路由会让组播落到错误网络，JmDNS 只设地址无法纠正。
- 收发套接字显式绑定 Wi-Fi/以太网对应的系统网络（Android `ConnectivityManager` + `Network.bindSocket`），
  并设置 `MulticastSocket.networkInterface` 与按网卡 `joinGroup`；仅设置 `IP_MULTICAST_IF` 不足以对抗 VPN 路由。
- Android 17（API 37）起本地网络访问受 `ACCESS_LOCAL_NETWORK` 运行时权限保护，清单声明只是第一步；
  应用启动/开启开关/重新扫描时要通过 ActivityResultLauncher 申请，未授权时停止服务与扫描并在设置页给出授权入口。
- 广告线程回复 PTR/SRV/TXT/A 与 `_services._dns-sd._udp.local.` 查询，唯一记录带 cache-flush 位；
  忽略本机扫描查询，源端口非 5353 或带 QU 位的查询按单播回源。扫描缓存保留 120 秒，避免短暂丢包直接归零。
- 扫描仍每次新建临时套接字并在 `finally` 里关闭并释放组播锁；扫描结果与持久化已配对设备分开存储，
  已配对设备地址变化后写回设置。网卡选择优先 `preferredLanInterfaceName()` 返回的 Wi-Fi/以太网接口名，
  正则与默认路由只作兜底。
- SSDP 搜索发送 MediaRenderer 与 AVTransport 两个目标，`LOCATION` 去重后并发读取设备描述；
  描述请求必须设置 2 秒左右超时，否则一个无响应设备会把整个扫描拖到 15 秒。
- 设备描述 XML 用正则匹配时必须把标签边界写成 `(?:\s[^>]*)?>`，排除前缀相同的标签，
  否则 `<serviceList>` 或 `<serviceType>` 会被误当成 `<service>` 块，导致找不到 AVTransport 控制地址。
- SSDP 接收循环要把 `soTimeout` 控制在 100ms 左右并在每轮检查协程取消，
  `fetchRenderer` 等挂起路径捕获异常时要重新抛出 `CancellationException`；否则关闭推送面板后仍会持有组播锁与套接字直到超时。
