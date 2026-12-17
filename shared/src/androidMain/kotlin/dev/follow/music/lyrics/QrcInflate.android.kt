package dev.follow.music.lyrics

import java.io.ByteArrayOutputStream
import java.util.zip.Inflater

internal actual fun inflateZlibOrNull(bytes: ByteArray): ByteArray? = runCatching {
    val inflater = Inflater()
    try {
        inflater.setInput(bytes)
        val output = ByteArrayOutputStream(bytes.size * 2)
        val buffer = ByteArray(4096)
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            // 损坏数据或占位密文可能既不产生输出也不结束，此时直接退出循环，避免死循环。
            if (count == 0) break
            output.write(buffer, 0, count)
        }
        if (output.size() == 0) null else output.toByteArray()
    } finally {
        inflater.end()
    }
}.getOrNull()
