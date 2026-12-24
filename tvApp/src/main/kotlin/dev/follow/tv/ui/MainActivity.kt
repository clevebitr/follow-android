package dev.follow.tv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.follow.tv.AppController
import dev.follow.tv.AppListener
import dev.follow.tv.IncomingPush
import dev.follow.tv.R
import dev.follow.tv.core.LyricCandidate
import dev.follow.tv.core.TvPlaylist
import dev.follow.tv.core.TvTrack
import dev.follow.tv.playback.PlayerState
import dev.follow.tv.push.PushStatus
import java.util.Locale

/** 手动请求音乐标签时已有一个请求在途的提示。 */
private const val METADATA_FETCHING_MESSAGE = "正在获取音乐标签…"

/**
 * TV 端唯一 Activity。
 *
 * 界面全部使用平台经典 View 构建，不依赖 AndroidX 或 Compose，
 * 通过方向键、确认键与返回键完成曲库、歌单、播放、歌词、设置与推送确认操作。
 */
class MainActivity : Activity(), AppListener {

    private lateinit var controller: AppController
    private lateinit var coverLoader: CoverLoader
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var rootFrame: FrameLayout
    private lateinit var content: FrameLayout

    private var screen = Screen.LIBRARY
    private var playlistId: String? = null
    private var backScreen = Screen.LIBRARY
    private var backPlaylistId: String? = null
    private var searchQuery = ""

    private var playerState = PlayerState()
    private var playerViews: PlayerViews? = null
    private var lastLyricIndex = -2

    private var incomingOverlay: View? = null
    private var metadataOverlay: View? = null
    private var metadataTrackId: String? = null
    private var metadataQuery = ""
    private var metadataResults: List<LyricCandidate> = emptyList()
    private var metadataSearching = false
    private var metadataFetching = false
    private var metadataMessage: String? = null
    private var metadataFetchMessage: String? = null
    private var metadataEditView: EditText? = null

    private var lyricOverlay: View? = null
    private var lyricTrackId: String? = null
    private var lyricQuery = ""
    private var lyricResults: List<LyricCandidate> = emptyList()
    private var lyricSearching = false
    private var lyricMessage: String? = null
    private var lyricRequestToken = 0L

    private var offsetOverlay: View? = null
    private var offsetTrackId: String? = null
    private var offsetDraft = ""
    private var offsetError = false
    private var offsetViews: OffsetViews? = null
    private var lastLyricHeader = ""

    private val colorText by lazy { resources.getColor(R.color.tv_text_primary) }
    private val colorSecondary by lazy { resources.getColor(R.color.tv_text_secondary) }
    private val colorAccent by lazy { resources.getColor(R.color.tv_accent) }
    private val colorAccentStrong by lazy { resources.getColor(R.color.tv_accent_strong) }
    private val colorAccentOn by lazy { resources.getColor(R.color.tv_accent_on) }

    private enum class Screen { LIBRARY, PLAYLISTS, PLAYLIST_DETAIL, PLAYER, SETTINGS }

    private class PlayerViews(
        val title: TextView,
        val artist: TextView,
        val album: TextView,
        val metaLine: TextView,
        val cover: ImageView,
        val progress: ProgressBar,
        val time: TextView,
        val status: TextView,
        val playPause: Button,
        val previous: Button,
        val next: Button,
        val lyrics: TextView,
        val lyricSource: TextView,
    )

    private class OffsetViews(
        val value: TextView,
        val input: EditText,
        val hint: TextView,
        val reset: Button,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = AppController(this)
        controller.listener = this
        coverLoader = CoverLoader(controller.storage, java.util.concurrent.Executors.newSingleThreadExecutor(), mainHandler)
        rootFrame = FrameLayout(this).apply { setBackgroundResource(R.drawable.tv_background) }
        content = FrameLayout(this)
        rootFrame.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        val tvBadge = textView(getString(R.string.tv_badge), 11f, colorAccentOn, true).apply {
            setBackgroundResource(R.drawable.tv_badge_background)
            setPadding(dp(8), dp(3), dp(8), dp(3))
            isFocusable = false
            isClickable = false
            alpha = 0.9f
        }
        rootFrame.addView(tvBadge, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.END,
        ).apply {
            rightMargin = dp(16)
            bottomMargin = dp(12)
        })
        setContentView(rootFrame)
        showLibrary()
    }

    override fun onStart() {
        super.onStart()
        controller.setForeground(true)
    }

    override fun onStop() {
        controller.setForeground(false)
        super.onStop()
    }

    override fun onDestroy() {
        controller.listener = null
        controller.shutdown()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        // 推送确认层始终位于最上层，显示期间返回键不关闭其它覆盖层。
        if (incomingOverlay != null) return
        if (offsetOverlay != null) {
            closeOffsetOverlay()
            return
        }
        if (lyricOverlay != null) {
            closeLyricOverlay()
            return
        }
        if (metadataOverlay != null) {
            closeMetadataOverlay()
            return
        }
        when (screen) {
            Screen.PLAYER -> {
                screen = backScreen
                playlistId = backPlaylistId
                showCurrentScreen()
            }
            Screen.PLAYLIST_DETAIL -> {
                screen = Screen.PLAYLISTS
                showCurrentScreen()
            }
            Screen.PLAYLISTS, Screen.SETTINGS -> {
                screen = Screen.LIBRARY
                showCurrentScreen()
            }
            Screen.LIBRARY -> super.onBackPressed()
        }
    }

    // ---------------------------------------------------------------- 事件回调

    override fun onLibraryChanged() {
        when (screen) {
            Screen.LIBRARY, Screen.PLAYLISTS -> showCurrentScreen()
            Screen.PLAYLIST_DETAIL -> {
                if (playlistId == null || controller.playlistById(playlistId!!) == null) {
                    screen = Screen.PLAYLISTS
                }
                showCurrentScreen()
            }
            Screen.PLAYER -> {
                showPlayer()
            }
            Screen.SETTINGS -> Unit
        }
    }

    override fun onPushInboxChanged() {
        refreshIncomingOverlay()
    }

    override fun onSettingsChanged() {
        if (screen == Screen.SETTINGS) showSettings()
    }

    override fun onPushStatusChanged(status: PushStatus) {
        if (screen == Screen.SETTINGS) showSettings()
    }

    override fun onPlaybackStateChanged(state: PlayerState) {
        playerState = state
        if (screen == Screen.PLAYER) {
            if (playerViews == null || state.trackId != playerStateTrackId) {
                showPlayer()
            } else {
                updatePlayerViews()
            }
        }
    }

    private var playerStateTrackId: String? = null

    override fun onPlaybackProgress(positionMs: Long, durationMs: Long) {
        if (screen != Screen.PLAYER) return
        val views = playerViews ?: return
        val fraction = if (durationMs > 0L) ((positionMs * 1000L) / durationMs).toInt().coerceIn(0, 1000) else 0
        views.progress.progress = fraction
        views.time.text = getString(R.string.tv_time_format, formatTime(positionMs), formatTime(durationMs))
        renderLyrics(positionMs)
    }

    override fun onLyricsChanged() {
        lastLyricIndex = -2
        lastLyricHeader = ""
        if (screen == Screen.PLAYER) renderLyrics(controller.player.currentPositionMs())
    }

    override fun onMetadataChanged(trackId: String) {
        if (screen == Screen.PLAYER) updatePlayerViews()
        if (metadataOverlay != null && metadataTrackId == trackId) {
            // 后台补取完成后不再保留「正在获取」提示，避免按钮恢复可点而文案停在进行中。
            if (metadataFetchMessage == METADATA_FETCHING_MESSAGE) metadataFetchMessage = null
            renderMetadataOverlay()
        }
    }

    override fun onToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- 屏幕切换

    private fun showCurrentScreen() {
        when (screen) {
            Screen.LIBRARY -> showLibrary()
            Screen.PLAYLISTS -> showPlaylists()
            Screen.PLAYLIST_DETAIL -> showPlaylistDetail()
            Screen.PLAYER -> showPlayer()
            Screen.SETTINGS -> showSettings()
        }
    }

    private fun goLibrary() {
        screen = Screen.LIBRARY
        playlistId = null
        showCurrentScreen()
    }

    private fun goPlaylists() {
        screen = Screen.PLAYLISTS
        playlistId = null
        showCurrentScreen()
    }

    private fun openPlaylist(id: String) {
        screen = Screen.PLAYLIST_DETAIL
        playlistId = id
        showCurrentScreen()
    }

    private fun openPlayer() {
        if (screen != Screen.PLAYER) {
            backScreen = screen
            backPlaylistId = playlistId
        }
        screen = Screen.PLAYER
        showCurrentScreen()
    }

    private fun playTrack(track: TvTrack, contextTracks: List<TvTrack>) {
        controller.player.play(track, contextTracks)
        openPlayer()
    }

    // ---------------------------------------------------------------- 曲库页

    private fun showLibrary() {
        playerViews = null
        content.removeAllViews()
        val root = newScreenRoot()
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (searchQuery.isNotBlank()) {
            actions.add("清除搜索" to {
                searchQuery = ""
                showLibrary()
            })
        }
        actions.add("搜索" to { showSearchDialog() })
        actions.add("歌单" to { goPlaylists() })
        actions.add("导入链接" to { showImportLinkDialog() })
        actions.add("正在播放" to { openPlayer() })
        actions.add("设置" to {
            screen = Screen.SETTINGS
            showSettings()
        })
        root.addView(buildTopBar("曲库", actions))

        val all = controller.playableTracks()
        val tracks = if (searchQuery.isBlank()) all else all.filter { track ->
            track.title.contains(searchQuery, true) ||
                track.artist.contains(searchQuery, true) ||
                track.album.contains(searchQuery, true)
        }
        if (searchQuery.isNotBlank()) {
            root.addView(textView("筛选「$searchQuery」：${tracks.size} 首", 14f, colorSecondary, false).apply {
                setBackgroundResource(R.drawable.tv_chip_background)
                setPadding(dp(14), dp(7), dp(14), dp(7))
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                leftMargin = dp(28)
                bottomMargin = dp(10)
            })
        }
        if (tracks.isEmpty()) {
            root.addView(textView(
                if (all.isEmpty()) "曲库为空，可使用「导入链接」或从手机/电脑推送歌曲" else "没有匹配的曲目",
                18f, colorSecondary, false,
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(60), dp(24), dp(24))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            val list = buildListView()
            list.adapter = TrackAdapter(tracks)
            list.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                val track = tracks.getOrNull(position) ?: return@OnItemClickListener
                playTrack(track, all)
            }
            list.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MENU)) {
                    val position = list.selectedItemPosition
                    val track = tracks.getOrNull(position)
                    if (track != null) {
                        showTrackActions(track, null)
                        return@setOnKeyListener true
                    }
                }
                false
            }
            root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            list.requestFocus()
        }
        content.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        refreshIncomingOverlay()
    }

    private fun showSearchDialog() {
        showTextInputDialog("搜索曲库", searchQuery, "输入歌名、艺人或专辑") { value ->
            searchQuery = value.trim()
            showLibrary()
        }
    }

    private fun showImportLinkDialog() {
        showTextInputDialog("导入链接", "", "粘贴哔哩哔哩分享链接或 BV 号") { value ->
            Toast.makeText(this, "正在解析链接…", Toast.LENGTH_SHORT).show()
            controller.importLink(value) { ok, message ->
                onToast(message)
                if (ok && screen == Screen.LIBRARY) showLibrary()
            }
        }
    }

    // ---------------------------------------------------------------- 歌单页

    private fun showPlaylists() {
        playerViews = null
        content.removeAllViews()
        val root = newScreenRoot()
        root.addView(buildTopBar("歌单", listOf(
            "返回曲库" to { goLibrary() },
            "新建歌单" to {
                showTextInputDialog("新建歌单", "", "歌单名") { name ->
                    val created = controller.createPlaylist(name)
                    if (created == null) onToast("歌单名不能为空") else onToast("已创建歌单《${created.name}》")
                }
            },
            "正在播放" to { openPlayer() },
        )))
        val playlists = controller.library.playlists
        if (playlists.isEmpty()) {
            root.addView(textView("还没有歌单，按「新建歌单」创建", 18f, colorSecondary, false).apply {
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(60), dp(24), dp(24))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            val list = buildListView()
            list.adapter = PlaylistAdapter(playlists)
            list.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                playlists.getOrNull(position)?.let { openPlaylist(it.id) }
            }
            list.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MENU)) {
                    val playlist = playlists.getOrNull(list.selectedItemPosition)
                    if (playlist != null) {
                        showPlaylistActions(playlist)
                        return@setOnKeyListener true
                    }
                }
                false
            }
            root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            list.requestFocus()
        }
        content.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        refreshIncomingOverlay()
    }

    private fun showPlaylistActions(playlist: TvPlaylist) {
        val items = arrayOf<CharSequence>("播放歌单", "重命名", "删除歌单")
        AlertDialog.Builder(this)
            .setTitle(playlist.name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> playPlaylist(playlist)
                    1 -> showTextInputDialog("重命名歌单", playlist.name, "歌单名") { name ->
                        controller.renamePlaylist(playlist.id, name)
                    }
                    2 -> confirmDialog("删除歌单", "确定删除《${playlist.name}》吗？") {
                        controller.deletePlaylist(playlist.id)
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showPlaylistDetail() {
        playerViews = null
        val id = playlistId
        val playlist = id?.let { controller.playlistById(it) }
        if (playlist == null) {
            screen = Screen.PLAYLISTS
            showPlaylists()
            return
        }
        content.removeAllViews()
        val root = newScreenRoot()
        val tracks = controller.playlistTracks(playlist)
        root.addView(buildTopBar(playlist.name, listOf(
            "返回歌单" to { goPlaylists() },
            "播放全部" to { playPlaylist(playlist) },
            "重命名" to {
                showTextInputDialog("重命名歌单", playlist.name, "歌单名") { name ->
                    controller.renamePlaylist(playlist.id, name)
                }
            },
            "删除歌单" to {
                confirmDialog("删除歌单", "确定删除《${playlist.name}》吗？") {
                    controller.deletePlaylist(playlist.id)
                    screen = Screen.PLAYLISTS
                    showCurrentScreen()
                }
            },
        )))
        if (tracks.isEmpty()) {
            root.addView(textView("歌单里还没有曲目", 18f, colorSecondary, false).apply {
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(60), dp(24), dp(24))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            val list = buildListView()
            list.adapter = TrackAdapter(tracks)
            list.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                val track = tracks.getOrNull(position) ?: return@OnItemClickListener
                if (track.pendingSource) {
                    onToast("这首歌是待补源占位，需要先在曲库使用「导入链接」补齐音频")
                } else {
                    playTrack(track, tracks)
                }
            }
            list.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_MENU)) {
                    val track = tracks.getOrNull(list.selectedItemPosition)
                    if (track != null) {
                        showTrackActions(track, playlist.id)
                        return@setOnKeyListener true
                    }
                }
                false
            }
            root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            list.requestFocus()
        }
        content.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        refreshIncomingOverlay()
    }

    private fun playPlaylist(playlist: TvPlaylist) {
        val tracks = controller.playlistTracks(playlist)
        val first = tracks.firstOrNull { !it.pendingSource }
        if (first == null) {
            onToast("歌单里没有可播放的曲目")
        } else {
            playTrack(first, tracks)
        }
    }

    // ---------------------------------------------------------------- 曲目操作

    private fun showTrackActions(track: TvTrack, fromPlaylistId: String?) {
        val labels = mutableListOf<String>()
        if (!track.pendingSource) labels += "播放"
        labels += "加入歌单"
        labels += "匹配元数据"
        if (fromPlaylistId != null) labels += "从歌单移除" else labels += "从曲库移除"
        AlertDialog.Builder(this)
            .setTitle(track.title)
            .setItems(labels.toTypedArray()) { _, which ->
                when (labels[which]) {
                    "播放" -> {
                        val contextTracks = if (fromPlaylistId != null) {
                            controller.playlistById(fromPlaylistId)?.let { controller.playlistTracks(it) }.orEmpty()
                        } else {
                            controller.playableTracks()
                        }
                        playTrack(track, contextTracks)
                    }
                    "加入歌单" -> showAddToPlaylistDialog(track)
                    "匹配元数据" -> showMetadataOverlay(track)
                    "从歌单移除" -> {
                        if (fromPlaylistId != null) controller.removeTrackFromPlaylist(fromPlaylistId, track.id)
                    }
                    "从曲库移除" -> confirmDialog("移除曲目", "确定从曲库移除《${track.title}》吗？") {
                        controller.deleteTrack(track.id)
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showAddToPlaylistDialog(track: TvTrack) {
        val playlists = controller.library.playlists
        val names = playlists.map { it.name }.toMutableList()
        names += "新建歌单…"
        AlertDialog.Builder(this)
            .setTitle("加入歌单")
            .setItems(names.toTypedArray()) { _, which ->
                if (which == playlists.size) {
                    showTextInputDialog("新建歌单", "", "歌单名") { name ->
                        val created = controller.createPlaylist(name, track.id)
                        onToast(if (created != null) "已加入《${created.name}》" else "歌单名不能为空")
                    }
                } else {
                    val playlist = playlists[which]
                    controller.addTrackToPlaylist(playlist.id, track.id)
                    onToast("已加入《${playlist.name}》")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------------------------------------------------------- 播放页

    private fun showPlayer() {
        content.removeAllViews()
        playerState = controller.player.currentState()
        playerStateTrackId = playerState.trackId
        lastLyricIndex = -2
        lastLyricHeader = ""
        val track = controller.player.currentTrack()
        val root = newScreenRoot()
        root.addView(buildTopBar("正在播放", listOf(
            "返回" to {
                screen = backScreen
                playlistId = backPlaylistId
                showCurrentScreen()
            },
            "选择歌词" to { showLyricOverlay(track) },
            "歌词偏移" to { showOffsetOverlay(track) },
            "元数据" to {
                val current = track ?: controller.player.currentTrack()
                if (current == null) onToast("当前没有正在播放的曲目") else showMetadataOverlay(current)
            },
            "曲库" to { goLibrary() },
        )))

        if (track == null && playerState.trackId == null) {
            root.addView(textView("当前没有正在播放的曲目", 20f, colorSecondary, false).apply {
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            content.addView(root, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ))
            return
        }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(24), dp(4), dp(24), dp(18))
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(R.drawable.tv_panel_background)
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundResource(R.drawable.tv_cover_background)
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        val screenHeightDp = resources.displayMetrics.heightPixels / resources.displayMetrics.density
        val coverSizeDp = if (screenHeightDp < 620f) 150 else 210
        left.addView(cover, LinearLayout.LayoutParams(dp(coverSizeDp), dp(coverSizeDp)))
        val title = textView(playerState.title.ifBlank { track?.title.orEmpty() }, 24f, colorText, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
            maxLines = 1
        }
        val artist = textView(playerState.artist.ifBlank { track?.displayArtist.orEmpty() }, 15f, colorSecondary, false).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val album = textView(track?.album.orEmpty().ifBlank { "未知专辑" }, 13f, colorSecondary, false).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val metaLine = textView(trackMetaText(track), 12f, colorAccent, false).apply {
            gravity = Gravity.CENTER
            maxLines = 1
        }
        left.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        left.addView(artist, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        left.addView(album, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        left.addView(metaLine, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = 0
            progressDrawable = resources.getDrawable(R.drawable.tv_progress)
            isFocusable = false
        }
        left.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14)).apply {
            topMargin = dp(10)
        })
        val time = textView("00:00 / 00:00", 12f, colorSecondary, false).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(2), 0, 0)
        }
        left.addView(time, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val status = textView("", 12f, colorAccent, false).apply { gravity = Gravity.CENTER }
        left.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22)))

        val previous = buildActionButton("上一首") { controller.player.playPrevious() }
        val seekBack = buildActionButton("-10秒") { controller.player.seekBy(-10_000L) }
        val playPause = buildActionButton("播放") { controller.player.togglePlayPause() }
        val seekForward = buildActionButton("+10秒") { controller.player.seekBy(10_000L) }
        val next = buildActionButton("下一首") { controller.player.playNext() }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controls.addView(previous)
        controls.addView(seekBack)
        controls.addView(playPause)
        controls.addView(seekForward)
        controls.addView(next)
        left.addView(controls, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(4) })

        val right = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_lyrics_background)
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        val source = textView("", 13f, colorSecondary, false)
        source.gravity = Gravity.CENTER_VERTICAL
        right.addView(source, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(24),
        ))
        val lyrics = textView("", 22f, colorText, false).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(12).toFloat(), 1f)
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        right.addView(lyrics, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
        ).apply { topMargin = dp(4) })

        body.addView(left, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.44f).apply {
            rightMargin = dp(18)
        })
        body.addView(right, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.56f))
        root.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        content.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        playerViews = PlayerViews(
            title = title,
            artist = artist,
            album = album,
            metaLine = metaLine,
            cover = cover,
            progress = progress,
            time = time,
            status = status,
            playPause = playPause,
            previous = previous,
            next = next,
            lyrics = lyrics,
            lyricSource = source,
        )
        updatePlayerViews()
        coverLoader.load(playerState.coverUrl ?: track?.coverUrl, cover)
        playPause.requestFocus()
        mainHandler.post { updatePlayerViews() }
        refreshIncomingOverlay()
    }

    private fun updatePlayerViews() {
        val views = playerViews ?: return
        val track = controller.player.currentTrack()
        playerState = controller.player.currentState()
        playerStateTrackId = playerState.trackId
        views.title.text = playerState.title.ifBlank { track?.title.orEmpty() }
        views.artist.text = playerState.artist.ifBlank { track?.displayArtist.orEmpty().ifBlank { "未知艺人" } }
        views.album.text = track?.album.orEmpty().ifBlank { "未知专辑" }
        views.metaLine.text = trackMetaText(track)
        views.playPause.text = if (playerState.isPlaying) "暂停" else "播放"
        views.playPause.isEnabled = !playerState.loading
        views.previous.isEnabled = playerState.hasPrevious
        views.next.isEnabled = playerState.hasNext
        views.status.text = when {
            playerState.loading -> "正在解析并缓存音频…"
            playerState.error != null -> playerState.error
            else -> ""
        }
        coverLoader.load(playerState.coverUrl ?: track?.coverUrl, views.cover)
        renderLyrics(controller.player.currentPositionMs())
    }

    private fun renderLyrics(positionMs: Long) {
        val views = playerViews ?: return
        val track = controller.player.currentTrack()
        val offsetMs = track?.lyricOffsetMs ?: 0L
        val document = controller.currentLyrics
        if (controller.lyricsLoading) {
            setLyricHeader("歌词加载中…", views)
            if (lastLyricIndex != -3) {
                views.lyrics.text = "正在匹配歌词…"
                lastLyricIndex = -3
            }
            return
        }
        if (document == null || document.lines.isEmpty()) {
            setLyricHeader("未匹配到歌词    偏移：${formatOffset(offsetMs)}", views)
            if (lastLyricIndex != -4) {
                views.lyrics.text = "暂无歌词\n按「选择歌词」手动搜索，或调整偏移匹配节奏"
                lastLyricIndex = -4
            }
            return
        }
        setLyricHeader("歌词来源：${document.sourceLabel.ifBlank { "未知" }}    偏移：${formatOffset(offsetMs)}", views)
        val lyricPosition = positionMs - offsetMs
        var current = -1
        for (index in document.lines.indices) {
            if (document.lines[index].startMs <= lyricPosition + 300L) current = index else break
        }
        if (current < 0) current = 0
        if (current == lastLyricIndex) return
        lastLyricIndex = current
        val start = (current - 2).coerceAtLeast(0)
        val end = (current + 3).coerceAtMost(document.lines.lastIndex)
        val builder = SpannableStringBuilder()
        for (index in start..end) {
            if (index > start) builder.append("\n")
            val line = document.lines[index]
            val begin = builder.length
            builder.append(line.text)
            val isCurrent = index == current
            builder.setSpan(
                ForegroundColorSpan(if (isCurrent) colorAccent else colorSecondary),
                begin, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            if (isCurrent) {
                builder.setSpan(StyleSpan(Typeface.BOLD), begin, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(RelativeSizeSpan(1.22f), begin, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val translation = line.translation
            if (!translation.isNullOrBlank() && (isCurrent || index == current + 1)) {
                builder.append("\n")
                val tBegin = builder.length
                builder.append(translation)
                builder.setSpan(ForegroundColorSpan(colorSecondary), tBegin, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(RelativeSizeSpan(0.70f), tBegin, builder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        views.lyrics.text = builder
    }

    private fun setLyricHeader(header: String, views: PlayerViews) {
        if (lastLyricHeader == header) return
        lastLyricHeader = header
        views.lyricSource.text = header
    }

    private fun trackMetaText(track: TvTrack?): String {
        if (track == null) return ""
        val parts = mutableListOf<String>()
        if (track.genres.isNotEmpty()) parts.add(track.genres.joinToString(" / "))
        if (track.bpm > 0) parts.add("BPM ${track.bpm}")
        if (track.language.isNotBlank()) parts.add(track.language)
        return parts.joinToString(" · ")
    }

    private fun formatOffset(offsetMs: Long): String =
        if (offsetMs > 0L) "+${offsetMs}ms" else "${offsetMs}ms"

    private fun buildActionButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(colorText)
            textSize = 14f
            setBackgroundResource(R.drawable.tv_button_background)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = dp(8) }
        }

    // ---------------------------------------------------------------- 设置页

    private fun showSettings() {
        playerViews = null
        content.removeAllViews()
        val root = newScreenRoot()
        root.addView(buildTopBar("设置", listOf(
            "返回曲库" to { goLibrary() },
            "正在播放" to { openPlayer() },
        )))
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(12), dp(32), dp(24))
        }
        val enabled = controller.settings.receiveEnabled
        val status = controller.pushStatus
        val toggle = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_button_background)
            setPadding(dp(22), dp(18), dp(22), dp(18))
            isFocusable = true
            isClickable = true
            setOnClickListener { controller.setReceiveEnabled(!enabled) }
        }
        toggle.addView(textView("允许推送歌曲/歌单到本设备：${if (enabled) "已开启" else "已关闭"}", 19f, colorText, true))
        toggle.addView(textView(settingStatusText(enabled, status), 14f, colorSecondary, false).apply {
            setPadding(0, dp(6), 0, 0)
        })
        body.addView(toggle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        val info = controller.deviceInfo()
        body.addView(textView("本机设备：${info.name}（Android TV）", 15f, colorText, false).apply {
            setPadding(dp(4), dp(18), 0, 0)
        })
        body.addView(textView("设备标识：${info.id}", 13f, colorSecondary, false).apply {
            setPadding(dp(4), dp(4), 0, 0)
        })
        body.addView(textView(
            "开启后应用位于前台时会通过 mDNS 广播本机并监听推送；按返回键回到桌面或应用退到后台后停止服务。",
            13f, colorSecondary, false,
        ).apply { setPadding(dp(4), dp(10), 0, 0) })

        val clearAudio = buildActionButton("清空音频缓存") {
            controller.storage.clearAudioCache()
            onToast("已清空音频缓存")
        }
        val clearCovers = buildActionButton("清空封面缓存") {
            controller.storage.clearCoverCache()
            onToast("已清空封面缓存")
        }
        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(18), 0, 0)
        }
        buttonRow.addView(clearAudio)
        buttonRow.addView(clearCovers)
        body.addView(buttonRow)
        body.addView(textView("存储位置：${controller.storage.rootPath()}", 12f, colorSecondary, false).apply {
            setPadding(dp(4), dp(14), 0, 0)
        })
        scroll.addView(body, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(root, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        toggle.requestFocus()
        refreshIncomingOverlay()
    }

    private fun settingStatusText(enabled: Boolean, status: PushStatus): String = when {
        !enabled -> "关闭后其他设备无法发现本机；发送端仍可使用"
        status.advertising && !status.address.isNullOrBlank() && status.port != null ->
            "正在监听 ${status.address}:${status.port}"
        status.error != null -> status.error
        status.running -> "正在注册局域网服务…"
        else -> "等待应用进入前台后启动服务"
    }

    // ---------------------------------------------------------------- 收到推送确认

    private fun refreshIncomingOverlay() {
        incomingOverlay?.let { rootFrame.removeView(it) }
        incomingOverlay = null
        val incoming = controller.peekIncoming() ?: return
        val overlay = buildIncomingOverlay(incoming)
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        incomingOverlay = overlay
    }

    private fun buildIncomingOverlay(incoming: IncomingPush): View {
        val payload = incoming.payload
        val sender = payload.senderName.ifBlank { "局域网设备" }
        val overlay = FrameLayout(this).apply { setBackgroundColor(Color.argb(220, 0, 0, 0)) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_panel_background)
            setPadding(dp(32), dp(24), dp(32), dp(24))
        }
        panel.addView(textView("收到推送", 26f, colorText, true))
        panel.addView(textView("来自 $sender" + if (incoming.senderAddress.isNotBlank()) "（${incoming.senderAddress}）" else "", 14f, colorSecondary, false).apply {
            setPadding(0, dp(4), 0, dp(10))
        })
        val playlist = payload.playlist
        val heading = if (playlist != null) "歌单《${playlist.name}》 · 共 ${payload.items.size} 首" else "推送曲目 · 共 ${payload.items.size} 首"
        panel.addView(textView(heading, 18f, colorAccent, true))
        if (playlist != null && playlist.description.isNotBlank()) {
            panel.addView(textView(playlist.description, 13f, colorSecondary, false).apply {
                setPadding(0, dp(4), 0, 0)
            })
        }
        val listScroll = ScrollView(this)
        val lines = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val noSource = payload.items.count { it.pageUrl.isBlank() && it.bvid.isNullOrBlank() }
        payload.items.forEach { item ->
            val detail = listOf(item.artist, item.album).filter { it.isNotBlank() }.joinToString(" · ")
            lines.addView(textView(item.title, 16f, colorText, false))
            lines.addView(textView(detail.ifBlank { if (item.pageUrl.isBlank() && item.bvid.isNullOrBlank()) "没有来源链接" else "带来源链接" }, 13f, colorSecondary, false).apply {
                setPadding(0, 0, 0, dp(6))
            })
        }
        listScroll.addView(lines, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        panel.addView(listScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(220),
        ))
        if (noSource > 0) {
            panel.addView(textView("其中 $noSource 首没有来源链接，接收后会保存为待补源条目", 13f, colorSecondary, false))
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(16), 0, 0)
        }
        val reject = buildActionButton("拒绝") { controller.rejectIncomingPush() }
        val accept = buildActionButton("接收") { controller.acceptIncomingPush() }
        buttons.addView(reject)
        buttons.addView(accept)
        panel.addView(buttons, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        overlay.addView(panel, FrameLayout.LayoutParams(dp(720), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        overlay.post { accept.requestFocus() }
        return overlay
    }

    // ---------------------------------------------------------------- 元数据匹配面板

    private fun showMetadataOverlay(track: TvTrack) {
        val current = controller.trackById(track.id) ?: track
        metadataTrackId = current.id
        metadataQuery = listOf(current.title, current.artist).filter { it.isNotBlank() }.joinToString(" ")
        metadataResults = emptyList()
        metadataSearching = false
        metadataFetching = false
        metadataMessage = null
        metadataFetchMessage = null
        metadataEditView = null
        renderMetadataOverlay()
    }

    private fun closeMetadataOverlay() {
        metadataOverlay?.let { rootFrame.removeView(it) }
        metadataOverlay = null
        metadataTrackId = null
        metadataEditView = null
        metadataResults = emptyList()
        metadataSearching = false
        metadataFetching = false
        metadataMessage = null
        metadataFetchMessage = null
        refreshIncomingOverlay()
    }

    private fun renderMetadataOverlay() {
        val previousEdit = metadataEditView
        val previousDraft = previousEdit?.text?.toString()
        val previousFocused = previousEdit?.isFocused == true
        metadataOverlay?.let { rootFrame.removeView(it) }
        metadataOverlay = null
        metadataEditView = null
        val trackId = metadataTrackId ?: return
        val track = controller.trackById(trackId)
        if (track == null) {
            metadataTrackId = null
            return
        }
        val overlay = FrameLayout(this).apply { setBackgroundColor(Color.argb(228, 0, 0, 0)) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_panel_background)
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(textView("元数据", 24f, colorText, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(buildActionButton("关闭") { closeMetadataOverlay() })
        panel.addView(header)
        panel.addView(textView("${track.title} · ${track.displayArtist.ifBlank { "未知艺人" }}", 13f, colorSecondary, false).apply {
            maxLines = 1
            setPadding(0, dp(4), 0, dp(6))
        })
        val info = buildString {
            append("艺人 ").append(track.displayArtist.ifBlank { "—" })
            append("    专辑 ").append(track.album.ifBlank { "—" })
            append("    时长 ").append(if (track.durationMs > 0L) formatTime(track.durationMs) else "—")
        }
        panel.addView(textView(info, 13f, colorSecondary, false).apply {
            maxLines = 1
            setPadding(0, 0, 0, dp(2))
        })
        val tagText = buildString {
            append("曲风 ").append(if (track.genres.isEmpty()) "—" else track.genres.joinToString(" / "))
            append("    BPM ").append(if (track.bpm > 0) track.bpm.toString() else "—")
            append("    语种 ").append(track.language.ifBlank { "—" })
            if (track.tags.isNotEmpty()) append("    标签 ").append(track.tags.joinToString("、"))
        }
        panel.addView(textView(tagText, 13f, colorAccent, false).apply {
            maxLines = 2
            setPadding(0, 0, 0, dp(8))
        })
        val fetchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        fetchRow.addView(buildActionButton(if (metadataFetching) "正在获取…" else "获取音乐标签") {
            if (metadataFetching) return@buildActionButton
            metadataFetching = true
            metadataFetchMessage = METADATA_FETCHING_MESSAGE
            renderMetadataOverlay()
            controller.fetchMusicMetadata(trackId) { error ->
                if (metadataTrackId != trackId || metadataOverlay == null) return@fetchMusicMetadata
                metadataFetching = false
                metadataFetchMessage = error ?: "音乐标签已更新"
                renderMetadataOverlay()
            }
        })
        val fetchMessage = metadataFetchMessage
        if (!fetchMessage.isNullOrBlank()) {
            fetchRow.addView(textView(fetchMessage, 13f, colorSecondary, false))
        }
        panel.addView(fetchRow)
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        val edit = EditText(this).apply {
            setText(previousDraft ?: metadataQuery)
            setHint("输入歌名与艺人")
            setSingleLine(true)
            setTextColor(colorText)
            setHintTextColor(colorSecondary)
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundResource(R.drawable.tv_input_background)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        val search = buildActionButton("搜索歌曲信息") {
            val query = edit.text.toString().trim()
            if (query.isEmpty()) {
                onToast("请输入搜索关键词")
            } else {
                metadataQuery = query
                metadataSearching = true
                metadataMessage = "正在搜索…"
                metadataResults = emptyList()
                renderMetadataOverlay()
                controller.searchMetadata(query) { results ->
                    if (metadataTrackId == trackId && metadataOverlay != null) {
                        metadataSearching = false
                        metadataResults = results
                        metadataMessage = if (results.isEmpty()) "没有搜索结果" else null
                        renderMetadataOverlay()
                    }
                }
            }
        }
        searchRow.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(10)
        })
        searchRow.addView(search)
        panel.addView(searchRow)
        val message = metadataMessage
        if (!message.isNullOrBlank()) {
            panel.addView(textView(message, 14f, colorSecondary, false).apply { setPadding(0, dp(4), 0, dp(8)) })
        }
        var list: ListView? = null
        if (metadataResults.isNotEmpty()) {
            val candidateList = buildListView()
            candidateList.adapter = CandidateAdapter(metadataResults)
            candidateList.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                val candidate = metadataResults.getOrNull(position) ?: return@OnItemClickListener
                closeMetadataOverlay()
                controller.applyMetadata(trackId, candidate) { updated ->
                    if (updated != null) onToast("已更新为：${updated.title}") else onToast("曲目已不存在")
                }
            }
            candidateList.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(190),
            )
            panel.addView(candidateList)
            list = candidateList
        }
        overlay.addView(panel, FrameLayout.LayoutParams(dp(900), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        metadataOverlay = overlay
        metadataEditView = edit
        if (list != null) {
            list.requestFocus()
        } else {
            edit.requestFocus()
            if (previousFocused) edit.setSelection(edit.text.length)
        }
        refreshIncomingOverlay()
    }

    // ---------------------------------------------------------------- 歌词选择面板

    private fun showLyricOverlay(track: TvTrack?) {
        val current = track?.let { controller.trackById(it.id) } ?: controller.player.currentTrack()
        if (current == null) {
            onToast("当前没有正在播放的曲目")
            return
        }
        lyricTrackId = current.id
        lyricQuery = listOf(current.artist, current.title).filter { it.isNotBlank() }.joinToString(" ")
        lyricResults = emptyList()
        lyricSearching = false
        lyricMessage = null
        lyricRequestToken += 1
        renderLyricOverlay()
        if (lyricQuery.isNotBlank()) runLyricSearch()
    }

    private fun closeLyricOverlay() {
        lyricRequestToken += 1
        lyricOverlay?.let { rootFrame.removeView(it) }
        lyricOverlay = null
        lyricTrackId = null
        lyricResults = emptyList()
        lyricSearching = false
        lyricMessage = null
        playerViews?.playPause?.requestFocus()
        refreshIncomingOverlay()
    }

    private fun runLyricSearch() {
        val trackId = lyricTrackId ?: return
        val query = lyricQuery.trim()
        if (query.isEmpty()) {
            onToast("请输入歌名或艺人")
            return
        }
        val token = ++lyricRequestToken
        lyricSearching = true
        lyricMessage = "正在搜索歌词候选…"
        lyricResults = emptyList()
        renderLyricOverlay()
        controller.searchLyrics(query) { results ->
            if (lyricOverlay == null || lyricTrackId != trackId || token != lyricRequestToken) return@searchLyrics
            lyricSearching = false
            lyricResults = results
            lyricMessage = if (results.isEmpty()) "没有搜到歌词候选，换个关键词试试" else null
            renderLyricOverlay()
        }
    }

    private fun renderLyricOverlay() {
        lyricOverlay?.let { rootFrame.removeView(it) }
        lyricOverlay = null
        val trackId = lyricTrackId ?: return
        val track = controller.trackById(trackId) ?: controller.player.currentTrack()
        if (track == null || track.id != trackId) {
            lyricTrackId = null
            return
        }
        val overlay = FrameLayout(this).apply { setBackgroundColor(Color.argb(228, 0, 0, 0)) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_panel_background)
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(textView("选择歌词", 24f, colorText, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(buildActionButton("关闭") { closeLyricOverlay() })
        panel.addView(header)
        panel.addView(textView("${track.title} · ${track.displayArtist.ifBlank { "未知艺人" }}", 13f, colorSecondary, false).apply {
            maxLines = 1
            setPadding(0, dp(4), 0, dp(8))
        })
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        val edit = EditText(this).apply {
            setText(lyricQuery)
            setHint("输入歌名与艺人")
            setSingleLine(true)
            setTextColor(colorText)
            setHintTextColor(colorSecondary)
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundResource(R.drawable.tv_input_background)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        val search = buildActionButton("搜索") {
            lyricQuery = edit.text.toString().trim()
            runLyricSearch()
        }
        val autoMatch = buildActionButton("自动匹配") {
            closeLyricOverlay()
            controller.reloadLyrics()
            onToast("正在重新匹配歌词…")
        }
        searchRow.addView(edit, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(10)
        })
        searchRow.addView(search)
        searchRow.addView(autoMatch)
        panel.addView(searchRow)
        val message = lyricMessage
        if (!message.isNullOrBlank()) {
            panel.addView(textView(message, 14f, colorSecondary, false).apply { setPadding(0, dp(2), 0, dp(8)) })
        }
        var list: ListView? = null
        if (lyricResults.isNotEmpty()) {
            val candidateList = buildListView()
            candidateList.adapter = CandidateAdapter(lyricResults)
            candidateList.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                if (lyricSearching) return@OnItemClickListener
                val candidate = lyricResults.getOrNull(position) ?: return@OnItemClickListener
                lyricSearching = true
                lyricMessage = "正在加载歌词…"
                renderLyricOverlay()
                controller.applyLyricCandidate(trackId, candidate) { ok, error ->
                    if (lyricOverlay == null || lyricTrackId != trackId) return@applyLyricCandidate
                    if (ok) {
                        closeLyricOverlay()
                        onToast("已切换歌词")
                    } else {
                        lyricSearching = false
                        lyricMessage = error ?: "歌词加载失败"
                        renderLyricOverlay()
                    }
                }
            }
            candidateList.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(270),
            )
            panel.addView(candidateList)
            list = candidateList
        }
        overlay.addView(panel, FrameLayout.LayoutParams(dp(880), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        lyricOverlay = overlay
        if (list != null && !lyricSearching) list.requestFocus() else edit.requestFocus()
        refreshIncomingOverlay()
    }

    // ---------------------------------------------------------------- 歌词偏移面板

    private fun showOffsetOverlay(track: TvTrack?) {
        val current = track?.let { controller.trackById(it.id) } ?: controller.player.currentTrack()
        if (current == null) {
            onToast("当前没有正在播放的曲目")
            return
        }
        offsetTrackId = current.id
        offsetDraft = current.lyricOffsetMs.toString()
        offsetError = false
        renderOffsetOverlay()
    }

    private fun closeOffsetOverlay() {
        offsetOverlay?.let { rootFrame.removeView(it) }
        offsetOverlay = null
        offsetTrackId = null
        offsetViews = null
        offsetError = false
        playerViews?.playPause?.requestFocus()
        refreshIncomingOverlay()
    }

    private fun applyOffsetStep(trackId: String, deltaMs: Long) {
        controller.adjustLyricOffset(trackId, deltaMs)
        val track = controller.trackById(trackId) ?: return
        offsetDraft = track.lyricOffsetMs.toString()
        offsetError = false
        updateOffsetOverlay(trackId)
    }

    private fun applyOffsetDraft(trackId: String) {
        val parsed = offsetDraft.trim().toLongOrNull()
        if (parsed == null) {
            offsetError = true
            updateOffsetOverlay(trackId)
            return
        }
        offsetError = false
        controller.updateLyricOffset(trackId, parsed)
        val track = controller.trackById(trackId) ?: return
        offsetDraft = track.lyricOffsetMs.toString()
        updateOffsetOverlay(trackId)
    }

    private fun updateOffsetOverlay(trackId: String) {
        val views = offsetViews ?: return
        if (offsetTrackId != trackId) return
        val track = controller.trackById(trackId) ?: return
        views.value.text = formatOffset(track.lyricOffsetMs)
        views.reset.isEnabled = track.lyricOffsetMs != 0L
        views.hint.text = if (offsetError) "请输入整数，例如 350 或 -120" else "正数表示歌词比声音晚出现，负数表示提前出现"
        views.hint.setTextColor(if (offsetError) colorAccentStrong else colorSecondary)
        if (views.input.text.toString() != offsetDraft) {
            views.input.setText(offsetDraft)
            views.input.setSelection(views.input.text.length)
        }
    }

    private fun renderOffsetOverlay() {
        offsetOverlay?.let { rootFrame.removeView(it) }
        offsetOverlay = null
        offsetViews = null
        val trackId = offsetTrackId ?: return
        val track = controller.trackById(trackId) ?: controller.player.currentTrack()
        if (track == null || track.id != trackId) {
            offsetTrackId = null
            return
        }
        val overlay = FrameLayout(this).apply { setBackgroundColor(Color.argb(228, 0, 0, 0)) }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.tv_panel_background)
            setPadding(dp(30), dp(20), dp(30), dp(20))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(textView("歌词偏移", 24f, colorText, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(buildActionButton("关闭") { closeOffsetOverlay() })
        panel.addView(header)
        panel.addView(textView("${track.title} · ${track.displayArtist.ifBlank { "未知艺人" }}", 13f, colorSecondary, false).apply {
            maxLines = 1
            setPadding(0, dp(4), 0, dp(10))
        })
        val value = textView(formatOffset(track.lyricOffsetMs), 34f, colorAccent, true).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.MONOSPACE
        }
        panel.addView(value, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val hint = textView(
            if (offsetError) "请输入整数，例如 350 或 -120" else "正数表示歌词比声音晚出现，负数表示提前出现",
            13f,
            if (offsetError) colorAccentStrong else colorSecondary,
            false,
        ).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(10))
        }
        panel.addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val coarseRow = buildOffsetStepRow("粗调", listOf(
            "-0.5秒" to -500L,
            "-0.1秒" to -100L,
            "+0.1秒" to 100L,
            "+0.5秒" to 500L,
        )) { delta -> applyOffsetStep(trackId, delta) }
        panel.addView(coarseRow)
        val fineRow = buildOffsetStepRow("细调", listOf(
            "-10ms" to -10L,
            "-5ms" to -5L,
            "+5ms" to 5L,
            "+10ms" to 10L,
        )) { delta -> applyOffsetStep(trackId, delta) }
        panel.addView(fineRow)
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(6))
        }
        val input = EditText(this).apply {
            setText(offsetDraft)
            setHint("手动输入毫秒，例如 350 或 -120")
            setSingleLine(true)
            setTextColor(colorText)
            setHintTextColor(colorSecondary)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            setBackgroundResource(R.drawable.tv_input_background)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        val applyButton = buildActionButton("应用") {
            offsetDraft = input.text.toString().trim()
            applyOffsetDraft(trackId)
        }
        val reset = buildActionButton("重置") {
            controller.resetLyricOffset(trackId)
            offsetDraft = "0"
            offsetError = false
            updateOffsetOverlay(trackId)
        }
        reset.isEnabled = track.lyricOffsetMs != 0L
        inputRow.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = dp(10)
        })
        inputRow.addView(applyButton)
        inputRow.addView(reset)
        panel.addView(inputRow)
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(6), 0, 0)
        }
        footer.addView(textView("调整立即保存，按曲目沿用", 12f, colorSecondary, false), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        footer.addView(buildActionButton("完成") { closeOffsetOverlay() })
        panel.addView(footer)
        overlay.addView(panel, FrameLayout.LayoutParams(dp(780), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        rootFrame.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
        offsetOverlay = overlay
        offsetViews = OffsetViews(value = value, input = input, hint = hint, reset = reset)
        val firstStep = coarseRow.getChildAt(1) as? Button
        firstStep?.requestFocus()
        refreshIncomingOverlay()
    }

    private fun buildOffsetStepRow(label: String, steps: List<Pair<String, Long>>, onStep: (Long) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
        }
        row.addView(textView(label, 14f, colorSecondary, false), LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT))
        steps.forEach { (text, delta) ->
            val button = buildActionButton(text) { onStep(delta) }
            row.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(6)
            })
        }
        return row
    }

    // ---------------------------------------------------------------- 通用组件

    private fun newScreenRoot(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundResource(R.drawable.tv_background)
    }

    private fun buildTopBar(title: String, actions: List<Pair<String, () -> Unit>>): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(18), dp(28), dp(12))
        }
        bar.addView(textView(title, 28f, colorText, true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        actions.forEach { (label, action) ->
            bar.addView(buildActionButton(label, action))
        }
        return bar
    }

    private fun buildListView(): ListView = ListView(this).apply {
        divider = null
        setSelector(R.drawable.tv_row_background)
        setCacheColorHint(Color.TRANSPARENT)
        setPadding(dp(24), 0, dp(24), dp(30))
        setClipToPadding(false)
        isFocusable = true
    }

    private fun buildRow(title: String, detail: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(14))
            isFocusable = false
        }
        row.addView(textView(title, 19f, colorText, false).apply { maxLines = 1 })
        row.addView(textView(detail, 13f, colorSecondary, false).apply {
            maxLines = 1
            setPadding(0, dp(4), 0, 0)
        })
        return row
    }

    private fun textView(text: String, sizeSp: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            includeFontPadding = false
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun showTextInputDialog(
        title: String,
        initial: String,
        hint: String,
        onConfirm: (String) -> Unit,
    ) {
        val edit = EditText(this).apply {
            setText(initial)
            setHint(hint)
            setSingleLine(true)
            setTextColor(colorText)
            setHintTextColor(colorSecondary)
            inputType = InputType.TYPE_CLASS_TEXT
            setBackgroundResource(R.drawable.tv_input_background)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val container = FrameLayout(this).apply {
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(edit, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("确定", null)
            .setNegativeButton("取消", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val value = edit.text.toString().trim()
                if (value.isEmpty()) {
                    Toast.makeText(this, "内容不能为空", Toast.LENGTH_SHORT).show()
                } else {
                    dialog.dismiss()
                    onConfirm(value)
                }
            }
        }
        dialog.show()
        edit.requestFocus()
    }

    private fun confirmDialog(title: String, message: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("确定") { _, _ -> onConfirm() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    // ---------------------------------------------------------------- 适配器

    private inner class TrackAdapter(private val items: List<TvTrack>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: buildRow("", "").also {
                it.layoutParams = AbsListViewLayoutParams()
            }
            val track = items[position]
            val title = row.getChildAt(0) as TextView
            val detail = row.getChildAt(1) as TextView
            title.text = if (track.pendingSource) "${track.title}（待补源）" else track.title
            detail.text = listOf(
                track.displayArtist.ifBlank { "未知艺人" },
                track.album.takeIf { it.isNotBlank() }.orEmpty(),
            ).filter { it.isNotBlank() }.joinToString(" · ")
            return row
        }
    }

    private inner class PlaylistAdapter(private val items: List<TvPlaylist>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: buildRow("", "").also {
                it.layoutParams = AbsListViewLayoutParams()
            }
            val playlist = items[position]
            (row.getChildAt(0) as TextView).text = playlist.name
            val detail = buildString {
                append("${playlist.trackIds.size} 首")
                if (playlist.description.isNotBlank()) append(" · ${playlist.description}")
            }
            (row.getChildAt(1) as TextView).text = detail
            return row
        }
    }

    private inner class CandidateAdapter(private val items: List<LyricCandidate>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = convertView as? LinearLayout ?: buildRow("", "").also {
                it.layoutParams = AbsListViewLayoutParams()
            }
            val item = items[position]
            (row.getChildAt(0) as TextView).text = item.title
            val detail = listOf(
                item.artist,
                item.album,
                if (item.provider == "netease") "网易云" else "QQ 音乐",
                if (item.durationMs > 0L) formatTime(item.durationMs) else "",
            ).filter { it.isNotBlank() }.joinToString(" · ")
            (row.getChildAt(1) as TextView).text = detail
            return row
        }
    }

    private fun AbsListViewLayoutParams(): android.widget.AbsListView.LayoutParams =
        android.widget.AbsListView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
}
