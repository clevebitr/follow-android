package dev.follow.music.core

/** 计算 UTF-8 文本的 SHA-256 十六进制摘要，结果使用小写字母。 */
expect fun linkSha256Hex(text: String): String

/** 以文本为密钥计算 HMAC-SHA256 十六进制摘要，结果使用小写字母。 */
expect fun linkHmacSha256Hex(key: String, text: String): String

/** 生成指定长度的随机数字配对码，允许前导零。 */
expect fun linkRandomPin(length: Int): String

/** 生成指定字节数的随机十六进制字符串，结果使用小写字母。 */
expect fun linkRandomHex(byteCount: Int): String
