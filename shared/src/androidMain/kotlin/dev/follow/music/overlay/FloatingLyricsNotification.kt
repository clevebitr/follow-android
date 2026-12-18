package dev.follow.music.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dev.follow.music.player.Playback
import dev.follow.music.playback.FollowPlaybackService
import dev.follow.music.platform.NotificationIds
import dev.follow.music.ui.state.AppState

/** 悬浮歌词通知渠道的固定 id。 */
private const val CHANNEL_ID = "follow_floating_lyrics"

internal fun FloatingLyricsService.startForegroundCompat() {
    val type = if (Build.VERSION.SDK_INT >= 34) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
    } else {
        0
    }
    ServiceCompat.startForeground(this, NotificationIds.FloatingLyrics, buildNotification(), type)
}

internal fun FloatingLyricsService.notifyState(force: Boolean = false) {
    val state = AppState.get()
    val playback = Playback.controller.state.value
    val track = state.currentTrack(playback)
    val trackId = track?.id
    val title = track?.displayName ?: "悬浮歌词"
    val hasLyrics = state.lyrics != null
    // 曲库保存到文件时会替换曲目对象但内容不变，因此按 id 与标题比较，不使用对象引用。
    if (!force &&
        notificationInitialized &&
        notificationTrackId == trackId &&
        notificationTitle == title &&
        notificationHasLyrics == hasLyrics &&
        notificationVisible == visible &&
        notificationLocked == settings.locked
    ) {
        return
    }
    notificationInitialized = true
    notificationTrackId = trackId
    notificationTitle = title
    notificationHasLyrics = hasLyrics
    notificationVisible = visible
    notificationLocked = settings.locked
    val manager = getSystemService(NotificationManager::class.java) ?: return
    runCatching { manager.notify(NotificationIds.FloatingLyrics, buildNotification()) }
}

private fun FloatingLyricsService.buildNotification(): Notification {
    val state = AppState.get()
    val playback = Playback.controller.state.value
    val track = state.currentTrack(playback)
    val title = track?.displayName ?: "悬浮歌词"
    val detail = when {
        !visible -> "浮层已隐藏，点「显示」恢复"
        settings.locked -> "位置已锁定，点「解锁」恢复拖动"
        track == null -> "没有正在播放的曲目"
        state.lyrics == null -> "正在取歌词…"
        else -> "点通知回到应用"
    }

    val builder = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(FollowPlaybackService.notificationIconRes(this))
        .setContentTitle(title)
        .setContentText(detail)
        .setOngoing(true)
        .setSilent(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(openAppIntent())

    builder.addAction(
        0,
        if (visible) "隐藏" else "显示",
        servicePendingIntent(FloatingLyricsService.ACTION_TOGGLE, NotificationIds.ToggleFloatingRequest),
    )
    if (settings.locked) {
        builder.addAction(0, "解锁", servicePendingIntent(FloatingLyricsService.ACTION_UNLOCK, NotificationIds.UnlockFloatingRequest))
    }
    builder.addAction(0, "关闭", servicePendingIntent(FloatingLyricsService.ACTION_STOP, NotificationIds.StopFloatingRequest))
    return builder.build()
}

internal fun FloatingLyricsService.ensureChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = getSystemService(NotificationManager::class.java) ?: return
    val channel = NotificationChannel(
        CHANNEL_ID,
        "悬浮歌词",
        NotificationManager.IMPORTANCE_LOW,
    ).apply {
        description = "悬浮歌词的显示开关与退出入口"
        setShowBadge(false)
    }
    manager.createNotificationChannel(channel)
}

private fun FloatingLyricsService.openAppIntent(): PendingIntent? {
    val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
    intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    return PendingIntent.getActivity(
        this,
        NotificationIds.OpenAppRequest,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

private fun FloatingLyricsService.servicePendingIntent(action: String, requestCode: Int): PendingIntent {
    val intent = Intent(this, FloatingLyricsService::class.java).setAction(action)
    return PendingIntent.getService(
        this,
        requestCode,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
