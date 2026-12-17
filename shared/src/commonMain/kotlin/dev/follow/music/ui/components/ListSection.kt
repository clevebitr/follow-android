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

/** 无图标条目的文字左缩进，等于条目的水平内边距。 */
private val PlainTextInset = 16.dp

/** 有图标条目的文字左缩进：内边距 + 图标宽 + 图标与文字的间距。 */
private val IconTextInset = 50.dp

// 分隔线跟着条目走，不要固定缩进值
// agents see: .agents/memories/codes/ui-ListSection.md#分组列表的排版约束
/**
 * 分组列表。
 *
 * 一组条目共用一张卡片，组标题在外、条目在内，条目之间用缩进分隔线切开。
 * 设置页、以后的关于页都按这个结构排，避免每处各写一套卡片与留白。
 */
@Composable
fun ListSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = FollowTypeEmphasized.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp, bottom = 8.dp),
        )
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
 * 分组内的一条。
 *
 * 左边图标、中间标题与说明、右边尾部内容；带 [onClick] 时整行可点。
 * 说明文字可以是等宽字体，用于路径与文件名这类需要逐字核对的内容。
 * 图标位也可以用 [leading] 放色点这类自绘图形，占位与图标相同，文字与分隔线自然对齐。
 *
 * 分隔线由条目自己画（[divider]），缩进随「有没有图标位」变化：
 * 有图标位的对齐到文字，没有的则对齐到内边距，不会出现线头悬空的一截。
 */
@Composable
fun ListSectionItem(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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

/** 分组内的分隔线；[inset] 由条目按自己的文字缩进给出。 */
@Composable
fun ListSectionDivider(modifier: Modifier = Modifier, inset: Dp = PlainTextInset) {
    HorizontalDivider(
        modifier = modifier.padding(start = inset),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
    )
}

/** 分组内的纯自定义内容块，用于按钮行这类不是标准条目的部分。 */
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
 * 按钮按内容取宽，放不下就折行：窄屏上宁可折成两行，
 * 也不要把「清理歌词与封面」这类名字挤成半个词。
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

/** 分组内的动作按钮：文字不换行，宽度由内容决定。 */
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

/** 条目尾部的数值文字，统一强调色与等宽数字。 */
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
