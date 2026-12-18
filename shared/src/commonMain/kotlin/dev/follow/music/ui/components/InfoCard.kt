package dev.follow.music.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 信息卡片。
 *
 * 播放页信息区、趋势页与统计页共用此容器：可选的分组标题加一块内容，
 * 圆角与内边距统一，避免每处重复书写 Surface 与留白。
 *
 * 配色由调用方给出：播放页显示在封面模糊层之上，需要半透明白色；
 * 普通页面使用默认容器色即可。
 */
@Composable
fun InfoCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = containerColor,
        contentColor = contentColor,
        border = border,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = FollowTypeEmphasized.labelLarge,
                    color = contentColor.copy(alpha = 0.66f),
                )
                Column(modifier = Modifier.padding(top = 10.dp), content = content)
            } else {
                content()
            }
        }
    }
}

/**
 * 卡片内的一格指标：数值在上、说明在下。
 *
 * 多个单元格并排时的等宽由外层 `Row` 的 `weight` 分配。
 */
@Composable
fun MetricCell(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = FollowTypeEmphasized.titleMedium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 指标行容器，横向排列子项并统一间距与顶部对齐；各子项宽度由调用方决定。 */
@Composable
fun MetricRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        content()
    }
}
