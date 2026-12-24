package dev.follow.music.core

actual fun linkSha256Hex(text: String): String = LinkCryptoJvm.sha256Hex(text)

actual fun linkHmacSha256Hex(key: String, text: String): String = LinkCryptoJvm.hmacSha256Hex(key, text)

actual fun linkRandomPin(length: Int): String = LinkCryptoJvm.randomPin(length)

actual fun linkRandomHex(byteCount: Int): String = LinkCryptoJvm.randomHex(byteCount)
