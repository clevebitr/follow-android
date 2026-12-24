package dev.follow.music.net

import dev.follow.music.core.BilibiliAccount
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 哔哩哔哩扫码登录与账号信息读取。
 *
 * 网页端扫码登录分三步：生成二维码链接、轮询扫码状态、用返回的凭据读取账号信息。
 * 登录凭据只附加到哔哩哔哩域名的请求，不写入运行日志。
 */
// 登录凭据只附加到哔哩哔哩请求，不写日志
// agents see: .agents/memories/codes/net-BilibiliAuth.md#注入范围
object BilibiliAuth {

    private const val PASSPORT = "https://passport.bilibili.com"
    private const val API = "https://api.bilibili.com"
    private const val SOURCE = "main-fe-site-header"
    private val CookieNames = listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5")

    /** 一次扫码登录所需的二维码链接与轮询键。 */
    data class QrLogin(val url: String, val key: String)

    /** 扫码状态；确认成功后携带可用的 Cookie 与用户编号。 */
    sealed interface QrPoll {
        data object Waiting : QrPoll
        data object Scanned : QrPoll
        data object Expired : QrPoll
        data class Confirmed(val cookie: String, val userId: String) : QrPoll
        data class Failed(val message: String) : QrPoll
    }

    @Serializable
    private data class Envelope<T>(
        val code: Int = -1,
        val message: String = "",
        val data: T? = null,
    )

    @Serializable
    private data class QrGenerateData(
        val url: String = "",
        @SerialName("qrcode_key") val key: String = "",
    )

    @Serializable
    private data class QrPollData(
        val url: String = "",
        val code: Int = -1,
        val message: String = "",
    )

    @Serializable
    private data class NavData(
        val isLogin: Boolean = false,
        val mid: Long = 0,
        val uname: String = "",
        val face: String = "",
    )

    /** 请求新的登录二维码链接；失败时抛出异常，message 可直接展示给用户。 */
    suspend fun generateQr(): QrLogin {
        val envelope: Envelope<QrGenerateData> =
            getJson("$PASSPORT/x/passport-login/web/qrcode/generate?source=$SOURCE&web_location=333.1007")
        if (envelope.code != 0) error(envelope.message.ifBlank { "获取二维码失败（${envelope.code}）" })
        val data = envelope.data ?: error("二维码接口没有返回数据")
        if (data.url.isBlank() || data.key.isBlank()) error("二维码接口返回内容不完整")
        return QrLogin(url = data.url, key = data.key)
    }

    /**
     * 查询扫码状态；成功时优先从响应的 `Set-Cookie` 头取凭据，缺失时再从返回地址的参数里取。
     *
     * 轮询接口成功时通过 `Set-Cookie` 下发 SESSDATA 等字段，不能只解析 `data.url`。
     */
    suspend fun pollQr(key: String): QrPoll {
        val response: HttpResponse = FollowHttp.get(
            "$PASSPORT/x/passport-login/web/qrcode/poll?qrcode_key=$key&source=$SOURCE",
        ) {
            header("Referer", BILIBILI_REFERER)
        }
        if (response.status.value !in 200..299) {
            return QrPoll.Failed("登录状态查询返回 HTTP ${response.status.value}")
        }
        val envelope: Envelope<QrPollData> = response.body()
        // 轮询接口通常把扫码状态放在 data.code；兼容直接放在顶层 code 的返回。
        if (envelope.code != 0) {
            when (envelope.code) {
                86101 -> return QrPoll.Waiting
                86090 -> return QrPoll.Scanned
                86038 -> return QrPoll.Expired
            }
            return QrPoll.Failed(envelope.message.ifBlank { "登录状态查询失败（${envelope.code}）" })
        }
        val data = envelope.data ?: return QrPoll.Failed("登录状态查询没有返回数据")
        return when (data.code) {
            0 -> {
                val fromHeaders = cookieFromSetCookie(response.headers.getAll("Set-Cookie").orEmpty())
                val fromUrl = cookieFromLoginUrl(data.url)
                val cookie = fromHeaders.ifBlank { fromUrl }
                if (cookie.isBlank()) {
                    QrPoll.Failed("登录成功但没有取得凭据")
                } else {
                    val userId = cookieValue(cookie, "DedeUserID")
                        ?: queryValue(data.url, "DedeUserID").orEmpty()
                    QrPoll.Confirmed(cookie = cookie, userId = userId)
                }
            }
            86101 -> QrPoll.Waiting
            86090 -> QrPoll.Scanned
            86038 -> QrPoll.Expired
            else -> QrPoll.Failed(data.message.ifBlank { "登录状态异常（${data.code}）" })
        }
    }

    /** 用登录后的 Cookie 读取账号昵称与头像；读取失败时返回 null。 */
    suspend fun fetchAccount(cookie: String): BilibiliAccount? = runCatching {
        val response: HttpResponse = FollowHttp.get("$API/x/web-interface/nav") {
            header("Referer", BILIBILI_REFERER)
            header("Cookie", cookie)
        }
        if (response.status.value !in 200..299) return@runCatching null
        val envelope: Envelope<NavData> = response.body()
        val data = envelope.data ?: return@runCatching null
        if (!data.isLogin) return@runCatching null
        BilibiliAccount(
            cookie = cookie,
            userId = data.mid.toString(),
            userName = data.uname,
            avatarUrl = data.face,
        )
    }.getOrNull()

    private suspend inline fun <reified T> getJson(url: String): Envelope<T> {
        val response: HttpResponse = FollowHttp.get(url) {
            header("Referer", BILIBILI_REFERER)
        }
        if (response.status.value !in 200..299) error("哔哩哔哩接口返回 HTTP ${response.status.value}")
        return response.body()
    }

    /** 从 `Set-Cookie` 响应头里取出所需字段；只保留名称与值，忽略 Path、Expires 等属性。 */
    private fun cookieFromSetCookie(headers: List<String>): String {
        val values = LinkedHashMap<String, String>()
        for (header in headers) {
            val pair = header.substringBefore(';')
            val name = pair.substringBefore('=', "").trim()
            val value = pair.substringAfter('=', "").trim()
            if (name.isNotEmpty() && value.isNotEmpty()) values[name] = value
        }
        return CookieNames.mapNotNull { name -> values[name]?.let { "$name=$it" } }.joinToString("; ")
    }

    /** 从登录成功返回的跨域地址里取出 Cookie 字段；值保持原始编码，可直接作为 Cookie 头使用。 */
    private fun cookieFromLoginUrl(url: String): String {
        return CookieNames.mapNotNull { name -> queryValue(url, name)?.let { "$name=$it" } }.joinToString("; ")
    }

    private fun cookieValue(cookie: String, name: String): String? =
        cookie.split(';')
            .map { it.trim() }
            .firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }

    private fun queryValue(url: String, name: String): String? {
        val query = url.substringAfter('?', "")
        if (query.isEmpty()) return null
        return query.split('&')
            .firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }
    }
}
