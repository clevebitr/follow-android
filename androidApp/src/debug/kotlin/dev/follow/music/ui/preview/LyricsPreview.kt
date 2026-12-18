package dev.follow.music.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.follow.music.core.LyricLine
import dev.follow.music.ui.lyrics.AppleMusicLyrics
import dev.follow.music.ui.theme.FollowTheme

/**
 * 歌词页的预览。
 *
 * 逐字、折行、行级、前奏圆点、对唱和声五种样本分别对应渲染逻辑的五个分支，
 * 修改擦色、排版、圆点或副行渲染时可参考这几张预览。
 * 位置取固定时间点，预览保持静止，便于对比改动前后。
 */
@Preview(name = "歌词 · 逐字", widthDp = 360, heightDp = 640)
@Composable
fun LyricsWordByWordPreview() {
    LyricsStage(lines = LyricSamples.wordByWord, positionMs = 8_600L)
}

@Preview(name = "歌词 · 折行", widthDp = 360, heightDp = 640)
@Composable
fun LyricsWrappedPreview() {
    LyricsStage(lines = LyricSamples.wrapped, positionMs = 8_900L)
}

@Preview(name = "歌词 · 行级", widthDp = 360, heightDp = 640)
@Composable
fun LyricsLineLevelPreview() {
    LyricsStage(lines = LyricSamples.lineLevel, positionMs = 5_400L)
}

@Preview(name = "歌词 · 前奏圆点", widthDp = 360, heightDp = 640)
@Composable
fun LyricsInterludePreview() {
    LyricsStage(lines = LyricSamples.withInterlude, positionMs = 2_500L)
}

@Preview(name = "歌词 · 对唱和声", widthDp = 360, heightDp = 640)
@Composable
fun LyricsBackingPreview() {
    LyricsStage(lines = LyricSamples.withBacking, positionMs = 2_400L)
}

@Preview(name = "歌词 · 空态", widthDp = 360, heightDp = 640)
@Composable
fun LyricsEmptyPreview() {
    LyricsStage(lines = emptyList(), positionMs = 0L)
}

@Composable
private fun LyricsStage(lines: List<LyricLine>, positionMs: Long) {
    FollowTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 24.dp),
        ) {
            AppleMusicLyrics(
                lines = lines,
                position = { positionMs },
                // 暂停状态下只使用给定位置，不做逐帧外推，预览因此固定在同一帧。
                isPlaying = false,
                onSeek = {},
                emptyContent = {
                    androidx.compose.material3.Text(
                        text = "还没有歌词",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }
    }
}
