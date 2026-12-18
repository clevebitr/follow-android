package dev.follow.music.core

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * 时间与日期的可读文本格式化。
 *
 * 统一格式，避免统计页、播放页与趋势页各自实现；
 * 时长取中文阅读习惯中最大的两个量级，日期按本地时区划分。
 */

/** 收听时长，如 `38 分钟`、`3 小时 12 分`、`2 天 4 小时`。 */
fun formatListenDuration(millis: Long): String {
    if (millis <= 0L) return "0 分钟"

    val totalMinutes = millis / 60_000L
    if (totalMinutes < 1L) return "不到 1 分钟"

    val totalHours = totalMinutes / 60
    val minutes = totalMinutes % 60
    if (totalHours < 1) return "$minutes 分钟"

    val days = totalHours / 24
    val hours = totalHours % 24
    return when {
        days <= 0 -> if (minutes == 0L) "$hours 小时" else "$hours 小时 $minutes 分"
        hours <= 0 -> if (minutes == 0L) "$days 天" else "$days 天 $minutes 分"
        else -> "$days 天 $hours 小时"
    }
}

/** 相对时间：按分钟、小时、天、月取整显示，用于播放列表与统计卡片。 */
fun formatRelativeTime(epochMs: Long, nowMs: Long): String {
    val elapsed = (nowMs - epochMs).coerceAtLeast(0L)
    val minutes = elapsed / 60_000L
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "$minutes 分钟前"
        minutes < 60 * 24 -> "${minutes / 60} 小时前"
        minutes < 60 * 24 * 30 -> "${minutes / (60 * 24)} 天前"
        else -> "${minutes / (60 * 24 * 30)} 个月前"
    }
}

/** 日期，如 `2026年12月14日`。 */
fun formatDate(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val date = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone).date
    return "${date.year}年${date.monthNumber}月${date.dayOfMonth}日"
}

/** 年份，如 `2001 年`；没有发行时间时返回空串，由调用方决定是否隐藏。 */
fun formatYear(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    if (epochMs <= 0L) return ""
    val year = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone).date.year
    return "$year 年"
}

/** 时刻，如 `13:05`，按 24 小时制补零。 */
fun formatClock(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val moment = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
    val hour = moment.hour.toString().padStart(2, '0')
    val minute = moment.minute.toString().padStart(2, '0')
    return "$hour:$minute"
}

/** 日期与时间，如 `2026年12月14日 13:05`。 */
fun formatDateTime(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String =
    "${formatDate(epochMs, zone)} ${formatClock(epochMs, zone)}"

/** 文件大小，按 KB、MB 取整显示。 */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** 缓存有效期：七天（毫秒）。 */
const val SEVEN_DAYS_MS: Long = 7L * 24 * 60 * 60 * 1000

/** 记录时间仍在有效期内；未记录写入时间时视为已过期。 */
internal fun isWithinTtl(savedAtMs: Long, nowMs: Long, ttlMs: Long): Boolean =
    savedAtMs > 0L && nowMs - savedAtMs <= ttlMs

/** 取两个时间戳中较早的一个，0 及以下视为未记录。 */
internal fun earlierTimestamp(a: Long, b: Long): Long = when {
    a <= 0L -> b
    b <= 0L -> a
    else -> minOf(a, b)
}
