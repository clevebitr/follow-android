package dev.follow.music.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.ArtistRef
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized

/**
 * 可点的艺人名字串。
 *
 * 名字之间用「 / 」分隔，每个名字各自可点，多艺人时可分别进入对应详情页；
 * 用流式布局，长名单自动折行而不会把一行撑出屏幕。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClickableArtistNames(
    artists: List<ArtistRef>,
    onSelect: (ArtistRef) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = FollowTypeEmphasized.bodyMedium,
    color: Color = MaterialTheme.colorScheme.primary,
    separatorColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(2.dp),
    /** 名字后的普通文本（如专辑名），随流式布局一起折行，自身不可点。 */
    suffix: String? = null,
) {
    if (artists.isEmpty()) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        artists.forEachIndexed { index, artist ->
            if (index > 0) {
                Text(
                    text = "/",
                    style = style,
                    color = separatorColor.copy(alpha = 0.6f),
                )
            }
            Text(
                text = artist.name,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(FollowRadius.small))
                    .clickable { onSelect(artist) },
            )
        }
        if (!suffix.isNullOrBlank()) {
            Text(
                text = " · $suffix",
                style = style,
                color = separatorColor.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
