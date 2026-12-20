package dev.follow.music.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/** 无图标条目的文字左缩进，与条目的水平内边距一致。 */
private val PlainTextInset = 16.dp

/** 有图标条目的文字左缩进，为水平内边距、图标宽度与图标文字间距之和。 */
private val IconTextInset = 50.dp

// 分隔线缩进随条目是否含图标变化
// agents see: .agents/memories/codes/ui-ListSection.md#分组列表的排版约束
/**
 * 分组列表。
 *
 * 同一组条目共用一张卡片，组标题在卡片外，条目之间用带缩进的分隔线分隔。
 * 传入 [help] 时在组标题旁显示问号入口，本组说明收进该面板而不占用条目行。
 * 设置页按此结构排列，避免每处各写一套卡片与留白。
 */
@Composable
fun ListSection(
    title: String,
    modifier: Modifier = Modifier,
    help: HelpContent? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (help == null) {
            Text(
                text = title,
                style = FollowTypeEmphasized.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp, bottom = 8.dp),
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = FollowTypeEmphasized.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                HelpHint(help = help)
            }
        }
        Surface(
            shape = RoundedCornerShape(FollowRadius.extraLarge),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

/**
 * 分组列表中的单个条目。
 *
 * 左侧为图标位，中间为标题与说明，右侧为尾部内容；提供 [onClick] 时整行可点击。
 * [warning] 不为空时在说明上方显示一行警示文字，用于调试版本等需要立即注意的提示。
 * [titleMaxLines] 控制标题行数，版本号等较长标题可以换成两行显示。
 * [monospaceDetail] 为真时说明文字使用等宽字体，用于路径与文件名等需要逐字核对的内容。
 * [leading] 可替代图标放置色点等自绘图形，占位尺寸与图标相同，文字与分隔线随之对齐。
 *
 * 设置 [divider] 时在条目下方绘制分隔线，缩进根据是否有图标位决定：
 * 有图标位时对齐文字起始位置，没有时对齐水平内边距。
 */
@Composable
fun ListSectionItem(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    warning: String? = null,
    titleMaxLines: Int = 1,
    monospaceDetail: Boolean = false,
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    destructive: Boolean = false,
    divider: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val titleColor = if (destructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconColor = if (destructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val base = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    val hasLeading = icon != null || leading != null

    Column(modifier = base.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                leading != null -> {
                    Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                        leading()
                    }
                    Spacer(Modifier.width(14.dp))
                }

                icon != null -> {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!warning.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!detail.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = detail,
                        style = if (monospaceDetail) {
                            MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        } else {
                            MaterialTheme.typography.bodySmall
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }

        if (divider) {
            ListSectionDivider(inset = if (hasLeading) IconTextInset else PlainTextInset)
        }
    }
}

/** 分组内的分隔线，[inset] 由调用方按文字缩进传入。 */
@Composable
fun ListSectionDivider(modifier: Modifier = Modifier, inset: Dp = PlainTextInset) {
    HorizontalDivider(
        modifier = modifier.padding(start = inset),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
    )
}

/** 分组内的自定义内容块，用于按钮行等非标准条目内容。 */
@Composable
fun ListSectionContent(
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            content = content,
        )
        if (divider) {
            ListSectionDivider()
        }
    }
}

/**
 * 分组内的动作行。
 *
 * 按钮宽度由内容决定，单行放不下时整体换到下一行，
 * 避免窄屏上截断较长的按钮文字。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListSectionActions(
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    content: @Composable FlowRowScope.() -> Unit,
) {
    ListSectionContent(modifier = modifier, divider = divider) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** 分组内的动作按钮，文字不换行，宽度由内容决定。 */
@Composable
fun ListSectionButton(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    tonal: Boolean = true,
) {
    val content: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }

    if (tonal) {
        FilledTonalButton(onClick = onClick, content = content)
    } else {
        OutlinedButton(onClick = onClick, content = content)
    }
}

/** 条目尾部的数值文字，统一使用强调色和等宽数字。 */
@Composable
fun ListSectionValue(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = color,
        maxLines = 1,
    )
}
