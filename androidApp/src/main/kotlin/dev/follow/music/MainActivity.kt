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
import dev.follow.music.platform.LocalAudioPicker
import dev.follow.music.platform.SharedPlaylistPicker
import dev.follow.music.playback.FollowPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用唯一的 Activity。
 *
 * 除了正常的启动入口，它还承担系统分享的接收方：哔哩哔哩「分享」过来的文本、
 * 浏览器「打开方式」传来的页面链接，以及「打开方式」选到本应用的歌单 JSON，
 * 都会在这里取出并交给共享层处理。
 * 通知栏与实时活动胶囊点进来时带一次性标记，直接落到播放页。
 */
class MainActivity : ComponentActivity() {

    private val intentScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var sharedText by mutableStateOf<String?>(null)
    private var sharedPlaylistText by mutableStateOf<String?>(null)
    private var openPlayerRequested by mutableStateOf(false)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // 歌单分享导入：打开系统文件选择器，取回的文本交给共享层解析。
    private val playlistFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            SharedPlaylistPicker.deliver(uri)
        }

    // 本地歌曲导入：支持一次多选音频文件，返回时申请持久化读权限。
    private val localAudioLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            LocalAudioPicker.deliver(uris)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        SharedPlaylistPicker.attach(playlistFileLauncher)
        LocalAudioPicker.attach(localAudioLauncher)

        // 只在新创建时消费意图：重建（进程恢复、主题切换）时重复解析同一条分享会很糟。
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingText(intent)?.let { sharedText = it }
        handleIncomingPlaylistIntent(intent)
        if (FollowPlaybackService.readsOpenPlayer(intent)) openPlayerRequested = true
    }

    override fun onDestroy() {
        intentScope.cancel()
        super.onDestroy()
    }

    private fun extractIncomingText(intent: Intent?): String? = when (intent?.action) {
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        // 只有页面链接走导入；「打开方式」送来的文件地址（content:// 等）归歌单 JSON 处理。
        Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.startsWith("http") }
        else -> null
    }

    /**
     * 「打开方式」选到本应用的歌单 JSON。
     *
     * 只处理 content:// 与 file://，读取放到后台并限制大小；
     * 读不出来或超出上限时安静地丢弃，由用户自行重新选择文件。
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

    /** 按上限读取外部文件：超过 [MAX_PLAYLIST_BYTES] 视为无效，避免大文件拖垮内存。 */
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
        /** 歌单分享文件的大小上限：纯文本清单，1MB 足够容纳大量歌单。 */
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
