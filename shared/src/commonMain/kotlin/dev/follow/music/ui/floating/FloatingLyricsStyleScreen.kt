package dev.follow.music.ui.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import dev.follow.music.core.FloatingLyricsStyle
import dev.follow.music.core.FloatingLyricsStyleSection
import dev.follow.music.core.FloatingLyricsStyleSpec
import dev.follow.music.core.LyricLine
import dev.follow.music.core.LyricWord
import dev.follow.music.ui.components.FollowSectionCaption
import dev.follow.music.ui.components.FollowTopBar
import dev.follow.music.ui.components.HelpContent
import dev.follow.music.ui.components.HelpHint
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionContent
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.LocalBottomBarsInset
import dev.follow.music.ui.components.rememberFollowTopBarState
import dev.follow.music.ui.components.topEdgeFade
import dev.follow.music.ui.components.roundedHoverClickable
import dev.follow.music.ui.link.LanLinkTopBarAction
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.back
import dev.follow.music.ui.state.commitFloatingLyricsStyle
import dev.follow.music.ui.state.previewFloatingLyricsStyle
import dev.follow.music.ui.state.resetFloatingLyricsStyle
import dev.follow.music.ui.state.updateFloatingLyricsStyle
import dev.follow.music.ui.theme.FollowRadius

/** 样式页的帮助内容。 */
private val FloatingLyricsHelp = HelpContent(
    title = "关于悬浮歌词",
    paragraphs = listOf(
        "浮层只跟随本应用的播放，不读取其他音乐应用。",
        "需要「显示在其他应用上层」权限，开启后可以拖到任意位置，双击临时隐藏。",
        "点一下浮层会浮出小锁，锁住后位置不再被拖动；解锁在设置页或通知栏。",
        "暂停 3 秒后会淡到半透明，恢复播放立刻还原；锁屏时浮层自动隐藏。",
        "样式改动即时生效，位置与样式都存在本机。",
    ),
)

/**
 * 悬浮歌词的样式设置页。
 *
 * 顶部预览与浮层使用同一个画布组件，下方按分组卡片列出参数，
 * 修改后可直接看到效果。
 */
@Composable
fun FloatingLyricsStyleScreen(state: FollowAppState, modifier: Modifier = Modifier) {
    val style = state.floatingLyrics.style
    val topBar = rememberFollowTopBarState()

    // 样式页是设置分区的下级页，不铺不透明底色，让整窗的环境色场透出来
    Column(modifier = modifier.fillMaxSize()) {
        FollowTopBar(
            title = "悬浮歌词样式",
            state = topBar,
            navigationIcon = {
                IconButton(onClick = { state.back() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                HelpHint(help = FloatingLyricsHelp)
                LanLinkTopBarAction(state = state)
            },
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBar.nestedScrollConnection)
                .topEdgeFade(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = LocalBottomBarsInset.current.value + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item { StylePreview(style = style) }

            item {
                ListSection("预设") {
                    ListSectionContent {
                        ChoiceRow(
                            label = "整套切换",
                            options = FloatingLyricsStyleSpec.presets.map { preset -> preset.label to preset.label },
                            selected = FloatingLyricsStyleSpec.presets
                                .firstOrNull { it.style == style }?.label.orEmpty(),
                            onSelect = { label ->
                                FloatingLyricsStyleSpec.presets
                                    .firstOrNull { it.label == label }
                                    ?.let { state.updateFloatingLyricsStyle(it.style) }
                            },
                        )
                    }
                }
            }

            item {
                ListSection(FloatingLyricsStyleSection.Text.title) {
                    ListSectionContent(divider = true) {
                        SliderRows(section = FloatingLyricsStyleSection.Text, style = style, state = state)
                    }

                    ListSectionContent(divider = true) {
                        ChoiceRow(
                            label = "字重",
                            options = FloatingLyricsStyleSpec.weights,
                            selected = style.fontWeight,
                            onSelect = { weight ->
                                state.updateFloatingLyricsStyle(style.copy(fontWeight = weight))
                            },
                        )
                    }

                    ListSectionContent(divider = true) {
                        ColorRow(
                            label = "文字色",
                            selected = style.textColorArgb,
                            onSelect = { argb -> state.updateFloatingLyricsStyle(style.copy(textColorArgb = argb)) },
                        )
                    }

                    ListSectionContent {
                        ChoiceRow(
                            label = "对齐",
                            options = FloatingLyricsAlignment.entries.map { it to it.label },
                            selected = style.alignment,
                            onSelect = { alignment ->
                                state.updateFloatingLyricsStyle(style.copy(alignment = alignment))
                            },
                        )
                    }
                }
            }

            item {
                ListSection(FloatingLyricsStyleSection.Panel.title) {
                    ListSectionContent {
                        SliderRows(section = FloatingLyricsStyleSection.Panel, style = style, state = state)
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
 * 样式预览区，绘制在固定深色的底板上。
 *
 * 预览与浮层共用同一个 [FloatingLyricsCanvas]，字号、圆角与高亮的显示效果与实际一致。
 * 底板固定为深色，不跟随应用主题，因为白字预设放在浅色底上无法看清。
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
                    color = PreviewBackdrop,
                    shape = RoundedCornerShape(FollowRadius.extraLarge),
                ),
            contentAlignment = Alignment.Center,
        ) {
            FloatingLyricsCanvas(
                lines = PreviewLines,
                style = style,
                positionProvider = { demoPosition.longValue },
                modifier = Modifier.padding(12.dp),
                // 预览同时绘制进度描边，演示计时器循环一周正好走满整圈。
                progressProvider = { demoPosition.longValue.toFloat() / PreviewLoopMs.toFloat() },
            )
        }
    }
}

/** 预览底板的固定深色，与浮层默认底板色一致。 */
private val PreviewBackdrop = Color(0xFF141218)

/** 预览循环一次的时长，三行歌词演示完毕后重新开始。 */
private const val PreviewLoopMs = 9_000L

/** 预览用的三行歌词，带逐词时间轴，用于演示逐字扫色。 */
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

/** 把文本按每四个字一组切分，使逐字扫色的过渡保持连续。 */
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

/**
 * 渲染某一节内的全部滑杆，参数定义来自 [FloatingLyricsStyleSpec]。
 *
 * 范围、步长、单位、文案与读写均由参数表定义，
 * 此组件只负责布局，新增参数无需修改本文件。
 */
@Composable
private fun SliderRows(
    section: FloatingLyricsStyleSection,
    style: FloatingLyricsStyle,
    state: FollowAppState,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FloatingLyricsStyleSpec.slidersIn(section).forEach { slider ->
            val value = slider.read(style)
            StyleSlider(
                label = slider.label,
                valueText = slider.display(value),
                value = value,
                range = slider.min..slider.max,
                steps = slider.steps,
                onChange = { next -> state.previewFloatingLyricsStyle(slider.write(style, next)) },
                onChangeDone = { state.commitFloatingLyricsStyle() },
            )
        }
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

/** 一行单选芯片：字重与对齐共用。 */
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

/** 预设色板，不提供自由取色，避免浮层出现不适用的颜色。 */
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
                        .roundedHoverClickable(shape = CircleShape) { onSelect(argb) },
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
