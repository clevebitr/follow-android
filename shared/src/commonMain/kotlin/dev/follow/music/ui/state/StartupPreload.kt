package dev.follow.music.ui.state

import dev.follow.music.core.AppLog
import dev.follow.music.core.AudioProcessingSettings
import dev.follow.music.core.BilibiliAccount
import dev.follow.music.core.FloatingLyricsSettings
import dev.follow.music.core.QueueMode
import dev.follow.music.core.StatsLayout
import dev.follow.music.data.AppearanceStore
import dev.follow.music.data.AudioSettingsStore
import dev.follow.music.data.BilibiliAccountStore
import dev.follow.music.data.FloatingLyricsStore
import dev.follow.music.data.LanLinkSettings
import dev.follow.music.data.LanLinkStore
import dev.follow.music.data.LanPushSettings
import dev.follow.music.data.LanPushStore
import dev.follow.music.data.LibraryState
import dev.follow.music.data.LibraryStore
import dev.follow.music.data.LogSettingsStore
import dev.follow.music.data.OnboardingStore
import dev.follow.music.data.QueueStore
import dev.follow.music.data.RadioStore
import dev.follow.music.data.RemoteCatalogStore
import dev.follow.music.data.StatsLayoutStore
import dev.follow.music.data.WebDavConfig
import dev.follow.music.data.WebDavStore
import dev.follow.music.platform.appBuildInfo
import dev.follow.music.ui.theme.AppearanceSettings
import dev.follow.music.ui.theme.ArtworkPaletteCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/** 启动时从磁盘读出的曲库与设置。 */
internal data class StartupSnapshot(
    val library: LibraryState,
    val syncConfig: WebDavConfig,
    val appearance: AppearanceSettings,
    val queueMode: QueueMode,
    val audioSettings: AudioProcessingSettings,
    val onboardingCompleted: Boolean,
    val floatingLyrics: FloatingLyricsSettings,
    val logEnabled: Boolean,
    val statsLayout: StatsLayout,
    val bilibiliAccount: BilibiliAccount,
    val lanPush: LanPushSettings,
    val lanLink: LanLinkSettings,
    val radioDislikes: Set<String>,
)

// 启动数据在进程入口预读，首帧直接包含曲库内容
// agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
/**
 * 启动数据的后台预读。
 *
 * 读取在进程入口就开始，与 Activity 创建和首次组合并行；
 * 界面构造时若结果已经完成就直接回填，使首帧就包含曲库内容，
 * 否则沿用异步回填，避免启动时阻塞主线程。
 */
internal object StartupPreload {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var task: Deferred<StartupSnapshot>? = null

    /** 开始读取；重复调用复用同一次任务。 */
    @Synchronized
    fun start() {
        if (task == null) task = scope.async { load() }
    }

    /** 已读完时直接取结果；仍在读取时返回 null。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Synchronized
    fun completedNow(): StartupSnapshot? {
        val current = task ?: return null
        if (!current.isCompleted) return null
        return runCatching { current.getCompleted() }.getOrNull()
    }

    /** 等待读取完成；未开始时先开始。 */
    suspend fun await(): StartupSnapshot {
        start()
        return task!!.await()
    }

    private fun load(): StartupSnapshot {
        // 调试包首次安装默认开启日志，方便直接看 logcat 与应用内日志；用户关闭后仍以保存值为准。
        val logSettings = LogSettingsStore.load(appBuildInfo().isDebug)
        AppLog.setEnabled(logSettings.enabled)
        // 先把上次封面配色读入内存，首帧取色可以直接命中缓存。
        ArtworkPaletteCache.preload()
        // 旧版远端目录缓存是 remote/ 下的 JSON 文件，启动时一次性导入数据库。
        RemoteCatalogStore.importLegacyFiles()
        return StartupSnapshot(
            library = LibraryStore.load(),
            syncConfig = WebDavStore.load(),
            appearance = AppearanceStore.load(),
            queueMode = QueueStore.load().mode,
            audioSettings = AudioSettingsStore.load(),
            onboardingCompleted = OnboardingStore.load().completed,
            floatingLyrics = FloatingLyricsStore.load(),
            logEnabled = logSettings.enabled,
            statsLayout = StatsLayoutStore.load(),
            bilibiliAccount = BilibiliAccountStore.load(),
            lanPush = LanPushStore.load(),
            lanLink = LanLinkStore.load(),
            radioDislikes = RadioStore.load().dislikedTrackIds,
        )
    }
}
