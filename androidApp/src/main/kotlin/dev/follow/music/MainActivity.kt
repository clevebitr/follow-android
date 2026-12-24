package dev.follow.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import dev.follow.music.platform.BackupArchiveLauncher
import dev.follow.music.platform.LocalAudioPicker
import dev.follow.music.platform.LocalNetworkPermissionLauncher
import dev.follow.music.platform.PerformanceWindowMonitor
import dev.follow.music.platform.SharedPlaylistPicker
import dev.follow.music.platform.appBuildInfo
import dev.follow.music.playback.FollowPlaybackService
import dev.follow.music.ui.state.AppState
import dev.follow.music.ui.state.setAppForeground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用唯一的 Activity。
 *
 * 除了启动入口，它还接收系统分享的内容：哔哩哔哩分享的文本、
 * 浏览器通过「打开方式」传来的页面链接，以及「打开方式」选到本应用的歌单 JSON，
 * 都在这里取出并交给共享层处理。
 * 从通知栏或实时活动进入时带有一次性标记，会直接打开播放页。
 */
class MainActivity : ComponentActivity() {

    private val intentScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val debugToolsEnabled by lazy { appBuildInfo().debugToolsEnabled }

    private var sharedText by mutableStateOf<String?>(null)
    private var sharedPlaylistText by mutableStateOf<String?>(null)
    private var openPlayerRequested by mutableStateOf(false)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // 本地网络访问权限：Android 17 起搜索局域网设备与连接对端端口前必须授予。
    private val localNetworkPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            LocalNetworkPermissionLauncher.deliver(granted)
        }

    // 歌单分享导入：打开系统文件选择器，取回的文本交给共享层解析。
    private val playlistFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            SharedPlaylistPicker.deliver(uri)
        }

    // 本地歌曲导入：支持一次选择多个音频文件，返回后交给 LocalAudioPicker 处理。
    private val localAudioLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            LocalAudioPicker.deliver(uris)
        }

    // 本地备份保存与恢复选择：保存用创建文档，恢复用打开文档，均只把 URI 交给共享层。
    private val backupSaveLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            BackupArchiveLauncher.deliverSave(uri)
        }

    private val backupOpenLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            BackupArchiveLauncher.deliverOpen(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        SharedPlaylistPicker.attach(playlistFileLauncher)
        LocalNetworkPermissionLauncher.attach(localNetworkPermissionLauncher)
        LocalAudioPicker.attach(localAudioLauncher)
        BackupArchiveLauncher.attach(backupSaveLauncher, backupOpenLauncher)
        if (debugToolsEnabled) PerformanceWindowMonitor.attach(window)

        // 仅在新建时处理 Intent，避免重建（进程恢复、主题切换）时重复解析同一条分享。
        if (savedInstanceState == null) {
            sharedText = extractIncomingText(intent)
            openPlayerRequested = FollowPlaybackService.readsOpenPlayer(intent)
            handleIncomingPlaylistIntent(intent)
        }
        requestNotificationPermissionIfNeeded()

        setContent {
            App(
                sharedText = sharedText,
                onSharedTextConsumed = { sharedText = null },
                sharedPlaylistText = sharedPlaylistText,
                onSharedPlaylistTextConsumed = { sharedPlaylistText = null },
                openPlayerRequest = openPlayerRequested,
                onOpenPlayerConsumed = { openPlayerRequested = false },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        AppState.get().setAppForeground(true)
    }

    override fun onStop() {
        AppState.get().setAppForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingText(intent)?.let { sharedText = it }
        handleIncomingPlaylistIntent(intent)
        if (FollowPlaybackService.readsOpenPlayer(intent)) openPlayerRequested = true
    }

    override fun onDestroy() {
        if (debugToolsEnabled) PerformanceWindowMonitor.detach(window)
        intentScope.cancel()
        super.onDestroy()
    }

    private fun extractIncomingText(intent: Intent?): String? = when (intent?.action) {
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        // 只有 http 页面链接按文本导入；content:// 等文件地址交给歌单 JSON 处理逻辑。
        Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.startsWith("http") }
        else -> null
    }

    /**
     * 处理「打开方式」传入本应用的歌单 JSON。
     *
     * 只处理 content:// 与 file://，在后台读取并限制文件大小；
     * 读取失败或超过上限时直接忽略。
     */
    private fun handleIncomingPlaylistIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") return
        intentScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { readPlaylistText(uri) }.getOrNull()
            }
            if (!text.isNullOrBlank()) sharedPlaylistText = text
        }
    }

    /** 按上限读取外部文件，超过 [MAX_PLAYLIST_BYTES] 时返回 null，避免大文件占用过多内存。 */
    private fun readPlaylistText(uri: Uri): String? {
        val stream = contentResolver.openInputStream(uri) ?: return null
        return stream.use { input ->
            val buffer = ByteArray(MAX_PLAYLIST_BYTES + 1)
            var total = 0
            while (total < buffer.size) {
                val read = input.read(buffer, total, buffer.size - total)
                if (read < 0) break
                total += read
            }
            if (total > MAX_PLAYLIST_BYTES) return null
            buffer.copyOf(total).toString(Charsets.UTF_8)
        }
    }

    private companion object {
        /** 歌单分享文件的大小上限；纯文本清单 1MB 足以容纳大量歌单。 */
        const val MAX_PLAYLIST_BYTES = 1024 * 1024
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
