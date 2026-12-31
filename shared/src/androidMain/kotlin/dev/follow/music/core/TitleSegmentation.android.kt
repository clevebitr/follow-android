package dev.follow.music.core

import android.icu.text.BreakIterator
import java.util.Locale

/** Android 使用 ICU 词典分词；宿主测试环境缺少实现时由调用方回落到通用分词。 */
internal actual fun platformSegmentWords(text: String): List<String>? = runCatching {
    val iterator = BreakIterator.getWordInstance(localeFor(text))
    iterator.setText(text)
    val words = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        val word = text.substring(start, end).trim()
        if (word.isNotEmpty() && word.any { it.isLetterOrDigit() }) words += word
        start = end
        end = iterator.next()
    }
    words
}.getOrNull()

/** 按标题脚本选择词典语言，避免系统语言与标题脚本不一致时退化为逐字切分。 */
private fun localeFor(text: String): Locale = when {
    text.any { it.code in 0xAC00..0xD7AF } -> Locale.KOREA
    text.any { it.code in 0x3040..0x30FF } -> Locale.JAPAN
    else -> Locale.CHINA
}
