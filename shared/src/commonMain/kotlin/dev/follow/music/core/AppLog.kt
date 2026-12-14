package dev.follow.music.core

import dev.follow.music.data.LocalFiles
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * 轻量运行日志。
 *
 * 只记录导入、解析、取词、播放这几条主链路的失败与关键节点，
 * 用于用户反馈问题后定位；超过上限时丢弃最早的四成，避免无限增长。
 */
object AppLog {

    private const val FILE = "logs/follow.log"
    private const val MAX_BYTES = 256 * 1024

    /** 单条堆栈的上限：极端递归会把日志刷爆。 */
    private const val MAX_STACK_CHARS = 8_000

    fun info(tag: String, message: String) = write("I", tag, message)

    fun warn(tag: String, message: String) = write("W", tag, message)

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val detail = if (throwable == null) {
            message
        } else {
            "$message | ${throwable::class.simpleName}: ${throwable.message}"
        }
        write("E", tag, detail)
    }

    /** 完整堆栈：崩溃现场需要行号，只记类名与消息不够定位。 */
    fun stack(tag: String, message: String, throwable: Throwable) {
        write("E", tag, "$message\n${throwable.stackTraceToString().take(MAX_STACK_CHARS)}")
    }

    fun read(): String = LocalFiles.read(FILE).orEmpty()

    fun clear() = LocalFiles.remove(FILE)

    fun path(): String = FILE

    private fun write(level: String, tag: String, message: String) {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val stamp = buildString {
            append(now.hour.toString().padStart(2, '0'))
            append(':')
            append(now.minute.toString().padStart(2, '0'))
            append(':')
            append(now.second.toString().padStart(2, '0'))
        }

        val line = "$stamp $level/$tag: ${message.replace('\n', ' ')}\n"
        LocalFiles.append(FILE, line)
        trimIfNeeded()
    }

    private fun trimIfNeeded() {
        val text = LocalFiles.read(FILE) ?: return
        if (text.length <= MAX_BYTES) return

        val keepFrom = (text.length * 0.4).toInt()
        val newline = text.indexOf('\n', keepFrom)
        val kept = if (newline >= 0) text.substring(newline + 1) else text.takeLast(MAX_BYTES / 2)
        LocalFiles.write(FILE, kept)
    }
}
