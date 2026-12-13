package dev.follow.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 歌词偏移面板。
 *
 * 偏移量直接写进曲目并随曲库落盘，换曲、重启、重新取词都会沿用，
 * 因此这里不设「保存」按钮：每按一次就生效，关掉面板即视为改好了。
 * 步进取 0.1 秒与 0.5 秒两档：细调靠前者，跑偏远了用后者快速拉回。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricOffsetSheet(state: FollowAppState) {
    val panel = state.offsetPanel
    if (!panel.visible) return

    val track = state.trackById(panel.trackId) ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { state.closeLyricOffsetPanel() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = "歌词偏移",
                style = FollowTypeEmphasized.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(18.dp))

            Text(
                text = formatOffsetLabel(track.lyricOffsetMs),
                style = FollowTypeEmphasized.headlineSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "正数表示歌词比声音晚出现，负数表示提前出现",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OffsetButton("−0.5 秒", Modifier.weight(1f)) { state.adjustLyricOffset(track.id, -500L) }
                OffsetButton("−0.1 秒", Modifier.weight(1f)) { state.adjustLyricOffset(track.id, -100L) }
                OffsetButton("+0.1 秒", Modifier.weight(1f)) { state.adjustLyricOffset(track.id, 100L) }
                OffsetButton("+0.5 秒", Modifier.weight(1f)) { state.adjustLyricOffset(track.id, 500L) }
            }

            Spacer(Modifier.height(14.dp))

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "调整按曲目保存，下次播放自动沿用",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { state.resetLyricOffset(track.id) },
                    enabled = track.lyricOffsetMs != 0L,
                ) {
                    Text("重置为 0")
                }
            }
        }
    }
}

@Composable
private fun OffsetButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(FollowRadius.large),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 10.dp),
        modifier = modifier,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
