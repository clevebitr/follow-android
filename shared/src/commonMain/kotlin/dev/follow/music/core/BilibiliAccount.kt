package dev.follow.music.core

import kotlinx.serialization.Serializable

/** 哔哩哔哩登录凭据与账号展示信息；凭据只保存在本机。 */
@Serializable
data class BilibiliAccount(
    val cookie: String = "",
    val userId: String = "",
    val userName: String = "",
    val avatarUrl: String = "",
    val savedAtMs: Long = 0L,
) {
    val isLoggedIn: Boolean get() = cookie.isNotBlank()
}

/** 进程内共享的登录凭据，供哔哩哔哩请求层附加 Cookie；不在日志中输出。 */
object BilibiliSession {
    @Volatile
    var cookie: String = ""
}
