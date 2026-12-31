package dev.follow.music.ui.state

import androidx.compose.runtime.Immutable
import dev.follow.music.core.AlbumDetail
import dev.follow.music.core.ArtistAlbum
import dev.follow.music.core.ArtistProfile
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.ChartEntry
import dev.follow.music.core.DiscoveryEntry
import dev.follow.music.core.MusicChart
import dev.follow.music.core.RemoteSong
import dev.follow.music.core.Track
import dev.follow.music.data.LocalBackupPayload
import dev.follow.music.data.WebDavConfig
import dev.follow.music.lyrics.LyricCandidate
import dev.follow.music.platform.StorageUsage

/** 顶层页面。播放页为全屏页，其余为底部导航的四个分区。 */
sealed interface Screen {
    data object Library : Screen
    data object Trends : Screen
    data class PlaylistDetail(val playlistId: String) : Screen
    data object Stats : Screen
    data object Settings : Screen
    data object Player : Screen
    data object FloatingLyrics : Screen
}

/** 曲库分区内的两个页面：曲目与歌单，由顶部选项和左右滑动切换。 */
enum class LibraryPage(val label: String) {
    Tracks("曲库"),
    Playlists("歌单"),
}

/** 链接导入的进度状态。曲库页输入区用它显示行内反馈，底部面板另有完整的会话状态。 */
sealed interface ImportState {
    data object Idle : ImportState
    data object Loading : ImportState
    data class Failure(val message: String) : ImportState
}

/**
 * 导入音乐面板的状态。
 *
 * 解析完成后保留曲目 id，面板据此读取曲库中的最新元数据，编辑或匹配元数据后标题与封面会随之更新。
 * 歌词状态单独记录，便于失败后重试。
 */
data class ImportSessionState(
    val visible: Boolean = false,
    val rawInput: String = "",
    val loading: Boolean = false,
    val failure: String? = null,
    val trackId: String? = null,
    val alreadyInLibrary: Boolean = false,
    val claimedPlaceholder: Boolean = false,
    val lyricLoading: Boolean = false,
    val lyricFailure: String? = null,
    val lyricSource: String? = null,
)

/** 歌词加载状态。 */
sealed interface LyricLoadState {
    data object Idle : LyricLoadState
    data object Loading : LyricLoadState
    data class Failure(val message: String) : LyricLoadState
    data class Ready(val source: String) : LyricLoadState
}

/** 歌词搜索面板状态。 */
data class LyricSearchState(
    val visible: Boolean = false,
    /** 打开搜索面板时的曲目 id。选中候选后歌词归属这首歌，不随播放曲目变化。 */
    val trackId: String? = null,
    val query: String = "",
    val loading: Boolean = false,
    val results: List<LyricCandidate> = emptyList(),
    val message: String? = null,
)

/** 歌曲信息编辑表单。 */
data class TrackEditState(
    val track: Track? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
) {
    val visible: Boolean get() = track != null
}

/** 元数据匹配的两个阶段：先给标题分词选词，确认后再搜索候选。 */
enum class MatchPhase { Segment, Search }

/** 分词窗口中的一个可选项：来自艺人名或标题分词，按原文本参与检索。 */
data class MatchToken(
    val text: String,
    val fromArtist: Boolean = false,
)

/** 元数据匹配面板：分词确认后按选中的词搜索，选中候选后写回曲目信息。 */
data class MatchState(
    val visible: Boolean = false,
    val trackId: String? = null,
    val phase: MatchPhase = MatchPhase.Search,
    val tokens: List<MatchToken> = emptyList(),
    val selectedTokens: Set<Int> = emptySet(),
    val query: String = "",
    val loading: Boolean = false,
    val results: List<LyricCandidate> = emptyList(),
    val message: String? = null,
)

/** 歌词偏移面板。 */
data class OffsetPanelState(
    val visible: Boolean = false,
    val trackId: String? = null,
)

/** 歌单导出的选择面板：导出前先勾选要分享的歌单。 */
data class PlaylistExportState(
    val visible: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
)

/** 歌单对话框状态，用于新建歌单、重命名歌单和选择歌单。 */
data class PlaylistDialogState(
    val visible: Boolean = false,
    /** 非空时表示正在重命名既有歌单。 */
    val playlistId: String? = null,
    val name: String = "",
    /** 歌单简介，只在编辑既有歌单时随表单一起保存。 */
    val description: String = "",
    /** 非空表示正在为某首曲目挑选歌单。 */
    val pickerTrackId: String? = null,
    /** 从选择面板新建歌单时附带的曲目 id，创建完成后自动加入新歌单。 */
    val pendingTrackId: String? = null,
    val message: String? = null,
)

/** 设置页的缓存统计。 */
data class StorageState(
    val usages: List<StorageUsage> = emptyList(),
    val rootPath: String = "",
    val logPath: String = "",
    val message: String? = null,
)

/** 歌手资料状态。资料按歌手名缓存，切换曲目时只在资料未就绪时重新请求。 */
data class ArtistProfileState(
    val artistName: String = "",
    val profile: ArtistProfile? = null,
    val loading: Boolean = false,
    val failure: String? = null,
)

/** 曲目背景信息：歌曲简介、专辑介绍、发行时间与唱片公司。 */
data class TrackBackgroundInfo(
    val trackId: String = "",
    val albumName: String = "",
    val albumDescription: String = "",
    val company: String = "",
    val publishedAtMs: Long = 0L,
    val songDescription: String = "",
    val descriptionSource: String = "",
)

/** 歌曲背景卡片的加载状态，按当前曲目缓存。 */
data class TrackBackgroundState(
    val trackId: String? = null,
    val info: TrackBackgroundInfo? = null,
    val loading: Boolean = false,
)

/** 全屏详情层的页面：艺术家与专辑，可逐层进入。 */
sealed interface DetailPage {
    data class Artist(val name: String, val artistId: Long? = null) : DetailPage
    data class Album(val name: String, val artist: String = "", val albumId: Long? = null) : DetailPage
}

/** 艺术家详情页状态。资料、专辑分页与歌曲分页分别记录加载状态和失败信息。 */
data class ArtistDetailState(
    val name: String = "",
    val artistId: Long? = null,
    val profile: ArtistProfile? = null,
    val profileLoading: Boolean = false,
    val profileFailure: String? = null,
    val albums: List<ArtistAlbum> = emptyList(),
    val albumsHasMore: Boolean = false,
    val albumsLoading: Boolean = false,
    val albumsFailure: String? = null,
    val songs: List<RemoteSong> = emptyList(),
    val songsTotal: Int = 0,
    val songsHasMore: Boolean = false,
    val songsLoading: Boolean = false,
    val songsFailure: String? = null,
    val loadingMoreAlbums: Boolean = false,
    val loadingMoreSongs: Boolean = false,
    val refreshing: Boolean = false,
) {
    val hasAnyData: Boolean get() = profile != null || albums.isNotEmpty() || songs.isNotEmpty()
}

/** 专辑详情页状态；本地曲目只有专辑名时 [albumId] 先为空，解析后再回填。 */
data class AlbumDetailState(
    val name: String = "",
    val artist: String = "",
    val albumId: Long? = null,
    val detail: AlbumDetail? = null,
    val loading: Boolean = false,
    val failure: String? = null,
    val refreshing: Boolean = false,
)

/** 多艺人选择面板，点击整块入口时列出全部艺人供选择。 */
data class ArtistPickerState(
    val visible: Boolean = false,
    val artists: List<ArtistRef> = emptyList(),
)

/** 播放队列面板的三种状态：收起、迷你面板和整屏标签页。 */
enum class QueuePanel { Hidden, Mini, Sheet }

/** 批量任务类型。 */
enum class BatchKind(val label: String) {
    Resolve("重新解析音轨"),
    Metadata("匹配元数据"),
}

/** 批量任务状态：进度、成功与失败计数，以及当前处理到哪一首。 */
data class BatchState(
    val running: Boolean = false,
    val kind: BatchKind? = null,
    val total: Int = 0,
    val done: Int = 0,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val currentTitle: String = "",
    val message: String? = null,
) {
    val progress: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

/** 发现页榜单状态：当前榜单、条目与加载情况。 */
data class ChartState(
    val chart: MusicChart = MusicChart.Hot,
    val entries: List<ChartEntry> = emptyList(),
    val loading: Boolean = false,
    val failure: String? = null,
    /** 榜单地区；目前固定为中国大陆，留字段以便以后扩展。 */
    val region: String = "中国",
)

/** 发现页的新歌推荐状态：按常听艺人与口味生成的候选列表。 */
data class DiscoveryState(
    val entries: List<DiscoveryEntry> = emptyList(),
    val loading: Boolean = false,
    val failure: String? = null,
    val loadedAtMs: Long = 0L,
)

/** WebDAV 同步状态：配置与当前执行的动作。 */
data class SyncState(
    val config: WebDavConfig = WebDavConfig(),
    val action: SyncAction = SyncAction.Idle,
) {
    /** 任意同步动作进行中时，不允许并发发起另一个动作。 */
    val busy: Boolean get() = action != SyncAction.Idle
}

/** WebDAV 同步动作；同一时间只允许一个动作执行。 */
enum class SyncAction { Idle, Testing, Uploading, Restoring }

/** 本地备份动作；同一时间只允许执行一个。 */
enum class BackupAction { Idle, Exporting, Restoring }

/** 已解析、等待用户确认覆盖的本地备份。 */
data class PendingBackupRestore(
    val createdAtMs: Long,
    val trackCount: Int,
    val playlistCount: Int,
    val coverCount: Int,
    val payload: LocalBackupPayload,
    val covers: Map<String, ByteArray>,
)

/** 本地备份与恢复状态。 */
data class BackupState(
    val action: BackupAction = BackupAction.Idle,
    val pendingRestore: PendingBackupRestore? = null,
) {
    /** 任意备份动作进行中时，不允许并发发起另一个动作。 */
    val busy: Boolean get() = action != BackupAction.Idle
}

/** 调试面板的性能开关；只对当前进程有效，不写入设置。 */
data class DebugPerformanceState(
    val loggingEnabled: Boolean = false,
    val overlayEnabled: Boolean = false,
)

/** 曲库行需要的轻量播放快照：只含当前曲目与播放/暂停，不含时长与缓冲。 */
@Immutable
data class PlayingUi(
    val trackId: String?,
    val isPlaying: Boolean,
)
