package dev.follow.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import dev.follow.music.playback.FollowPlaybackService

/**
 * 应用唯一的 Activity。
 *
 * 除了正常的启动入口，它还承担系统分享的接收方：哔哩哔哩「分享」过来的文本
 * 与浏览器「打开方式」传来的页面链接，都会在这里取出并交给共享层解析。
 * 通知栏与实时活动胶囊点进来时带一次性标记，直接落到播放页。
 */
class MainActivity : ComponentActivity() {

    private var sharedText by mutableStateOf<String?>(null)
    private var openPlayerRequested by mutableStateOf(false)

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // 只在新创建时消费意图：重建（进程恢复、主题切换）时重复解析同一条分享会很糟。
        if (savedInstanceState == null) {
            sharedText = extractIncomingText(intent)
            openPlayerRequested = FollowPlaybackService.readsOpenPlayer(intent)
        }
        requestNotificationPermissionIfNeeded()

        setContent {
            App(
                sharedText = sharedText,
                onSharedTextConsumed = { sharedText = null },
                openPlayerRequest = openPlayerRequested,
                onOpenPlayerConsumed = { openPlayerRequested = false },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingText(intent)?.let { sharedText = it }
        if (FollowPlaybackService.readsOpenPlayer(intent)) openPlayerRequested = true
    }

    private fun extractIncomingText(intent: Intent?): String? = when (intent?.action) {
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        Intent.ACTION_VIEW -> intent.dataString
        else -> null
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
