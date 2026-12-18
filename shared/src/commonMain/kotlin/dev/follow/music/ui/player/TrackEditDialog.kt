package dev.follow.music.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.TrackEditState
import dev.follow.music.ui.state.updateEditTitle
import dev.follow.music.ui.state.updateEditArtist
import dev.follow.music.ui.state.updateEditAlbum
import dev.follow.music.ui.state.closeEditTrack
import dev.follow.music.ui.state.saveEditTrack
import dev.follow.music.ui.state.openMatch

/**
 * 编辑歌曲信息对话框。
 *
 * 可修改标题、艺人与专辑；点击「按标题和作者匹配」会关闭当前对话框并打开匹配面板。
 */
@Composable
fun TrackEditDialog(
    edit: TrackEditState,
    state: FollowAppState,
) {
    val track = edit.track ?: return

    AlertDialog(
        onDismissRequest = { state.closeEditTrack() },
        title = { Text("编辑歌曲信息") },
        text = {
            Column {
                OutlinedTextField(
                    value = edit.title,
                    onValueChange = state::updateEditTitle,
                    label = { Text("标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = edit.artist,
                    onValueChange = state::updateEditArtist,
                    label = { Text("艺人") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = edit.album,
                    onValueChange = state::updateEditAlbum,
                    label = { Text("专辑") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row {
                    TextButton(
                        onClick = {
                            state.closeEditTrack()
                            state.openMatch(track)
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TravelExplore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("按标题和作者匹配")
                    }
                }
                Text(
                    text = "原标题：${track.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { state.saveEditTrack() }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = { state.closeEditTrack() }) { Text("取消") }
        },
    )
}
