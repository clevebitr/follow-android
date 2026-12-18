package dev.follow.music.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.LocalWindowSize

/** 只切上方两个角的弹窗圆角，与卡片顶部圆角保持一致。 */
internal val FollowSheetTopShape: Shape =
    RoundedCornerShape(topStart = FollowRadius.extraLarge, topEnd = FollowRadius.extraLarge)

/** 统一的底部弹窗外壳：点击外部或返回时回调 [onDismiss]，内容由调用方提供。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FollowSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
        containerColor = containerColor,
        shape = shape,
        content = content,
    )
}

/** 弹窗内容列：限制最大宽度并居中，统一内边距。 */
@Composable
internal fun ColumnScope.SheetColumn(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
    bottomPadding: Dp = 24.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .widthIn(max = LocalWindowSize.current.sheetMaxWidth)
            .fillMaxWidth()
            .then(modifier)
            .padding(horizontal = horizontalPadding)
            .padding(bottom = bottomPadding),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}
