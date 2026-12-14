package dev.follow.music.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTheme
import dev.follow.music.ui.theme.FollowTypeBaseline
import dev.follow.music.ui.theme.FollowTypeEmphasized
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * 设计令牌的预览。
 *
 * 类型标度与配色各自一屏：改字号、字距或取色方案时先看这两张图，
 * 比在真实页面里逐屏比对更快发现层级失衡。
 */
@Preview(name = "令牌 · 类型标度", widthDp = 400, heightDp = 900)
@Composable
fun TypeScalePreview() {
    val rows = listOf(
        "displayLarge" to (FollowTypeBaseline.displayLarge to FollowTypeEmphasized.displayLarge),
        "headlineLarge" to (FollowTypeBaseline.headlineLarge to FollowTypeEmphasized.headlineLarge),
        "headlineSmall" to (FollowTypeBaseline.headlineSmall to FollowTypeEmphasized.headlineSmall),
        "titleLarge" to (FollowTypeBaseline.titleLarge to FollowTypeEmphasized.titleLarge),
        "titleMedium" to (FollowTypeBaseline.titleMedium to FollowTypeEmphasized.titleMedium),
        "bodyLarge" to (FollowTypeBaseline.bodyLarge to FollowTypeEmphasized.bodyLarge),
        "bodySmall" to (FollowTypeBaseline.bodySmall to FollowTypeEmphasized.bodySmall),
        "labelSmall" to (FollowTypeBaseline.labelSmall to FollowTypeEmphasized.labelSmall),
    )

    FollowTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for ((name, styles) in rows) {
                TypeRow(name = name, baseline = styles.first, emphasized = styles.second)
            }
        }
    }
}

@Composable
private fun TypeRow(name: String, baseline: TextStyle, emphasized: TextStyle) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(width = 104.dp, height = 20.dp),
        )
        Text(
            text = "基线 Follow",
            style = baseline,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = "强调 Follow",
            style = emphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Preview(name = "令牌 · 配色与圆角", widthDp = 400, heightDp = 760)
@Composable
fun ColorAndShapePreview() {
    FollowTheme {
        val scheme = MaterialTheme.colorScheme
        val colors = listOf(
            "primary" to scheme.primary,
            "onPrimary" to scheme.onPrimary,
            "primaryContainer" to scheme.primaryContainer,
            "secondaryContainer" to scheme.secondaryContainer,
            "tertiaryContainer" to scheme.tertiaryContainer,
            "surface" to scheme.surface,
            "surfaceContainer" to scheme.surfaceContainer,
            "surfaceContainerHigh" to scheme.surfaceContainerHigh,
            "onSurfaceVariant" to scheme.onSurfaceVariant,
            "outlineVariant" to scheme.outlineVariant,
            "error" to scheme.error,
        )
        val radii = listOf(
            "extraSmall" to FollowRadius.extraSmall,
            "small" to FollowRadius.small,
            "medium" to FollowRadius.medium,
            "large" to FollowRadius.large,
            "extraLarge" to FollowRadius.extraLarge,
            "extraExtraLarge" to FollowRadius.extraExtraLarge,
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.surface)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((name, color) in colors) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(color = color, shape = RoundedCornerShape(FollowRadius.small)),
                        )
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurface,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, radius) in radii) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    color = scheme.primaryContainer,
                                    shape = RoundedCornerShape(radius),
                                ),
                        )
                        Text(
                            text = name,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.height(16.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.Transparent),
            )
        }
    }
}
