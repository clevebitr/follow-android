package dev.follow.music.core

import dev.follow.music.data.LocalFiles
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * 轻量运行日志。
 *
 * 只记录导入、解析、获取歌词、播放这几条主链路的失败与关键节点，
 * 用于用户反馈问题后定位；超过上限时丢弃最早的四成，避免无限增长。
 */
object AppLog {

    private const val FILE = "logs/follow.log"
    private const val MAX_BYTES = 256 * 1024

    /** 单条堆栈的上限：极端递归会把日志刷爆。 */
    private const val MAX_STACK_CHARS = 8_000

    /**
     * 当前日志文件的近似字节数，避免每写一行都把整份日志读回来判断长度。
     * 首次写入时用文件长度初始化（老日志可能已经接近上限）。
     */
    private var approxBytes: Long = -1L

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

    fun clear() {
        approxBytes = -1L
        LocalFiles.remove(FILE)
    }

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
        if (approxBytes < 0L) approxBytes = LocalFiles.byteSize(FILE)
        // 只累加长度，超限才回读裁剪；每写一行都读整份日志会拖住主线程
        // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
        LocalFiles.append(FILE, line)
        approxBytes += line.encodeToByteArray().size
        if (approxBytes > MAX_BYTES) trimIfNeeded()
    }

    private fun trimIfNeeded() {
        val text = LocalFiles.read(FILE) ?: run {
            approxBytes = 0L
            return
        }
        val fileBytes = LocalFiles.byteSize(FILE)
        if (fileBytes <= MAX_BYTES) {
            approxBytes = fileBytes
            return
        }

        val keepFrom = (text.length * 0.4).toInt()
        val newline = text.indexOf('\n', keepFrom)
        val kept = if (newline >= 0) text.substring(newline + 1) else text.substring(keepFrom)
        LocalFiles.write(FILE, kept)
        // 裁剪以真实文件长度收尾：中文日志的字符数与字节数差三倍，
        // 用字符数回填近似值会让下一次超限判断延迟很多。
        approxBytes = LocalFiles.byteSize(FILE)
    }
}
