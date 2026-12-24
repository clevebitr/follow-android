package dev.follow.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius

/**
 * 带标题的分组卡片，标题行支持尾部插槽，内容由 [content] 提供。
 *
 * 用于统计墙等卡片式分区，颜色与字体取自当前 [MaterialTheme]。
 */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    titleColor: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    titleStyle: TextStyle? = null,
    shape: Shape = MaterialTheme.shapes.large,
    contentPadding: PaddingValues = PaddingValues(vertical = 8.dp),
    titleTrailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = containerColor,
    ) {
        Column(modifier = Modifier.padding(contentPadding)) {
            if (titleTrailing != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = titleStyle ?: MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    titleTrailing()
                }
            } else {
                Text(
                    text = title,
                    style = titleStyle ?: MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            content()
        }
    }
}

/**
 * 通用列表行：可选前置内容、标题与副标题、可选尾部插槽。
 *
 * 颜色与字体取自当前 [MaterialTheme]，容器由调用方提供。
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    titleStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    subtitleMaxLines: Int = 2,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
) {
    val rowModifier = if (onClick != null) {
        modifier.roundedHoverClickable(
            shape = RoundedCornerShape(FollowRadius.medium),
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        modifier
    }
    Row(
        modifier = rowModifier.padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(16.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = titleStyle,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = subtitleStyle,
                    color = subtitleColor,
                    maxLines = subtitleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/**
 * 指标卡片：顶部为图标与标签，底部为强调显示的数值。
 *
 * [iconInlineWithLabel] 为 true 时图标与标签同行，否则图标位于标签上方。
 */
@Composable
fun StatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconSize: Dp = 20.dp,
    iconInlineWithLabel: Boolean = false,
    onClick: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.large,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    valueStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    labelStyle: TextStyle = MaterialTheme.typography.labelSmall,
) {
    val cardColors = CardDefaults.cardColors(containerColor = containerColor)
    val content: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (iconInlineWithLabel) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(iconSize),
                        )
                    }
                    Text(
                        text = label,
                        style = labelStyle,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Column {
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(iconSize),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        text = label,
                        style = labelStyle,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = value,
                style = valueStyle,
                fontWeight = FontWeight.Medium,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            colors = cardColors,
            content = content,
        )
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = cardColors,
            content = content,
        )
    }
}

/** 堆叠柱状图的一根柱子：各段数值自下而上堆叠，[dimmed] 表示未完成的柱子。 */
data class BarStack(val values: List<Float>, val dimmed: Boolean = false)

/**
 * 竖向堆叠柱状图：每根柱子按 [segmentColors] 分段着色，柱高按共享的 [maxTotal] 归一化。
 */
@Composable
fun StackedBarChart(
    bars: List<BarStack>,
    segmentColors: List<Color>,
    modifier: Modifier = Modifier,
    maxTotal: Float? = null,
    barWidthFraction: Float = 0.6f,
    gridLineCount: Int = 4,
    gridColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    dimmedAlpha: Float = 0.45f,
    cornerRadius: Dp = 3.dp,
) {
    if (bars.isEmpty() || segmentColors.isEmpty()) {
        Canvas(modifier) {}
        return
    }
    val resolvedMax = barScale(bars, maxTotal)

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val radiusPx = cornerRadius.toPx()

        val divisions = gridLineCount.coerceAtLeast(1)
        for (i in 0..divisions) {
            val y = h * i.toFloat() / divisions
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        val slot = w / bars.size
        val barWidth = slot * barWidthFraction.coerceIn(0.05f, 1f)

        bars.forEachIndexed { index, bar ->
            val slotStart = slot * index
            val left = slotStart + (slot - barWidth) / 2f
            val alpha = if (bar.dimmed) dimmedAlpha else 1f
            var yCursor = h
            val topSegment = bar.values.indexOfLast { it.isFinite() && it > 0f }
            bar.values.forEachIndexed { segIndex, value ->
                if (!value.isFinite() || value <= 0f) return@forEachIndexed
                val segHeight = (value / resolvedMax * h).toFloat()
                val top = (yCursor - segHeight).coerceAtLeast(0f)
                val segmentColor = segmentColors[segIndex.coerceAtMost(segmentColors.lastIndex)]
                val color = segmentColor.copy(alpha = segmentColor.alpha * alpha)
                if (segIndex == topSegment && radiusPx > 0f) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, yCursor - top),
                        cornerRadius = CornerRadius(radiusPx, radiusPx),
                    )
                } else {
                    drawRect(
                        color = color,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, yCursor - top),
                    )
                }
                yCursor = top
            }
        }
    }
}

/** 只累加图表能够绘制的有限正值段；无有效数据时取 1 避免除零。 */
private fun barScale(bars: List<BarStack>, explicit: Float?): Double {
    if (explicit != null && explicit.isFinite()) {
        return if (explicit > 0f) explicit.toDouble() else 1.0
    }
    val tallest = bars.maxOfOrNull { bar ->
        bar.values.sumOf { if (it.isFinite() && it > 0f) it.toDouble() else 0.0 }
    } ?: 0.0
    return if (tallest > 0.0) tallest else 1.0
}
