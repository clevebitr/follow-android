package dev.follow.music.core

import dev.follow.music.data.LocalFiles
import dev.follow.music.platform.writePlatformLog
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * 轻量运行日志。
 *
 * 只记录导入、解析、获取歌词、播放这几条主链路的失败与关键节点，
 * 用于用户反馈问题后定位。默认关闭，由设置页手动开启；关闭时所有写入直接跳过，
 * 已有日志仍可查看与清空。日志超过上限时丢弃最早的约四成，防止文件无限增长。
 */
object AppLog {

    private const val FILE = "logs/follow.log"
    private const val MAX_BYTES = 256 * 1024

    /** 写入开关，由设置项更新；读取方可能在网络线程，因此用 @Volatile 保证可见性。 */
    @Volatile
    var enabled: Boolean = false
        private set

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    /** 单条堆栈的长度上限，防止异常递归写满日志文件。 */
    private const val MAX_STACK_CHARS = 8_000

    /**
     * 日志文件的近似字节数，避免每次写入都读取整份文件判断长度。
     * 首次写入时按文件实际长度初始化，已有日志可能接近上限。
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

    /** 写入完整堆栈；定位崩溃需要行号，只记录类名与消息不足以定位。 */
    fun stack(tag: String, message: String, throwable: Throwable) {
        write("E", tag, "$message\n${throwable.stackTraceToString().take(MAX_STACK_CHARS)}")
    }

    fun read(): String = synchronizedLog {
        runCatching { LocalFiles.read(FILE) }.getOrNull().orEmpty()
    }

    fun clear() {
        synchronizedLog {
            approxBytes = -1L
            runCatching { LocalFiles.remove(FILE) }
        }
    }

    fun path(): String = FILE

    private fun write(level: String, tag: String, message: String) {
        if (!enabled) return
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        val stamp = buildString {
            append(now.hour.toString().padStart(2, '0'))
            append(':')
            append(now.minute.toString().padStart(2, '0'))
            append(':')
            append(now.second.toString().padStart(2, '0'))
        }

        val line = "$stamp $level/$tag: ${message.replace('\n', ' ')}\n"
        // logcat 镜像与文件写入互不阻塞；平台日志失败不能影响业务流程。
        runCatching { writePlatformLog(level, tag, message) }
        // 日志失败不影响业务流程，例如宿主单测没有可用的应用上下文。
        synchronizedLog {
            runCatching {
                if (approxBytes < 0L) approxBytes = LocalFiles.byteSize(FILE)
                // 累计长度判断超限，避免逐行读取日志
                // agents see: .agents/memories/codes/state-FollowAppState.md#冷启动与切歌链路的主线程约束
                LocalFiles.append(FILE, line)
                approxBytes += line.encodeToByteArray().size
                if (approxBytes > MAX_BYTES) trimIfNeeded()
            }
        }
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
        // 按写入后的实际文件长度更新；中文日志的字节数约为字符数的三倍，
        // 按字符数估算会延后下一次裁剪判断。
        approxBytes = LocalFiles.byteSize(FILE)
    }
}
