package dev.follow.music.platform

import dev.follow.music.data.FollowDb
import dev.follow.music.net.flushNetworkLogs
import dev.follow.music.player.Playback
import dev.follow.music.ui.state.AppState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** 桌面端退出前的清理：释放播放器、停止悬浮歌词、写完网络日志并关闭数据库。 */
object DesktopShutdown {
    fun run() {
        runCatching { runBlocking(Dispatchers.IO) { AppState.stopLanIfCreated() } }
        runCatching { Playback.releaseIfCreated() }
        runCatching { FloatingLyricsHost.stop() }
        runCatching { flushNetworkLogs() }
        runCatching { FollowDb.close() }
    }
}
