package dev.follow.music.ui.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.follow.music.core.FloatingLyricsAlignment
import dev.follow.music.core.FloatingLyricsLimits
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import kotlin.math.roundToInt

/** 样式页的帮助内容。 */
private val FloatingLyricsHelp = HelpContent(
    title = "关于悬浮歌词",
    paragraphs = listOf(
        "浮层只跟随本应用的播放，不读取其他音乐应用。",
        "需要「显示在其他应用上层」权限，开启后可以拖到任意位置，双击临时隐藏。",
        "暂停 3 秒后会淡到半透明，恢复播放立刻还原；锁屏时浮层自动隐藏。",
        "样式改动即时生效，位置与样式都存在本机。",
    ),
)

/**
 * 悬浮歌词的样式设置页。
 *
 * 顶部是与浮层完全相同的预览（同一个画布组件），下方按 MD3E 分组卡片放参数：
 * 改一下上面立刻能看到结果，不必先把浮层打开再慢慢试。
 */
@Composable
fun FloatingLyricsStyleScreen(state: FollowAppState, modifier: Modifier = Modifier) {
    val style = state.floatingLyrics.style
    val topBar = rememberFollowTopBarState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        FollowTopBar(
            title = "悬浮歌词样式",
            state = topBar,
            navigationIcon = {
                IconButton(onClick = { state.back() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            },
            actions = { HelpHint(help = FloatingLyricsHelp) },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = LocalBottomBarsInset.current + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item { StylePreview(style = style) }

            item {
                ListSection("文字") {
                    ListSectionContent(divider = true) {
                        StyleSlider(
                            label = "字号",
                            valueText = "${style.textSizeSp.roundToInt()} sp",
                            value = style.textSizeSp,
                            range = FloatingLyricsLimits.TextSizeMinSp..FloatingLyricsLimits.TextSizeMaxSp,
                            steps = ((FloatingLyricsLimits.TextSizeMaxSp - FloatingLyricsLimits.TextSizeMinSp) / 2).toInt() - 1,
                            onChange = { value -> state.previewFloatingLyricsStyle(style.copy(textSizeSp = value)) },
                            onChangeDone = { state.commitFloatingLyricsStyle() },
                        )
                        Spacer(Modifier.height(10.dp))
                        ChoiceRow(
                            label = "字重",
                            options = FloatingLyricsLimits.FontWeights.map { weight ->
                                weight to when (weight) {
                                    400 -> "常规"
                                    500 -> "中黑"
                                    600 -> "中粗"
                                    else -> "粗体"
                                }
                            },
                            selected = style.fontWeight,
                            onSelect = { weight -> state.updateFloatingLyricsStyle(style.copy(fontWeight = weight)) },
                        )
                    }

                    ListSectionContent(divider = true) {
                        ColorRow(
                            label = "文字色",
                            selected = style.textColorArgb,
                            onSelect = { argb -> state.updateFloatingLyricsStyle(style.copy(textColorArgb = argb)) },
                        )
                        Spacer(Modifier.height(12.dp))
                        ColorRow(
                            label = "已唱高亮",
                            selected = style.highlightColorArgb,
                            onSelect = { argb -> state.updateFloatingLyricsStyle(style.copy(highlightColorArgb = argb)) },
                        )
                    }

                    ListSectionContent {
                        ChoiceRow(
                            label = "对齐",
                            options = FloatingLyricsAlignment.entries.map { it to it.label },
                            selected = style.alignment,
                            onSelect = { alignment -> state.updateFloatingLyricsStyle(style.copy(alignment = alignment)) },
                        )
                    }
                }
            }

            item {
                ListSection("底板与尺寸") {
                    ListSectionContent(divider = true) {
                        StyleSlider(
                            label = "底板不透明度",
                            valueText = "${(style.backgroundAlpha * 100).roundToInt()}%",
                            value = style.backgroundAlpha,
                            range = FloatingLyricsLimits.BackgroundAlphaMin..FloatingLyricsLimits.BackgroundAlphaMax,
                            steps = 19,
                            onChange = { value -> state.previewFloatingLyricsStyle(style.copy(backgroundAlpha = value)) },
                            onChangeDone = { state.commitFloatingLyricsStyle() },
                        )
                        Spacer(Modifier.height(10.dp))
                        StyleSlider(
                            label = "圆角",
                            valueText = "${style.cornerRadiusDp.roundToInt()} dp",
                            value = style.cornerRadiusDp,
                            range = 0f..FloatingLyricsLimits.CornerRadiusMaxDp,
                            steps = (FloatingLyricsLimits.CornerRadiusMaxDp / 2).toInt() - 1,
                            onChange = { value -> state.previewFloatingLyricsStyle(style.copy(cornerRadiusDp = value)) },
                            onChangeDone = { state.commitFloatingLyricsStyle() },
                        )
                        Spacer(Modifier.height(10.dp))
                        StyleSlider(
                            label = "内边距",
                            valueText = "${style.horizontalPaddingDp.roundToInt()} dp",
                            value = style.horizontalPaddingDp,
                            range = FloatingLyricsLimits.PaddingMinDp..FloatingLyricsLimits.PaddingMaxDp,
                            steps = ((FloatingLyricsLimits.PaddingMaxDp - FloatingLyricsLimits.PaddingMinDp) / 2).toInt() - 1,
                            onChange = { value ->
                                state.previewFloatingLyricsStyle(
                                    style.copy(horizontalPaddingDp = value, verticalPaddingDp = value * 0.55f),
                                )
                            },
                            onChangeDone = { state.commitFloatingLyricsStyle() },
                        )
                        Spacer(Modifier.height(10.dp))
                        StyleSlider(
                            label = "最大宽度",
                            valueText = "${(style.maxWidthFraction * 100).roundToInt()}%",
                            value = style.maxWidthFraction,
                            range = FloatingLyricsLimits.MaxWidthMinFraction..FloatingLyricsLimits.MaxWidthMaxFraction,
                            steps = 11,
                            onChange = { value -> state.previewFloatingLyricsStyle(style.copy(maxWidthFraction = value)) },
                            onChangeDone = { state.commitFloatingLyricsStyle() },
                        )
                    }

                    ListSectionContent {
                        ChoiceRow(
                            label = "行数",
                            options = (0..FloatingLyricsLimits.ContextLinesMax).map { context ->
                                (context * 2 + 1) to "${context * 2 + 1} 行"
                            },
                            selected = style.contextLines,
                            onSelect = { context -> state.updateFloatingLyricsStyle(style.copy(contextLines = context)) },
                        )
                    }
                }
            }

            item {
                ListSection("行为") {
                    ListSectionItem(
                        title = "暂停时淡出",
                        detail = "暂停 3 秒后淡到 30% 不透明度，恢复播放立刻还原",
                        divider = false,
                        trailing = {
                            Switch(
                                checked = style.fadeWhenPaused,
                                onCheckedChange = { value ->
                                    state.updateFloatingLyricsStyle(style.copy(fadeWhenPaused = value))
                                },
                            )
                        },
                    )
                }
            }

            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { state.resetFloatingLyricsStyle() }) { Text("恢复默认样式") }
                }
            }
        }
    }
}

/**
 * 预览区：画在一块与真实桌面等高的深色底上。
 *
 * 预览用的是浮层同一个 [FloatingLyricsCanvas]，因此字号、圆角、高亮的观感就是最终效果。
 */
@Composable
private fun StylePreview(style: FloatingLyricsStyle) {
    val demoPosition = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos { nanos -> demoPosition.longValue = (nanos / 1_000_000L) % PreviewLoopMs }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FollowSectionCaption(text = "预览", modifier = Modifier.padding(start = 4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .background(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(FollowRadius.extraLarge),
                ),
            contentAlignment = Alignment.Center,
        ) {
            FloatingLyricsCanvas(
                lines = PreviewLines,
                style = style,
                positionProvider = { demoPosition.longValue },
                modifier = Modifier.padding(12.dp),
            )
        }
    }
}

/** 预览循环一圈的时长：三行唱完再来一遍。 */
private const val PreviewLoopMs = 9_000L

/** 预览用的三行歌词，带词级时间轴，用来演示逐字扫色。 */
private val PreviewLines: List<LyricLine> = listOf(
    LyricLine(
        startMs = 0,
        endMs = 3_000,
        text = "风吹过的 瞬间",
        words = words("风吹过的 ", 0, 1_600) + words("瞬间", 1_600, 3_000),
    ),
    LyricLine(
        startMs = 3_000,
        endMs = 6_000,
        text = "我听见你的名字",
        words = words("我听见你的", 3_000, 5_000) + words("名字", 5_000, 6_000),
    ),
    LyricLine(
        startMs = 6_000,
        endMs = 9_000,
        text = "在人群里回响",
        words = words("在人群里 ", 6_000, 7_800) + words("回响", 7_800, 9_000),
    ),
)

/** 把一段文本按四个字一组切成词：只为让扫色看起来连续。 */
private fun words(text: String, startMs: Long, endMs: Long): List<LyricWord> {
    val chunkSize = 4
    val chunks = text.chunked(chunkSize)
    if (chunks.isEmpty()) return emptyList()
    val step = (endMs - startMs) / chunks.size
    return chunks.mapIndexed { index, chunk ->
        LyricWord(
            text = chunk,
            startMs = startMs + step * index,
            endMs = startMs + step * (index + 1),
        )
    }
}

/** 一行滑杆：左边标签、右边当前值，下面一条滑杆。 */
@Composable
private fun StyleSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onChangeDone: ((Float) -> Unit)? = null,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = { onChangeDone?.invoke(value) },
            valueRange = range,
            steps = steps.coerceAtLeast(0),
        )
    }
}

/** 一行单选芯片：字重、对齐、行数共用。 */
@Composable
private fun <T> ChoiceRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                FilterChip(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    label = { Text(text, textAlign = TextAlign.Center) },
                )
            }
        }
    }
}

/** 色板：给几组够用的选项，不做取色器，避免浮层上出现过于随意的颜色。 */
private val ColorChoices = listOf(
    0xFFFFFFFF,
    0xFFE8E2F5,
    0xFFD6C8FF,
    0xFF9CC7FF,
    0xFFFFD9A8,
    0xFF141218,
)

@Composable
private fun ColorRow(
    label: String,
    selected: Long,
    onSelect: (Long) -> Unit,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ColorChoices.forEach { argb ->
                val color = Color(argb)
                val isSelected = argb == selected
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(color = color, shape = CircleShape)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                            shape = CircleShape,
                        )
                        .clickable { onSelect(argb) },
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(8.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
        }
    }
}
