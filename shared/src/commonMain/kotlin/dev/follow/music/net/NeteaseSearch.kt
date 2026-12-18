package dev.follow.music.net

import dev.follow.music.core.AppLog
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** 网易云搜索失败；[message] 直接取接口返回的提示，可展示给用户。 */
class NeteaseSearchException(message: String) : Exception(message)

// 网页端搜索接口会持续返回 405，改用曲库搜索并保留旧接口回退
// agents see: .agents/memories/codes/net-NeteaseSearch.md#限流与接口选择
/**
 * 网易云搜索的统一入口。
 *
 * 网页端搜索接口 `/api/search/get/web` 被风控后对任何关键词都返回 405，
 * 且不会自行恢复，因此主力改为曲库搜索接口 `/api/cloudsearch/pc`，
 * 失败时回退旧搜索接口 `/api/search/get`。两者返回的 `result` 结构一致，
 * 但歌曲字段分别是新名（`ar` / `al` / `dt`）与旧名（`artists` / `album` / `duration`），
 * 由调用方两种都认。
 *
 * 搜索请求按固定间隔串行发送，避免同一次页面加载里的多条搜索集中触发风控；
 * 失败时写入运行日志，并把接口返回的提示交给调用方展示。
 */
object NeteaseSearch {

    private const val PRIMARY_PATH = "https://music.163.com/api/cloudsearch/pc"
    private const val FALLBACK_PATH = "https://music.163.com/api/search/get"

    /** 两次搜索请求之间的最小间隔。 */
    private const val MIN_INTERVAL_MS = 400L

    /** 接口报限流后暂停请求的时长；期间直接失败，不再继续消耗配额。 */
    private const val COOLDOWN_MS = 60_000L

    private val mutex = Mutex()
    private var lastRequestAtMs = 0L
    private var cooldownUntilMs = 0L
    private var cooldownLogged = false

    /** 搜索类型：1 歌曲、10 专辑、100 歌手，与网易云接口的 `type` 参数一致。 */
    const val TYPE_SONG = 1
    const val TYPE_ALBUM = 10
    const val TYPE_ARTIST = 100

    /**
     * 按关键词搜索并返回响应中的 `result` 对象。
     *
     * 两个接口都不可用时抛出 [NeteaseSearchException]，
     * 由调用方决定是提示用户还是回退到空结果。
     */
    suspend fun search(term: String, type: Int, limit: Int, offset: Int = 0): JsonObject =
        mutex.withLock {
            requireNotCoolingDown()

            val primary = runCatching { request(PRIMARY_PATH, term, type, limit, offset) }
            primary.getOrNull()?.let { return@withLock it }

            val primaryError = primary.exceptionOrNull()
            AppLog.warn("netease", "曲库搜索失败，回退旧搜索接口：$term / ${primaryError?.message}")

            runCatching { request(FALLBACK_PATH, term, type, limit, offset) }
                .getOrElse { fallbackError ->
                    val message = if (nowMs() < cooldownUntilMs) {
                        coolDownMessage()
                    } else {
                        primaryError?.message?.takeIf { it.isNotBlank() }
                            ?: fallbackError.message?.takeIf { it.isNotBlank() }
                            ?: "网易云搜索失败"
                    }
                    AppLog.warn("netease", "网易云搜索失败：$term / $message")
                    throw NeteaseSearchException(message)
                }
        }

    private suspend fun request(path: String, term: String, type: Int, limit: Int, offset: Int): JsonObject {
        requireNotCoolingDown()
        throttle()
        val body = FollowHttp.get(path) {
            header("Referer", NETEASE_REFERER)
            parameter("csrf_token", "")
            parameter("s", term)
            parameter("type", type)
            parameter("limit", limit)
            parameter("offset", offset)
        }.bodyAsText()

        val root = runCatching { FollowJson.parseToJsonElement(body).jsonObject }
            .getOrElse { throw NeteaseSearchException("网易云搜索返回内容无法解析") }

        val code = root["code"]?.jsonPrimitive?.intOrNull ?: 200
        if (code != 200) {
            val message = root["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: root["msg"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: "网易云搜索失败（code=$code）"
            // 频率限制不是瞬时故障，继续请求只会让限制持续更久
            if (code == 405 || message.contains("频繁")) markCooldown()
            throw NeteaseSearchException(message)
        }
        cooldownLogged = false
        return root["result"]?.jsonObject ?: throw NeteaseSearchException("网易云搜索没有返回结果")
    }

    private fun requireNotCoolingDown() {
        if (nowMs() < cooldownUntilMs) throw NeteaseSearchException(coolDownMessage())
    }

    private fun coolDownMessage(): String {
        val seconds = ((cooldownUntilMs - nowMs()) / 1000L).coerceAtLeast(1L)
        return "网易云接口已限流，请 $seconds 秒后再试"
    }

    private fun markCooldown() {
        cooldownUntilMs = maxOf(cooldownUntilMs, nowMs() + COOLDOWN_MS)
        if (cooldownLogged) return
        cooldownLogged = true
        AppLog.warn("netease", "网易云接口触发限流，暂停请求 ${COOLDOWN_MS / 1000} 秒")
    }

    private suspend fun throttle() {
        val elapsed = nowMs() - lastRequestAtMs
        if (elapsed in 0 until MIN_INTERVAL_MS) delay(MIN_INTERVAL_MS - elapsed)
        lastRequestAtMs = nowMs()
    }

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()
}
