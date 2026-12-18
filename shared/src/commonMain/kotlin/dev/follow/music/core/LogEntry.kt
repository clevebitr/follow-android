package dev.follow.music.core

/** 日志级别；无法识别的行归入 [Other]。 */
enum class LogLevel { Info, Warn, Error, Other }

/** 一行运行日志及其行号；行号从 1 开始，按文件原顺序保留。 */
data class LogEntry(
    val number: Int,
    val level: LogLevel,
    val tag: String,
    val raw: String,
)

/**
 * 解析后的运行日志。
 *
 * [rawText] 保留文件原文用于对比刷新；[entries] 保留无法按格式解析的行，
 * 避免异常堆栈或旧日志在查看器里消失。
 */
data class LogDocument(
    val rawText: String = "",
    val entries: List<LogEntry> = emptyList(),
    val tags: List<String> = emptyList(),
    val byteCount: Int = 0,
) {
    companion object {
        val Empty = LogDocument()
    }
}

private val LogLinePattern = Regex("""^(\d{2}:\d{2}:\d{2}) ([IWE])/([^:]+): ?(.*)$""")

/** 解析整份运行日志；标签按出现次数降序、同次数按名称排序，便于先看到常用标签。 */
fun parseLogText(text: String): LogDocument {
    val body = text.trimEnd('\n')
    val entries = if (body.isEmpty()) {
        emptyList()
    } else {
        body.split('\n').mapIndexed { index, raw ->
            val match = LogLinePattern.matchEntire(raw)
            if (match == null) {
                LogEntry(number = index + 1, level = LogLevel.Other, tag = "", raw = raw)
            } else {
                LogEntry(
                    number = index + 1,
                    level = when (match.groupValues[2]) {
                        "I" -> LogLevel.Info
                        "W" -> LogLevel.Warn
                        "E" -> LogLevel.Error
                        else -> LogLevel.Other
                    },
                    tag = match.groupValues[3],
                    raw = raw,
                )
            }
        }
    }
    val tags = entries
        .map { it.tag }
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { it.key }
    return LogDocument(
        rawText = text,
        entries = entries,
        tags = tags,
        byteCount = text.encodeToByteArray().size,
    )
}
