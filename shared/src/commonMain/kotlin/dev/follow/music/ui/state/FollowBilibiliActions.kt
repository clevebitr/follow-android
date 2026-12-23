package dev.follow.music.ui.state

import dev.follow.music.core.BilibiliAccount
import dev.follow.music.core.BilibiliSession
import dev.follow.music.data.AudioCache
import dev.follow.music.data.AudioSourceStore
import dev.follow.music.data.BilibiliAccountStore
import kotlin.time.Clock

/** 保存扫码登录得到的账号并立即生效；后续解析请求会携带新的 Cookie。 */
fun FollowAppState.applyBilibiliAccount(account: BilibiliAccount) {
    val saved = account.copy(savedAtMs = Clock.System.now().toEpochMilliseconds())
    bilibiliAccount = saved
    BilibiliSession.cookie = saved.cookie
    runCatching { BilibiliAccountStore.save(saved) }
    invalidateAudioCacheForAccountChange()
    showNotice(if (saved.userName.isNotBlank()) "已登录：${saved.userName}" else "已登录哔哩哔哩")
}

/** 退出登录并清除本机保存的凭据。 */
fun FollowAppState.logoutBilibili() {
    bilibiliAccount = BilibiliAccount()
    BilibiliSession.cookie = ""
    runCatching { BilibiliAccountStore.save(BilibiliAccount()) }
    invalidateAudioCacheForAccountChange()
    showNotice("已退出哔哩哔哩账号")
}

/** 登录态变化后清掉旧档位的直链与音频缓存，下次播放重新解析音轨。 */
private fun FollowAppState.invalidateAudioCacheForAccountChange() {
    runCatching {
        AudioSourceStore.clear()
        AudioCache.clear()
    }
}
