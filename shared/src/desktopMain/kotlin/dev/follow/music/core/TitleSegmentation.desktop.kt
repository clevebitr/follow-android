package dev.follow.music.core

/** 桌面端 JVM 自带分词器不处理中文词语，返回 null 由通用回退分词处理。 */
internal actual fun platformSegmentWords(text: String): List<String>? = null
