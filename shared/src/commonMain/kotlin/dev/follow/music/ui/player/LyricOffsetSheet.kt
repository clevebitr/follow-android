package dev.follow.music.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.FollowTypeEmphasized

// 偏移面板三档粒度，手填值同步回曲目
// agents see: .agents/memories/codes/ui-PlayerScreen.md#偏移面板的三档粒度
/**
 * 歌词偏移面板。
 *
 * 提供粗调、细调与手填毫秒三种调整方式。偏移量直接写入曲目并随曲库保存，
 * 换曲与重启后仍然有效，因此不设保存按钮，每次调整立即生效。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricOffsetSheet(state: FollowAppState) {
    val panel = state.offsetPanel
    if (!panel.visible) return

    val track = state.trackById(panel.trackId) ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var draft by remember(track.id) { mutableStateOf(track.lyricOffsetMs.toString()) }
    var inputError by remember(track.id) { mutableStateOf(false) }

    // 按钮调整后同步手填框，避免输入框显示旧值。
    LaunchedEffect(track.lyricOffsetMs) {
        draft = track.lyricOffsetMs.toString()
        inputError = false
    }

    fun applyDraft() {
        val parsed = draft.trim().toLongOrNull()
        if (parsed == null) {
            inputError = true
            return
        }
        inputError = false
        state.setLyricOffset(track.id, parsed)
    }

    // 面板仍占满宽度，内容限制最大宽度并居中。
    val window = LocalWindowSize.current

    ModalBottomSheet(
        onDismissRequest = { state.closeLyricOffsetPanel() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = window.sheetMaxWidth)
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "歌词偏移",
                style = FollowTypeEmphasized.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = offsetValueText(track.lyricOffsetMs),
                    style = FollowTypeEmphasized.displaySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "ms",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Text(
                text = "正数表示歌词比声音晚出现，负数表示提前出现",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(16.dp))

            OffsetRow(
                label = "粗调",
                values = listOf(
                    OffsetStep("−0.5 秒", -500L),
                    OffsetStep("−0.1 秒", -100L),
                    OffsetStep("+0.1 秒", 100L),
                    OffsetStep("+0.5 秒", 500L),
                ),
                onStep = { step -> state.adjustLyricOffset(track.id, step) },
            )

            Spacer(Modifier.height(8.dp))

            OffsetRow(
                label = "细调",
                values = listOf(
                    OffsetStep("−10", -10L),
                    OffsetStep("−5", -5L),
                    OffsetStep("+5", 5L),
                    OffsetStep("+10", 10L),
                ),
                onStep = { step -> state.adjustLyricOffset(track.id, step) },
            )

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        inputError = false
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("手填毫秒") },
                    singleLine = true,
                    isError = inputError,
                    supportingText = if (inputError) {
                        { Text("请输入整数，例如 350 或 -120") }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { applyDraft() }),
                    shape = RoundedCornerShape(FollowRadius.large),
                )
                FilledTonalButton(
                    onClick = { applyDraft() },
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text("应用")
                }
            }

            Spacer(Modifier.height(10.dp))

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            Spacer(Modifier.height(6.dp))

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
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(3.dp))
                    Text("重置")
                }
            }
        }
    }
}

/** 单档步进按钮的数据：显示文案与毫秒增量。 */
private data class OffsetStep(val label: String, val deltaMs: Long)

/**
 * 一行步进按钮，左侧为档位说明，右侧为四个等宽按钮。
 *
 * 说明文字使用固定宽度，按钮平分剩余宽度，使粗调行与细调行的按钮上下对齐。
 */
@Composable
private fun OffsetRow(
    label: String,
    values: List<OffsetStep>,
    onStep: (Long) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(30.dp),
        )
        values.forEach { step ->
            OutlinedButton(
                onClick = { onStep(step.deltaMs) },
                shape = RoundedCornerShape(FollowRadius.large),
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = step.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 返回带符号的偏移数值，单位由调用方单独显示。 */
private fun offsetValueText(offsetMs: Long): String = when {
    offsetMs > 0L -> "+$offsetMs"
    else -> offsetMs.toString()
}
