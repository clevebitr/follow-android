package dev.follow.music.ui.desktop

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import dev.follow.music.platform.FloatingLyricsHost
import dev.follow.music.player.Playback
import dev.follow.music.ui.floating.FloatingLyricsCanvas
import dev.follow.music.ui.state.AppState
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.LocalArtworkPalette
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.rememberArtworkPalette
import dev.follow.music.ui.theme.windowSizeOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/**
 * 桌面端悬浮歌词窗口。
 *
 * 设置里开启悬浮歌词后创建一个置顶、无边框、透明的独立窗口显示当前歌词；
 * 拖动窗口可改变位置，关闭窗口或在设置里关闭都会停止显示。
 * 样式与歌词内容直接读取共享层状态，修改后立即生效。
 */
@Composable
fun FloatingLyricsDesktopHost() {
    // 窗口状态提升到开关判断之前：关闭再开启时保留上次拖动后的位置与尺寸。
    val windowState = rememberWindowState(
        size = DpSize(640.dp, 140.dp),
        position = WindowPosition(Alignment.TopCenter),
    )
    if (!FloatingLyricsHost.running) return
    val state = remember { AppState.get() }
    val style = state.floatingLyrics.style
    val lines = state.lyrics?.lines.orEmpty()
    val playback = state.playback
    val track = state.displayedTrack(playback.value.trackId)
    val lyricOffset = track?.lyricOffsetMs ?: 0L
    val isPlaying by remember(state) {
        playback.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsState(playback.value.isPlaying)
    val durationMs by remember(state) {
        playback.map { it.durationMs }.distinctUntilChanged()
    }.collectAsState(playback.value.durationMs)
    val coverUrl = track?.coverUrl ?: playback.value.coverUrl
    val palette = rememberArtworkPalette(coverUrl)

    Window(
        onCloseRequest = { FloatingLyricsHost.stop() },
        state = windowState,
        title = "Follow 悬浮歌词",
        undecorated = true,
        transparent = true,
        resizable = false,
        alwaysOnTop = true,
    ) {
        val density = LocalDensity.current
        val maxContentWidthPx = with(density) {
            (windowState.size.width * style.maxWidthFraction).roundToPx()
        }.coerceAtLeast(1)
        FollowTheme(appearance = state.appearance, artworkSeed = palette.seed) {
            CompositionLocalProvider(
                LocalArtworkPalette provides palette,
                LocalWindowSize provides windowSizeOf(LocalWindowInfo.current.containerDpSize),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val slop = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                    change.consume()
                                }
                                if (slop != null) {
                                    WindowsWindowChrome.beginDragLoop(window)
                                    drag(slop.id) { change -> change.consume() }
                                }
                            }
                        },
                ) {
                    FloatingLyricsCanvas(
                        lines = lines,
                        style = style,
                        positionProvider = {
                            Playback.controller.progress.value.positionMs - lyricOffset
                        },
                        modifier = Modifier.fillMaxSize(),
                        isPlaying = isPlaying,
                        progressProvider = {
                            if (durationMs > 0L) {
                                (Playback.controller.progress.value.positionMs.toFloat() / durationMs)
                                    .coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                        },
                        maxContentWidthPx = maxContentWidthPx,
                    )
                }
            }
        }
    }
}
