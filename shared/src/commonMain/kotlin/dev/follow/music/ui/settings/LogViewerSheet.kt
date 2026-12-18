package dev.follow.music.ui.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.follow.music.core.LogDocument
import dev.follow.music.core.LogEntry
import dev.follow.music.core.LogLevel
import dev.follow.music.core.formatBytes
import dev.follow.music.core.parseLogText
import dev.follow.music.platform.exportLogToDownloads
import dev.follow.music.platform.sharePlainText
import dev.follow.music.ui.components.FollowSheet
import dev.follow.music.ui.state.FollowAppState
import dev.follow.music.ui.state.clearLogs
import dev.follow.music.ui.state.readLog
import dev.follow.music.ui.theme.FollowRadius
import dev.follow.music.ui.theme.FollowTypeEmphasized
import dev.follow.music.ui.theme.LocalWindowSize
import dev.follow.music.ui.theme.currentIsDarkTheme
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LogPollIntervalMs = 800L
private const val LogFeedbackDurationMs = 2_400L
private const val LogClearQuietMs = 800L

private enum class LogLevelFilter(val label: String, val levels: Set<LogLevel>?) {
    All("全部", null),
    Info("信息", setOf(LogLevel.Info)),
    Warn("警告", setOf(LogLevel.Warn)),
    Error("错误", setOf(LogLevel.Error)),
}

// 日志查看器采用底部面板，日志按行虚拟化并支持实时跟随
// agents see: .agents/memories/codes/ui-LogViewer.md#底部面板与实时跟随
/**
 * 运行日志查看面板。
 *
 * 面板打开期间定时读取日志文件；用户停留在底部时自动跟随新日志，
 * 向上翻阅后暂停跟随并提供「回到底部」。筛选区默认收起，可按级别与标签过滤；
 * 搜索在当前筛选结果中高亮并逐个跳转，不隐藏上下文行。
 * 长按条目进入多选，可复制、分享或导出选中行；单行按级别着色，自动换行可关闭。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LogViewerSheet(
    state: FollowAppState,
    onDismiss: () -> Unit,
) {
    val window = LocalWindowSize.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var document by remember { mutableStateOf<LogDocument?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var levelFilter by remember { mutableStateOf(LogLevelFilter.All) }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var filtersExpanded by remember { mutableStateOf(false) }
    var wrapLines by remember { mutableStateOf(true) }
    var selectedLines by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var followTail by remember { mutableStateOf(true) }
    var currentMatchLine by remember { mutableStateOf<Int?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var suppressPollUntilMs by remember { mutableStateOf(0L) }

    val queryNormalized = query.trim()
    val entries = document?.entries.orEmpty()
    val tags = document?.tags.orEmpty()
    val filteredEntries = remember(entries, levelFilter, selectedTag) {
        entries.filter { entry ->
            val levels = levelFilter.levels
            (levels == null || entry.level in levels) &&
                (selectedTag == null || entry.tag == selectedTag)
        }
    }
    val displayedEntries = remember(filteredEntries) { filteredEntries.asReversed() }
    val matches = remember(filteredEntries, queryNormalized) {
        if (queryNormalized.isEmpty()) {
            emptyList()
        } else {
            filteredEntries.filter { it.raw.contains(queryNormalized, ignoreCase = true) }
        }
    }
    val currentMatchPosition = if (matches.isEmpty()) {
        0
    } else {
        matches.indexOfFirst { it.number == currentMatchLine }.let { if (it < 0) 0 else it } + 1
    }
    val selectionMode = selectedLines.isNotEmpty()
    val selectedEntries = remember(entries, selectedLines) {
        entries.filter { it.number in selectedLines }
    }
    val filtersActive = levelFilter != LogLevelFilter.All || selectedTag != null
    val filterSummary = buildString {
        append(if (levelFilter == LogLevelFilter.All) "全部级别" else levelFilter.label)
        selectedTag?.let { append(" · ").append(it) }
    }

    LaunchedEffect(feedback) {
        val current = feedback ?: return@LaunchedEffect
        delay(LogFeedbackDurationMs)
        if (feedback == current) feedback = null
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            val now = Clock.System.now().toEpochMilliseconds()
            if (now < suppressPollUntilMs) {
                delay(100L)
                continue
            }
            val text = withContext(Dispatchers.Default) { state.readLog() }
            if (document?.rawText != text) {
                document = withContext(Dispatchers.Default) { parseLogText(text) }
            }
            delay(LogPollIntervalMs)
        }
    }

    LaunchedEffect(tags) {
        val tag = selectedTag
        if (tag != null && tag !in tags) selectedTag = null
    }

    LaunchedEffect(entries) {
        if (selectedLines.isNotEmpty()) {
            val present = entries.map { it.number }.toSet()
            val next = selectedLines.filter { it in present }.toSet()
            if (next != selectedLines) selectedLines = next
        }
    }

    LaunchedEffect(queryNormalized, levelFilter, selectedTag) {
        selectedLines = emptySet()
        val target = if (queryNormalized.isEmpty()) null else matches.firstOrNull()
        currentMatchLine = target?.number
        if (target != null) {
            followTail = false
            val index = filteredEntries.indexOf(target)
            if (index >= 0) listState.scrollToItem(filteredEntries.lastIndex - index)
        } else {
            followTail = true
            if (filteredEntries.isNotEmpty()) listState.scrollToItem(0)
        }
    }

    LaunchedEffect(matches) {
        if (queryNormalized.isEmpty() || matches.isEmpty()) {
            if (matches.isEmpty()) currentMatchLine = null
            return@LaunchedEffect
        }
        if (matches.none { it.number == currentMatchLine }) {
            val first = matches.first()
            currentMatchLine = first.number
            followTail = false
            val index = filteredEntries.indexOf(first)
            if (index >= 0) listState.scrollToItem(filteredEntries.lastIndex - index)
        }
    }

    LaunchedEffect(displayedEntries.firstOrNull()?.number, filteredEntries.size, followTail, wrapLines) {
        if (followTail && displayedEntries.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val atBottom = listState.layoutInfo.visibleItemsInfo.any { it.index == 0 }
            listState.isScrollInProgress to atBottom
        }
            .distinctUntilChanged()
            .collect { (scrolling, atBottom) ->
                // 内容插入时列表锚点会暂时离开底部，但此时没有滚动动作，不能因此停止跟随。
                if (scrolling) {
                    followTail = atBottom
                } else if (atBottom) {
                    followTail = true
                }
            }
    }

    fun jumpMatch(step: Int) {
        if (matches.isEmpty()) return
        val currentIndex = matches.indexOfFirst { it.number == currentMatchLine }
            .let { if (it < 0) 0 else it }
        val nextIndex = ((currentIndex + step) % matches.size + matches.size) % matches.size
        val target = matches[nextIndex]
        currentMatchLine = target.number
        followTail = false
        val index = filteredEntries.indexOf(target)
        if (index >= 0) {
            scope.launch { listState.scrollToItem(filteredEntries.lastIndex - index) }
        }
    }

    fun copyText(text: String, message: String) {
        if (text.isEmpty()) return
        clipboard.setText(AnnotatedString(text))
        feedback = message
    }

    fun shareEntries(items: List<LogEntry>) {
        val text = items.joinToString("\n") { it.raw }
        if (text.isEmpty()) return
        val ok = sharePlainText(text, "分享运行日志")
        feedback = if (ok) "已打开分享面板" else "无法唤起分享面板"
    }

    fun exportEntries(items: List<LogEntry>, fileName: String) {
        if (items.isEmpty()) return
        val snapshot = items.toList()
        scope.launch {
            val path = withContext(Dispatchers.Default) {
                exportLogToDownloads(fileName, snapshot.joinToString("\n") { it.raw })
            }
            feedback = if (path != null) "已导出到 $path" else "导出失败"
        }
    }

    fun toggleSelection(number: Int) {
        selectedLines = if (number in selectedLines) selectedLines - number else selectedLines + number
    }

    FollowSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = window.sheetMaxWidth)
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (selectionMode) "已选择 ${selectedLines.size} 行" else "运行日志",
                        style = FollowTypeEmphasized.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val doc = document
                    val status = when {
                        doc == null -> "正在读取日志…"
                        entries.isEmpty() -> "暂无日志"
                        else -> buildString {
                            append("共 ").append(entries.size).append(" 行")
                            if (filteredEntries.size != entries.size) {
                                append(" · 筛选 ").append(filteredEntries.size).append(" 行")
                            }
                            if (doc.byteCount > 0) {
                                append(" · ").append(formatBytes(doc.byteCount.toLong()))
                            }
                        }
                    }
                    Text(
                        text = feedback ?: status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (feedback != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭日志面板",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("搜索日志") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "清空搜索",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { jumpMatch(1) }),
                )
                IconButton(
                    onClick = { jumpMatch(-1) },
                    enabled = matches.isNotEmpty(),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "上一个匹配",
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = if (queryNormalized.isEmpty()) "" else "$currentMatchPosition/${matches.size}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.widthIn(min = 36.dp),
                )
                IconButton(
                    onClick = { jumpMatch(1) },
                    enabled = matches.isNotEmpty(),
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "下一个匹配",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = filtersExpanded,
                    onClick = { filtersExpanded = !filtersExpanded },
                    label = { Text(if (filtersExpanded) "收起筛选" else "筛选") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = if (filtersExpanded) {
                                Icons.Rounded.KeyboardArrowUp
                            } else {
                                Icons.Rounded.KeyboardArrowDown
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
                if (!filtersExpanded) {
                    Text(
                        text = filterSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (filtersActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .weight(1f),
                    )
                }
            }

            if (filtersExpanded) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LogLevelFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = levelFilter == filter,
                            onClick = { levelFilter = filter },
                            label = { Text(filter.label) },
                        )
                    }
                }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item(key = "all-tags") {
                            FilterChip(
                                selected = selectedTag == null,
                                onClick = { selectedTag = null },
                                label = { Text("全部标签") },
                            )
                        }
                        items(tags, key = { it }) { tag ->
                            FilterChip(
                                selected = selectedTag == tag,
                                onClick = { selectedTag = if (selectedTag == tag) null else tag },
                                label = { Text(tag) },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectionMode) {
                    LogActionButton(
                        text = "复制选中",
                        icon = Icons.Rounded.ContentCopy,
                        enabled = selectedEntries.isNotEmpty(),
                        onClick = {
                            copyText(
                                selectedEntries.joinToString("\n") { it.raw },
                                "已复制选中（${selectedEntries.size} 行）",
                            )
                        },
                    )
                    LogActionButton(
                        text = "分享选中",
                        icon = Icons.Rounded.Share,
                        enabled = selectedEntries.isNotEmpty(),
                        onClick = { shareEntries(selectedEntries) },
                    )
                    LogActionButton(
                        text = "导出选中",
                        icon = Icons.Rounded.SaveAlt,
                        enabled = selectedEntries.isNotEmpty(),
                        onClick = { exportEntries(selectedEntries, "follow-log-selected.txt") },
                    )
                    LogActionButton(
                        text = "全选",
                        icon = Icons.Rounded.Check,
                        enabled = filteredEntries.isNotEmpty(),
                        onClick = {
                            selectedLines = filteredEntries.map { it.number }.toSet()
                            feedback = "已全选当前筛选（${filteredEntries.size} 行）"
                        },
                    )
                    LogActionButton(
                        text = "取消选择",
                        icon = Icons.Rounded.Close,
                        enabled = true,
                        onClick = { selectedLines = emptySet() },
                    )
                } else {
                    LogActionButton(
                        text = "复制全部",
                        icon = Icons.Rounded.ContentCopy,
                        enabled = entries.isNotEmpty(),
                        onClick = {
                            val raw = document?.rawText.orEmpty()
                            copyText(raw, "已复制全部日志")
                        },
                    )
                    LogActionButton(
                        text = "复制筛选",
                        icon = Icons.Rounded.ContentCopy,
                        enabled = filteredEntries.isNotEmpty(),
                        onClick = {
                            copyText(
                                filteredEntries.joinToString("\n") { it.raw },
                                "已复制筛选结果（${filteredEntries.size} 行）",
                            )
                        },
                    )
                    LogActionButton(
                        text = "分享",
                        icon = Icons.Rounded.Share,
                        enabled = filteredEntries.isNotEmpty(),
                        onClick = { shareEntries(filteredEntries) },
                    )
                    LogActionButton(
                        text = "导出",
                        icon = Icons.Rounded.SaveAlt,
                        enabled = filteredEntries.isNotEmpty(),
                        onClick = {
                            val fileName = if (filteredEntries.size == entries.size) {
                                "follow-log.txt"
                            } else {
                                "follow-log-filtered.txt"
                            }
                            exportEntries(filteredEntries, fileName)
                        },
                    )
                    LogActionButton(
                        text = "清空",
                        icon = Icons.Rounded.DeleteSweep,
                        enabled = entries.isNotEmpty(),
                        destructive = true,
                        onClick = { confirmClear = true },
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = wrapLines,
                    onClick = { wrapLines = !wrapLines },
                    label = { Text("自动换行") },
                )
                Spacer(Modifier.weight(1f))
                if (followTail) {
                    Text(
                        text = "实时跟随",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                } else {
                    TextButton(
                        onClick = { followTail = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerticalAlignBottom,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("回到底部", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(FollowRadius.large))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                if (displayedEntries.isEmpty()) {
                    Text(
                        text = if (entries.isEmpty()) "暂无日志" else "没有符合条件的日志",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        items(displayedEntries, key = { it.number }) { entry ->
                            LogLineRow(
                                entry = entry,
                                query = queryNormalized,
                                wrapLines = wrapLines,
                                isSelectionMode = selectionMode,
                                isSelected = entry.number in selectedLines,
                                isCurrentMatch = entry.number == currentMatchLine,
                                onClick = {
                                    if (selectionMode) {
                                        toggleSelection(entry.number)
                                    } else {
                                        copyText(entry.raw, "已复制第 ${entry.number} 行")
                                    }
                                },
                                onLongClick = {
                                    if (selectionMode) {
                                        toggleSelection(entry.number)
                                    } else {
                                        selectedLines = selectedLines + entry.number
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空日志？") },
            text = { Text("运行日志会被全部删除，无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        suppressPollUntilMs = Clock.System.now().toEpochMilliseconds() + LogClearQuietMs
                        document = LogDocument.Empty
                        feedback = "已清空日志"
                        state.clearLogs()
                    },
                ) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun LogActionButton(
    text: String,
    icon: ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(36.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        colors = if (destructive) {
            ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            )
        } else {
            ButtonDefaults.filledTonalButtonColors()
        },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(text = text, style = MaterialTheme.typography.labelMedium)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LogLineRow(
    entry: LogEntry,
    query: String,
    wrapLines: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isCurrentMatch: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = currentIsDarkTheme
    val highlightColor = scheme.primary.copy(alpha = if (isCurrentMatch) 0.48f else 0.30f)
    val text = remember(entry.raw, query, highlightColor) {
        highlightLogLine(entry.raw, query, highlightColor)
    }
    val warnAccent = if (dark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val errorAccent = if (dark) Color(0xFFF87171) else Color(0xFFB91C1C)
    val levelColor = when (entry.level) {
        LogLevel.Warn -> warnAccent
        LogLevel.Error -> errorAccent
        else -> scheme.onSurfaceVariant
    }
    val levelTint = when (entry.level) {
        LogLevel.Warn -> Color(0xFFF59E0B).copy(alpha = if (dark) 0.22f else 0.16f)
        LogLevel.Error -> Color(0xFFEF4444).copy(alpha = if (dark) 0.24f else 0.12f)
        else -> Color.Transparent
    }
    val overlay = when {
        isSelected -> scheme.primary.copy(alpha = 0.22f)
        isCurrentMatch -> scheme.primaryContainer.copy(alpha = 0.55f)
        else -> Color.Transparent
    }
    val horizontalScroll = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(FollowRadius.small))
            .background(levelTint)
            .background(overlay)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) scheme.primary else Color.Transparent)
                    .border(
                        width = 1.dp,
                        color = if (isSelected) scheme.primary else scheme.outline,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = entry.number.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = FontFamily.Monospace,
                fontFeatureSettings = "tnum",
            ),
            color = levelColor,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(40.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                ),
                color = scheme.onSurface,
                softWrap = wrapLines,
                maxLines = if (wrapLines) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Clip,
                modifier = if (wrapLines) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.horizontalScroll(horizontalScroll)
                },
            )
        }
    }
}

private fun highlightLogLine(raw: String, query: String, color: Color): AnnotatedString {
    if (query.isEmpty()) return AnnotatedString(raw)
    return buildAnnotatedString {
        var start = 0
        while (start <= raw.length) {
            val index = raw.indexOf(query, start, ignoreCase = true)
            if (index < 0) {
                append(raw.substring(start))
                break
            }
            if (index > start) append(raw.substring(start, index))
            withStyle(SpanStyle(background = color, fontWeight = FontWeight.SemiBold)) {
                append(raw.substring(index, index + query.length))
            }
            start = index + query.length
        }
    }
}
