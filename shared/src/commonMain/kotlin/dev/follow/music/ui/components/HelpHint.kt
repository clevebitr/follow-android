package dev.follow.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize

/**
 * 一页帮助的内容：标题与若干段说明。
 *
 * 界面上只留操作本身，解释性文字（数据存在哪、清理会删什么、接口怎么用）
 * 收进这里，需要时点问号再看。
 */
@Immutable
data class HelpContent(
    val title: String,
    val paragraphs: List<String>,
)

// 解释性文字收进帮助面板，界面上只留操作
// agents see: .agents/memories/codes/ui-ListSection.md#帮助收进面板
/**
 * 帮助入口。
 *
 * 一个问号按钮，点开从底部弹出说明面板：面板内容限宽居中，与其它弹层一致，
 * 关掉后不留任何占位，页面排版因此不会被说明文字占用额外空间。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpHint(
    help: HelpContent,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    IconButton(onClick = { visible = true }, modifier = modifier.size(40.dp)) {
        Icon(
            imageVector = Icons.Rounded.HelpOutline,
            contentDescription = "帮助",
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (!visible) return

    ModalBottomSheet(
        onDismissRequest = { visible = false },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = FollowRadius.extraLarge, topEnd = FollowRadius.extraLarge),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = LocalWindowSize.current.sheetMaxWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = help.title,
                style = FollowTypeEmphasized.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            help.paragraphs.forEach { paragraph ->
                Text(
                    text = paragraph,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(2.dp))

            TextButton(
                onClick = { visible = false },
                modifier = Modifier.align(Alignment.End),
            ) {
                Text("知道了")
            }
        }
    }
}
