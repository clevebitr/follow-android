package dev.follow.music.lan

/** 内嵌服务收到的局域网互联请求：方法、路径、请求头、正文与来源地址。 */
data class LanLinkHttpRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: String,
    val remoteAddress: String,
)

/** 局域网互联请求的处理结果，由共享层状态中枢构造。 */
data class LanLinkHttpResponse(
    val status: Int,
    val body: String,
)

/** 构造 JSON 成功响应。 */
fun linkOk(body: String = "{\"status\":\"ok\"}"): LanLinkHttpResponse = LanLinkHttpResponse(200, body)

/** 构造 JSON 错误响应。 */
fun linkError(status: Int, error: String): LanLinkHttpResponse =
    LanLinkHttpResponse(status, "{\"error\":\"$error\"}")
