package dev.follow.music.ui.player

import dev.follow.music.ui.components.trackCoverTransition
import dev.follow.music.ui.components.trackTextTransition
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import coil3.compose.AsyncImage
import dev.follow.music.core.ArtistRef
import dev.follow.music.core.Track
import dev.follow.music.core.ImageThumbSmall
import dev.follow.music.core.imageUrlFor
import dev.follow.music.core.formatClock
import dev.follow.music.core.formatDate
import dev.follow.music.core.formatListenDuration
import dev.follow.music.ui.components.ClickableArtistNames
import dev.follow.music.ui.components.CoverArt
import dev.follow.music.ui.components.DampedOverscrollEffect
import dev.follow.music.ui.components.InfoCard
import dev.follow.music.ui.components.MetricCell
import dev.follow.music.ui.components.MetricRow
import dev.follow.music.ui.components.formatDuration
import dev.follow.music.ui.state.ArtistProfileState
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import dev.follow.music.ui.state.loadArtistProfile
import dev.follow.music.ui.state.TrackBackgroundInfo
import dev.follow.music.ui.state.loadTrackBackground
import dev.follow.music.ui.state.openArtist
import dev.follow.music.ui.state.openAlbum
import dev.follow.music.ui.state.openArtistPicker

/** 封面页与卡片页共用的上下分页状态，由外层持有以便收起前先回到封面页。 */
@Composable
internal fun rememberCoverPagerState(): PagerState =
    rememberPagerState(initialPage = CoverFrontPage, pageCount = { CoverPageCount })

// 封面与卡片按上下两页阻尼切换
// agents see: .agents/memories/codes/ui-PlayerScreen.md#封面与卡片上下分页
/**
 * 封面页：上下两页分别为封面展示与信息卡片。
 *
 * 向上滑进入卡片页，向下滑回到封面页；两端越界由 [DampedOverscrollEffect] 做阻尼回弹，
 * 卡片页自身可继续纵向滚动，避免卡片被底部控制面板截断。
 */
@Composable
internal fun CoverPanel(
    state: FollowAppState,
    pageState: PagerState,
    trackInfo: PlayerTrackInfo,
    coverKey: PlayerCoverKey,
    trackId: String?,
    maxWidth: Dp,
    hideCover: () -> Boolean,
    detailsAlpha: () -> Float,
    activeProvider: () -> Boolean,
    loadGate: () -> Boolean,
    onCoverBoundsChanged: (Rect) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val overscroll = remember(density) {
        DampedOverscrollEffect(with(density) { CoverOverscrollMax.toPx() })
    }
    VerticalPager(
        state = pageState,
        beyondViewportPageCount = CoverPageCount - 1,
        modifier = Modifier
            .widthIn(max = maxWidth)
            .fillMaxSize()
            .graphicsLayer { translationY = -overscroll.offsetY },
        overscrollEffect = overscroll,
    ) { page ->
        if (page == CoverFrontPage) {
            CoverFrontPageContent(
                state = state,
                trackInfo = trackInfo,
                coverKey = coverKey,
                hideCover = hideCover,
                detailsAlpha = detailsAlpha,
                onCoverBoundsChanged = onCoverBoundsChanged,
                onOpenCards = { scope.launch { pageState.animateScrollToPage(CoverCardsPage) } },
            )
        } else {
            CoverCardsPageContent(
                state = state,
                trackId = trackId,
                activeProvider = activeProvider,
                loadGate = loadGate,
            )
        }
    }
}

/** 封面页上半：大封面、歌名、艺人与专辑入口。 */
@Composable
private fun CoverFrontPageContent(
    state: FollowAppState,
    trackInfo: PlayerTrackInfo,
    coverKey: PlayerCoverKey,
    hideCover: () -> Boolean,
    detailsAlpha: () -> Float,
    onCoverBoundsChanged: (Rect) -> Unit,
    onOpenCards: () -> Unit,
) {
    var showHintLabel by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(CoverHintAutoHideMs)
        showHintLabel = false
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))

        // 封面按比例取宽，但限制绝对上限，避免宽屏上随列宽放大到半屏。
        Box(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth(0.82f)
                .aspectRatio(1f)
                .onGloballyPositioned { coordinates ->
                    onCoverBoundsChanged(coordinates.boundsInRoot())
                }
                // 封面共享变形期间隐藏本页封面，由动画层封面替代；布局与测量保持不变。
                .graphicsLayer { alpha = if (hideCover()) 0f else 1f },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = coverKey,
                transitionSpec = { trackCoverTransition().using(SizeTransform(clip = false)) },
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
                label = "player-cover-change",
            ) { shown ->
                CoverArt(
                    url = shown.coverUrl,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = FollowRadius.largeIncreased,
                    // 封面页显示大图，取原图而不是缩略图。
                    thumbnailSizePx = null,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // 收起时封面页只留封面作为缩放主体，文字随详情透明度隐藏，不随容器缩小。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val alpha = detailsAlpha().coerceIn(0f, 1f)
                    this.alpha = alpha
                    translationY = (1f - alpha) * 8.dp.toPx()
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = trackInfo,
                transitionSpec = { trackTextTransition().using(SizeTransform(clip = false)) },
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
                label = "player-cover-track-info",
            ) { shown ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = shown.title.ifBlank { "未在播放" },
                        style = FollowTypeEmphasized.headlineSmall,
                        color = playerForeground(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    val trackArtists = shown.artists.map { ArtistRef(name = it) }
                    if (trackArtists.isNotEmpty()) {
                        ClickableArtistNames(
                            artists = trackArtists,
                            onSelect = { artist -> state.openArtist(artist.name, artist.id) },
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.titleSmall,
                            color = playerForeground(0.8f),
                            separatorColor = playerForeground(0.55f),
                            horizontalArrangement = Arrangement.Center,
                        )
                    }

                    if (shown.album.isNotBlank()) {
                        val albumName = shown.album
                        val primaryArtist = shown.artists.firstOrNull().orEmpty()
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(FollowRadius.medium))
                                .clickable { state.openAlbum(null, albumName, primaryArtist) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = albumName,
                                style = MaterialTheme.typography.bodySmall,
                                color = playerForeground(0.66f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "查看专辑",
                                tint = playerForeground(0.55f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .graphicsLayer { alpha = detailsAlpha().coerceIn(0f, 1f) }
                .clip(RoundedCornerShape(FollowRadius.large))
                .clickable(onClick = onOpenCards)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "上滑查看详情",
                tint = playerForeground(0.55f),
                modifier = Modifier.size(18.dp),
            )
            AnimatedVisibility(
                visible = showHintLabel,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "上滑查看详情",
                        style = MaterialTheme.typography.labelMedium,
                        color = playerForeground(0.55f),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

/** 封面页下半：曲目信息、艺人资料与收听统计卡片。 */
@Composable
private fun CoverCardsPageContent(
    state: FollowAppState,
    trackId: String?,
    activeProvider: () -> Boolean,
    loadGate: () -> Boolean,
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState, overscrollEffect = DampedOverscrollEffect.None),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        CoverStatsCards(
            state = state,
            trackId = trackId,
            activeProvider = activeProvider,
            loadGate = loadGate,
        )
        Spacer(Modifier.height(28.dp))
    }
}

internal const val CoverFrontPage = 0
internal const val CoverCardsPage = 1
private const val CoverPageCount = 2
private val CoverOverscrollMax = 56.dp
private const val CoverHintAutoHideMs = 2600L

/**
 * 封面页下方的信息卡片：曲目信息、艺人资料与收听统计。
 *
 * 编辑信息、匹配元数据与歌词偏移都在右上角菜单中操作，这里只展示不修改。
 * 统计字段只在本组合内读取，播放次数与收听时长写入文件时不会重组整张封面页。
 */
@Composable
private fun CoverStatsCards(
    state: FollowAppState,
    trackId: String?,
    activeProvider: () -> Boolean,
    loadGate: () -> Boolean,
) {
    // 曲目信息从曲库按 trackId 读取，调用方只需传入曲目编号。
    val track = state.trackById(trackId)
    val quality by remember(state) {
        state.playback.map { it.audioQuality }.distinctUntilChanged()
    }.collectAsState(state.playback.value.audioQuality)
    val cardColors = playerForeground(0.10f)
    val cardBorder = BorderStroke(1.dp, playerForeground(0.14f))
    val trackArtists = track?.artists.orEmpty().map { ArtistRef(name = it) }
    // 歌手资料按单个歌手检索，多个歌手拼接的字符串在所有接口中都查不到。
    val primaryArtist = track?.artists?.firstOrNull().orEmpty()
    ArtistProfileLoader(primaryArtist, activeProvider, loadGate) {
        state.loadArtistProfile(primaryArtist)
    }
    TrackBackgroundLoader(trackId, activeProvider, loadGate) {
        if (trackId != null) state.loadTrackBackground(trackId)
    }
    val background = state.trackBackground.info.takeIf { state.trackBackground.trackId == trackId }
    val backgroundLoading = state.trackBackground.loading && state.trackBackground.trackId == trackId

    Column(modifier = Modifier.fillMaxWidth()) {
        InfoCard(
            title = "曲目信息",
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "时长",
                    value = formatDuration(track?.durationMs ?: 0L),
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "曲目编号",
                    value = track?.bvid ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "歌词来源",
                    value = state.lyrics?.sourceLabel?.ifBlank { "—" } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "元数据来源",
                    value = track?.metadataSource ?: "哔哩哔哩",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            InfoPair(
                label = "歌词偏移",
                value = formatOffsetLabel(track?.lyricOffsetMs ?: 0L),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "采样率",
                    value = quality.sampleRateLabel.ifBlank { "—" },
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "音质",
                    value = quality.summary.ifBlank { "—" },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "曲风",
                    value = track?.genres?.takeIf { it.isNotEmpty() }?.joinToString(" / ") ?: "—",
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "BPM",
                    value = track?.bpm?.takeIf { it > 0 }?.toString() ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                InfoPair(
                    label = "语种",
                    value = track?.language?.takeIf { it.isNotBlank() } ?: "—",
                    modifier = Modifier.weight(1f),
                )
                InfoPair(
                    label = "标签",
                    value = track?.tags?.takeIf { it.isNotEmpty() }?.joinToString("、") ?: "—",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        TrackBackgroundCard(
            track = track,
            background = background,
            loading = backgroundLoading,
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        )

        Spacer(Modifier.height(12.dp))

        InfoCard(
            title = "艺人",
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        ) {
            ArtistSummary(
                artist = primaryArtist,
                source = track?.metadataSource,
                profileState = state.artistProfile,
                allArtists = trackArtists,
                onOpenArtist = { artist -> state.openArtist(artist.name, artist.id) },
                onOpenAllArtists = { state.openArtistPicker(trackArtists) },
            )
        }

        Spacer(Modifier.height(12.dp))

        InfoCard(
            title = "收听统计",
            containerColor = cardColors,
            contentColor = playerForeground(),
            border = cardBorder,
        ) {
            val firstPlayedAt = track?.firstPlayedAtMs ?: 0L
            MetricCell(
                value = if (firstPlayedAt > 0L) formatDate(firstPlayedAt) else "—",
                label = if (firstPlayedAt > 0L) {
                    "首次收听 · ${formatClock(firstPlayedAt)}"
                } else {
                    "还没有播放记录"
                },
                valueColor = playerForeground(),
                labelColor = playerForeground(0.62f),
            )

            Spacer(Modifier.height(14.dp))

            MetricRow {
                MetricCell(
                    value = formatListenDuration(track?.listenedMs ?: 0L),
                    label = "累计收听",
                    modifier = Modifier.weight(1f),
                    valueColor = playerForeground(),
                    labelColor = playerForeground(0.62f),
                )
                MetricCell(
                    value = "${track?.playCount ?: 0} 遍",
                    label = "播放次数",
                    modifier = Modifier.weight(1f),
                    valueColor = playerForeground(),
                    labelColor = playerForeground(0.62f),
                )
            }
        }
    }
}

// 歌曲背景在卡片页可见后懒加载，腾讯音乐简介写回曲目
// agents see: .agents/memories/codes/ui-PlayerScreen.md#卡片页歌曲背景
/** 封面页可见且展开过渡结束后才拉取歌曲背景，避免请求结果落在动画帧上触发卡片重组。 */
@Composable
private fun TrackBackgroundLoader(
    trackId: String?,
    activeProvider: () -> Boolean,
    loadGate: () -> Boolean,
    load: () -> Unit,
) {
    val latestActive = rememberUpdatedState(activeProvider)
    val latestGate = rememberUpdatedState(loadGate)
    val latestLoad = rememberUpdatedState(load)
    LaunchedEffect(trackId) {
        if (trackId.isNullOrBlank()) return@LaunchedEffect
        snapshotFlow { latestActive.value() && latestGate.value() }
            .distinctUntilChanged()
            .collect { ready -> if (ready) latestLoad.value() }
    }
}

/** 歌曲背景卡片：专辑与发行信息，以及可展开的歌曲简介和专辑介绍。 */
@Composable
private fun TrackBackgroundCard(
    track: Track?,
    background: TrackBackgroundInfo?,
    loading: Boolean,
    containerColor: Color,
    contentColor: Color,
    border: BorderStroke,
) {
    val albumName = background?.albumName?.takeIf { it.isNotBlank() }
        ?: track?.album?.takeIf { it.isNotBlank() }
        ?: "—"
    val publishedAt = background?.publishedAtMs?.takeIf { it > 0L }
        ?: track?.publishedAtMs?.takeIf { it > 0L }
        ?: 0L
    val source = when {
        track == null -> "—"
        track.isLocal -> "本地文件"
        else -> "哔哩哔哩"
    }
    val company = background?.company?.takeIf { it.isNotBlank() } ?: "—"
    val songDescription = background?.songDescription?.takeIf { it.isNotBlank() }
        ?: track?.description?.takeIf { it.isNotBlank() }
        .orEmpty()
    val albumDescription = background?.albumDescription?.takeIf { it.isNotBlank() }.orEmpty()
    val descriptionSource = background?.descriptionSource.orEmpty()

    InfoCard(
        title = "歌曲背景",
        containerColor = containerColor,
        contentColor = contentColor,
        border = border,
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            InfoPair(
                label = "专辑",
                value = albumName,
                modifier = Modifier.weight(1f),
            )
            InfoPair(
                label = "发行时间",
                value = if (publishedAt > 0L) formatDate(publishedAt) else "—",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            InfoPair(
                label = "来源",
                value = source,
                modifier = Modifier.weight(1f),
            )
            InfoPair(
                label = "唱片公司",
                value = company,
                modifier = Modifier.weight(1f),
            )
        }

        if (songDescription.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            BackgroundSectionLabel(
                if (descriptionSource.isNotBlank()) "歌曲简介 · $descriptionSource" else "歌曲简介",
            )
            Spacer(Modifier.height(4.dp))
            BackgroundDescriptionText(songDescription)
        }
        if (albumDescription.isNotBlank() && albumDescription != songDescription) {
            Spacer(Modifier.height(12.dp))
            BackgroundSectionLabel(if (songDescription.isBlank()) "专辑简介" else "专辑背景")
            Spacer(Modifier.height(4.dp))
            BackgroundDescriptionText(albumDescription)
        }
        if (songDescription.isBlank() && albumDescription.isBlank()) {
            Spacer(Modifier.height(12.dp))
            val pending = loading || (background == null && track != null)
            Text(
                text = if (pending) "正在获取简介…" else "暂无简介",
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.6f),
            )
        }
    }
}

@Composable
private fun BackgroundSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = playerForeground(0.5f),
        maxLines = 1,
    )
}

/** 可展开的长文本，使用播放页前景色以适配卡片底色。 */
@Composable
private fun BackgroundDescriptionText(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = playerForeground(0.82f),
        maxLines = if (expanded) Int.MAX_VALUE else 4,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FollowRadius.small))
            .clickable { expanded = !expanded },
    )
    if (text.length > 60) {
        Text(
            text = if (expanded) "收起" else "展开",
            style = FollowTypeEmphasized.labelMedium,
            color = playerForeground(),
            modifier = Modifier
                .clip(RoundedCornerShape(FollowRadius.small))
                .clickable { expanded = !expanded }
                .padding(top = 4.dp, bottom = 2.dp),
        )
    }
}

/** 封面页可见且展开过渡结束后才拉取歌手资料，避免请求结果落在动画帧上触发卡片重组。 */
@Composable
private fun ArtistProfileLoader(
    artist: String,
    activeProvider: () -> Boolean,
    loadGate: () -> Boolean,
    load: () -> Unit,
) {
    val latestActive = rememberUpdatedState(activeProvider)
    val latestGate = rememberUpdatedState(loadGate)
    val latestLoad = rememberUpdatedState(load)
    // 可见性与门槛只在快照流里读取，翻页或过渡开关翻转不重组卡片。
    LaunchedEffect(artist) {
        if (artist.isBlank()) return@LaunchedEffect
        snapshotFlow { latestActive.value() && latestGate.value() }
            .distinctUntilChanged()
            .collect { ready -> if (ready) latestLoad.value() }
    }
}

/** 信息视图中的字段：小标签在上、数值在下，两列并排时不会互相挤压。 */
@Composable
private fun InfoPair(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(end = 8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = playerForeground(0.5f),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = playerForeground(0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 艺人卡片：头像、名称、别名、简介与作品数。
 *
 * 头像与简介来自网易云歌手接口，取不到时改用 QQ 音乐头像，
 * 都取不到时显示名称首字。演出信息没有可信来源，卡片不显示这类内容。
 */
@Composable
private fun ArtistSummary(
    artist: String?,
    source: String?,
    profileState: ArtistProfileState,
    allArtists: List<ArtistRef>,
    onOpenArtist: (ArtistRef) -> Unit,
    onOpenAllArtists: () -> Unit,
) {
    val name = artist?.takeIf { it.isNotBlank() }
    val profile = profileState.profile?.takeIf { profileState.artistName == artist }
    val avatarUrl = profile?.avatarUrl

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FollowRadius.medium))
            .clickable(onClick = onOpenAllArtists)
            .padding(vertical = 2.dp),
    ) {
        if (avatarUrl != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(playerForeground(0.12f)),
            ) {
                AsyncImage(
                    model = imageUrlFor(avatarUrl, ImageThumbSmall),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            Surface(
                shape = CircleShape,
                color = playerForeground(0.16f),
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = name?.take(1) ?: "—",
                        style = FollowTypeEmphasized.titleMedium,
                        color = playerForeground(),
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = profile?.name ?: name ?: "未知艺人",
                style = FollowTypeEmphasized.titleSmall,
                color = playerForeground(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = profile?.alias?.takeIf { it.isNotBlank() }
                    ?: "来自${source ?: "哔哩哔哩"}",
                style = MaterialTheme.typography.labelSmall,
                color = playerForeground(0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "查看艺术家",
            tint = playerForeground(0.55f),
            modifier = Modifier.size(18.dp),
        )
    }

    if (allArtists.size > 1) {
        Spacer(Modifier.height(10.dp))
        Text(
            text = "全部艺人",
            style = MaterialTheme.typography.labelSmall,
            color = playerForeground(0.5f),
        )
        Spacer(Modifier.height(4.dp))
        ClickableArtistNames(
            artists = allArtists,
            onSelect = onOpenArtist,
            style = MaterialTheme.typography.bodyMedium,
            color = playerForeground(0.85f),
            separatorColor = playerForeground(0.5f),
        )
    }

    when {
        profileState.loading -> {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "正在获取歌手资料…",
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.6f),
            )
        }

        profile?.hasBrief == true -> {
            Spacer(Modifier.height(12.dp))
            Text(
                text = profile.brief,
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.82f),
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }

        profileState.failure != null -> {
            Spacer(Modifier.height(12.dp))
            Text(
                text = profileState.failure,
                style = MaterialTheme.typography.bodySmall,
                color = playerForeground(0.6f),
            )
        }
    }

    if (profile != null && (profile.albumCount > 0 || profile.musicCount > 0)) {
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (profile.albumCount > 0) {
                Text(
                    text = "${profile.albumCount} 张专辑",
                    style = MaterialTheme.typography.labelSmall,
                    color = playerForeground(0.6f),
                )
            }
            if (profile.musicCount > 0) {
                Text(
                    text = "${profile.musicCount} 首单曲",
                    style = MaterialTheme.typography.labelSmall,
                    color = playerForeground(0.6f),
                )
            }
        }
    }

}
