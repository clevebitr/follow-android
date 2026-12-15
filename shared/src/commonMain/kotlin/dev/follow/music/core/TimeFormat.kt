package dev.follow.music.core

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * 时间与时长的人读格式化。
 *
 * 统一样式，避免统计页、播放页与趋势页各写一套：
 * 时长取中文阅读习惯的最大两个量级，日期按本地时区切日。
 */

/** 收听时长：`38 分钟`、`3 小时 12 分`、`2 天 4 小时`。 */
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

/** 相对时间：只精确到天，播放列表与统计卡片不需要秒级精度。 */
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

/** 日期：`2026年12月14日`。 */
fun formatDate(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val date = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone).date
    return "${date.year}年${date.monthNumber}月${date.dayOfMonth}日"
}

/** 年份：`2001 年`；没有发行时间时返回空串，由调用方决定是否隐藏。 */
fun formatYear(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    if (epochMs <= 0L) return ""
    val year = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone).date.year
    return "$year 年"
}

    /** 日期与时间：`13:05`。 */
fun formatClock(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val moment = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
    val hour = moment.hour.toString().padStart(2, '0')
    val minute = moment.minute.toString().padStart(2, '0')
    return "$hour:$minute"
}

/** 日期与时间：`2026年12月14日 13:05`。 */
fun formatDateTime(epochMs: Long, zone: TimeZone = TimeZone.currentSystemDefault()): String =
    "${formatDate(epochMs, zone)} ${formatClock(epochMs, zone)}"
