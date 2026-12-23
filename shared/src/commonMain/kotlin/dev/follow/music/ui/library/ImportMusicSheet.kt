package dev.follow.music.ui.library

import dev.follow.music.ui.components.SheetColumn


import dev.follow.music.ui.components.FollowSheetTopShape


import dev.follow.music.ui.components.FollowSheet


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.follow.music.core.Track
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.ListSection
import dev.follow.music.ui.components.ListSectionItem
import dev.follow.music.ui.components.LoadingIndicator
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.ImportSessionState
import dev.follow.music.ui.state.ImportState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.state.playlists
import dev.follow.music.ui.state.openPlaylistEditorFromPicker
import dev.follow.music.ui.state.addTrackToPlaylist
import dev.follow.music.ui.state.removeTrackFromPlaylist
import dev.follow.music.ui.state.openEditTrack
import dev.follow.music.ui.state.openMatch
import dev.follow.music.ui.state.openPushPanelForTrack
import dev.follow.music.ui.state.submitInput
import dev.follow.music.ui.state.dismissImportSheet
import dev.follow.music.ui.state.retryImport
import dev.follow.music.ui.state.retryImportLyrics
import dev.follow.music.ui.state.importFromClipboard
import dev.follow.music.ui.state.chooseLocalAudioFiles
import dev.follow.music.ui.state.play

// 导入面板不自动跳页，重试由请求编号校验
// agents see: .agents/memories/codes/ui-ImportMusicSheet.md#导入面板与加载指示器
/**
 * 导入音乐面板。
 *
 * 粘贴链接或通过系统分享开始解析后从底部弹出。解析中显示加载指示器与原始链接；
 * 解析成功后留在面板内管理曲目，包括播放、编辑信息、匹配元数据、加入歌单和歌词匹配。
 * 面板不会自动跳转或播放，关闭面板后曲目已保存在曲库中。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportMusicSheet(state: FollowAppState) {
    val session = state.importSession
    if (!session.visible) return

    FollowSheet(
        onDismiss = { state.dismissImportSheet() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = FollowSheetTopShape,
    ) {
        SheetColumn(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ImportSheetHeader(session = session, onClose = { state.dismissImportSheet() })

            when {
                session.loading -> ParsingSection(session = session)
                session.failure != null -> FailureSection(
                    message = session.failure,
                    onRetry = { state.retryImport() },
                    onClose = { state.dismissImportSheet() },
                )

                // 尚未提交链接时显示输入区，提供链接输入、粘贴、解析与本地导入。
                session.trackId == null -> ImportInputSection(state = state)

                else -> {
                    val track = state.trackById(session.trackId)
                    if (track == null) {
                        FailureSection(
                            message = "曲目不在曲库里，请重新导入",
                            onRetry = { state.retryImport() },
                            onClose = { state.dismissImportSheet() },
                        )
                    } else {
                        ImportedTrackContent(state = state, session = session, track = track)
                    }
                }
            }
        }
    }
}

/** 尚未提交链接时的输入区：链接输入框、粘贴、解析与本地音频导入入口。 */
@Composable
private fun ImportInputSection(state: FollowAppState) {
    val clipboard = LocalClipboardManager.current
    val loading = state.importState is ImportState.Loading
    val failure = state.importState as? ImportState.Failure

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = state.input,
            onValueChange = { state.input = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("粘贴哔哩哔哩分享链接或 BV 号") },
            trailingIcon = {
                if (state.input.isNotEmpty()) {
                    IconButton(onClick = { state.input = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空")
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { state.submitInput(state.input) }),
            shape = RoundedCornerShape(FollowRadius.large),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(onClick = { state.importFromClipboard(clipboard.getText()?.text) }) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("粘贴")
            }

            Spacer(Modifier.weight(1f))

            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "解析中",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FilledIconButton(
                    onClick = { state.submitInput(state.input) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = "解析")
                }
            }
        }

        if (failure != null) {
            Text(
                text = failure.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        FilledTonalButton(
            onClick = { state.chooseLocalAudioFiles() },
            enabled = !state.localImportBusy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (state.localImportBusy) "正在导入本地歌曲" else "导入本地歌曲")
        }
    }
}

@Composable
private fun ImportSheetHeader(session: ImportSessionState, onClose: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "导入音乐",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val subtitle = when {
                session.loading -> "正在解析分享链接"
                session.failure != null -> "解析没有完成"
                session.trackId != null -> "已解析，可在下方管理这首歌"
                else -> ""
            }
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = "关闭")
        }
    }
}

/** 解析中：显示通用加载指示器，同时显示待解析的原始输入。 */
@Composable
private fun ParsingSection(session: ImportSessionState) {
    Surface(
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        LoadingIndicator(
            text = "正在解析链接",
            detail = session.rawInput,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
        )
    }
}

@Composable
private fun FailureSection(
    message: String,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    InfoCard(title = "解析失败") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(onClick = onRetry) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("重试")
            }
            TextButton(onClick = onClose) { Text("关闭") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportedTrackContent(
    state: FollowAppState,
    session: ImportSessionState,
    track: Track,
) {
    ImportedTrackCard(session = session, track = track)

    ListSection("歌曲操作") {
        ListSectionItem(
            title = "播放",
            detail = "前往播放页播放这首歌",
            icon = Icons.Rounded.PlayArrow,
            divider = true,
            onClick = {
                state.dismissImportSheet()
                state.play(track)
            },
        )
        ListSectionItem(
            title = "推送到…",
            detail = "发送到局域网中的 Follow 或 DLNA 设备",
            icon = Icons.Rounded.Send,
            divider = true,
            onClick = {
                state.dismissImportSheet()
                state.openPushPanelForTrack(track)
            },
        )
        ListSectionItem(
            title = "编辑歌曲信息",
            detail = "手动修改标题、艺人与专辑",
            icon = Icons.Rounded.Edit,
            divider = true,
            onClick = { state.openEditTrack(track) },
        )
        ListSectionItem(
            title = "匹配元数据",
            detail = "搜索并回填标题、艺人与封面",
            icon = Icons.Rounded.TravelExplore,
            onClick = { state.openMatch(track) },
        )
    }

    PlaylistPickerCard(state = state, trackId = track.id)

    ImportLyricsCard(
        session = session,
        onRetry = { state.retryImportLyrics() },
    )
}

@Composable
private fun ImportedTrackCard(session: ImportSessionState, track: Track) {
    Surface(
        shape = RoundedCornerShape(FollowRadius.extraLarge),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverArt(
                url = track.coverUrl,
                modifier = Modifier.size(68.dp),
                cornerRadius = FollowRadius.large,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = FollowTypeEmphasized.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track.displayArtist.ifBlank { "未知艺人" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.album.isNotBlank()) {
                    Text(
                        text = track.album,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        session.alreadyInLibrary -> "已在曲库，可直接管理"
                        session.claimedPlaceholder -> "已补齐歌单占位"
                        else -> "已加入曲库"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/** 面板内的歌单选择：直接勾选或取消，不跳转到其他面板。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaylistPickerCard(state: FollowAppState, trackId: String) {
    val playlists = state.playlists()

    InfoCard(title = "加入歌单") {
        if (playlists.isEmpty()) {
            Text(
                text = "还没有歌单，可以先新建一个",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                playlists.forEach { playlist ->
                    val included = playlist.contains(trackId)
                    FilterChip(
                        selected = included,
                        onClick = {
                            if (included) {
                                state.removeTrackFromPlaylist(playlist.id, trackId)
                            } else {
                                state.addTrackToPlaylist(playlist.id, trackId)
                            }
                        },
                        label = {
                            Text(
                                text = playlist.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = if (included) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { state.openPlaylistEditorFromPicker(trackId) }) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("新建歌单")
        }
    }
}

/** 面板内的歌词状态：显示匹配中、已就绪或匹配失败后可重试。 */
@Composable
private fun ImportLyricsCard(
    session: ImportSessionState,
    onRetry: () -> Unit,
) {
    InfoCard(title = "歌词") {
        when {
            session.lyricLoading -> LoadingIndicator(
                text = "正在按歌曲信息匹配歌词",
                modifier = Modifier.fillMaxWidth(),
            )

            session.lyricFailure != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = session.lyricFailure,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(onClick = onRetry) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("重新匹配")
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "修改歌曲信息或匹配元数据后，会自动用新信息重搜歌词。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            session.lyricSource != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "歌词已就绪 · ${session.lyricSource}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onRetry) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("重新匹配")
                }
            }

            else -> {
                Text(
                    text = "还没有匹配歌词",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onRetry) { Text("获取歌词") }
            }
        }
    }
}
