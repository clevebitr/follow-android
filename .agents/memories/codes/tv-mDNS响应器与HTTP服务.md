# 手写发现响应器与公告

- 监听 `224.0.0.251:5353`：`MulticastSocket` 绑定 5353、复用地址、TTL 4、接收超时 500 毫秒；
  优先用本地 IPv4 对应网卡加入组播，失败时退回默认接口。
- 服务类型 `_follow._tcp.local.`；实例名与主机名都为 `follow-<设备 id 前 16 位>`（主机名追加 `.local.`），
  TTL 120；实例名为 `<实例名>._follow._tcp.local.`。
- TXT 记录包含 `id`、`name`、`platform`、`proto=1`，UTF-8 编码；单条 TXT 超过 255 字节时按 UTF-8 字符边界分块。
- 响应规则：`_services._dns-sd._udp.local.` 返回服务类型 PTR；服务类型查询返回 PTR 并在附加区附 SRV/TXT/A；
  实例名按 SRV/TXT/ANY 返回对应记录与附加记录；主机名返回 A 记录。
- 查询解析支持 DNS 压缩指针与末尾点，名称统一转小写；忽略 QR=1 的响应报文与 class 非 IN/ANY 的问题。
- 构造响应时问题区留空，记录依次写入回答区与附加区；解析压缩指针最多跳转 32 层。
- 公告时机：启动后立即公告一次，1 秒后再公告一次，之后每 60 秒公告一次；公告携带 PTR、SRV、TXT 与 A 记录。

# 推送服务与状态码

- 纯 `ServerSocket` 实现：从 47831 起依次尝试 10 个端口，绑定 `0.0.0.0`；
  accept 线程与缓存线程池处理连接，客户端读超时 5 秒，请求头上限 16KB，单个连接异常不影响其他连接。
- 端点：`GET /follow/info` 返回设备信息 JSON，`POST /follow/push` 接收推送载荷；其余方法返回 405，未知路径返回 404。
- 状态码与响应体：200 `{"status":"ok"}`、400 `bad_request` 或 `invalid_payload`、403 `receive_disabled`、
  404 `not_found`、405 `method_not_allowed`、413 `payload_too_large`、429 `queue_full`、500 `internal_error`。
- 请求体上限 1MB（`LAN_PUSH_MAX_BODY_BYTES`）：声明 `Content-Length` 时先判上限再按长度读取；
  没有长度时按 16KB 缓冲读到 EOF 并累计，超限即判 413。
- 请求头按 ISO-8859-1 解析、请求体按 UTF-8 解码；`canReceive` 关闭返回 403；载荷校验失败返回 400；
  `onPush` 返回 false（待确认队列已满 8 条）返回 429。
- 响应固定带 `Content-Type: application/json; charset=utf-8`、`Content-Length` 与 `Connection: close`。
