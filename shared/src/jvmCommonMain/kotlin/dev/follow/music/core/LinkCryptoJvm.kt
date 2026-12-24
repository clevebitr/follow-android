package dev.follow.music.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Android 与桌面端共用的加密摘要与随机数实现。
 *
 * 配对证明与请求签名只需要 SHA-256、HMAC-SHA256 和安全随机数，
 * 直接使用 JVM 标准库，不引入额外依赖。
 */
internal object LinkCryptoJvm {

    private const val HEX = "0123456789abcdef"
    private val random = SecureRandom()

    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).toHexLower()

    fun hmacSha256Hex(key: String, text: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.encodeToByteArray(), "HmacSHA256"))
        return mac.doFinal(text.encodeToByteArray()).toHexLower()
    }

    fun randomPin(length: Int): String {
        if (length <= 0) return ""
        return buildString(length) {
            repeat(length) { append(random.nextInt(10)) }
        }
    }

    fun randomHex(byteCount: Int): String {
        if (byteCount <= 0) return ""
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        return bytes.toHexLower()
    }

    private fun ByteArray.toHexLower(): String = buildString(size * 2) {
        for (byte in this@toHexLower) {
            val value = byte.toInt() and 0xFF
            append(HEX[value ushr 4])
            append(HEX[value and 0x0F])
        }
    }
}
