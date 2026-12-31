package dev.follow.music.core

// 平台分词失败时回落到内置词典与双字切分
// agents see: .agents/memories/codes/core-TitleSegmentation.md#回退与词典
/**
 * 把标题切成可选的检索词。
 *
 * 标点与括号作为分隔符丢弃；拉丁字母与数字按空白分词，中日韩文本优先使用平台分词器，
 * 不可用时回落到内置词典的最大匹配，未命中的连续文本按双字切分。
 */
fun segmentTitleWords(text: String): List<String> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    val platform = runCatching { platformSegmentWords(trimmed) }.getOrNull()
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
    if (!platform.isNullOrEmpty()) return platform
    return fallbackSegmentWords(trimmed)
}

/** 平台侧分词：Android 使用 ICU 词典，桌面端返回 null 走通用回退。 */
internal expect fun platformSegmentWords(text: String): List<String>?

/** 通用回退分词：供桌面端、单元测试与平台分词失败时使用。 */
internal fun fallbackSegmentWords(text: String): List<String> {
    val result = mutableListOf<String>()
    val run = StringBuilder()
    var runKind = CharKind.Other
    fun flush() {
        if (run.isEmpty()) return
        val value = run.toString()
        if (runKind == CharKind.Cjk) {
            result += segmentCjkRun(value)
        } else {
            result += value
        }
        run.clear()
        runKind = CharKind.Other
    }

    for (ch in text) {
        val kind = charKind(ch)
        if (kind == CharKind.Other) {
            flush()
            continue
        }
        if (kind != runKind) {
            flush()
            runKind = kind
        }
        run.append(ch)
    }
    flush()
    return result
}

private enum class CharKind { Cjk, Latin, Other }

private fun charKind(ch: Char): CharKind = when {
    ch.code in 0x4E00..0x9FFF ||
        ch.code in 0x3400..0x4DBF ||
        ch.code in 0xF900..0xFAFF ||
        ch.code in 0x3040..0x30FF ||
        ch.code in 0xAC00..0xD7AF -> CharKind.Cjk
    ch.isLetterOrDigit() -> CharKind.Latin
    else -> CharKind.Other
}

private fun segmentCjkRun(run: String): List<String> {
    val tokens = mutableListOf<String>()
    var index = 0
    while (index < run.length) {
        val maxLength = minOf(MaxWordLength, run.length - index)
        var matched: String? = null
        for (length in maxLength downTo 2) {
            val candidate = run.substring(index, index + length)
            if (candidate in FallbackWords) {
                matched = candidate
                break
            }
        }
        if (matched != null) {
            tokens += matched
            index += matched.length
            continue
        }
        val current = run[index].toString()
        val nextIsParticle = index + 1 < run.length && run[index + 1].toString() in ParticleChars
        if (current in ParticleChars || index == run.lastIndex || nextIsParticle) {
            tokens += current
            index++
        } else {
            tokens += run.substring(index, index + 2)
            index += 2
        }
    }
    return tokens
}

private const val MaxWordLength = 4

/** 功能字与虚词单独成词，不参与双字组合。 */
private val ParticleChars: Set<String> = "的了着过是在和与及或就都也很么吗呢啊吧呀哦我你他她它们这那哪谁之其而但为以于等".map { it.toString() }.toSet()

/** 回退分词使用的常用词表，仅在平台分词不可用时参与最大匹配。 */
private val FallbackWords: Set<String> = """
    我们 你们 他们 她们 它们 自己 这个 那个 一个 一些 一切 一直 一起 一样 一生 一世
    没有 什么 怎么 为什么 如果 因为 所以 但是 可是 还是 就是 只是 不是 可以 不能 不要 不会
    已经 曾经 永远 从来 仍然 依然 终于 突然 忽然 慢慢 轻轻 悄悄 静静 默默 独自 孤单
    世界 时间 时候 现在 以后 以前 未来 过去 回忆 记忆 忘记 想起 思念 想念 喜欢 爱情 恋爱
    告白 分手 离开 再见 遇见 等待 守候 陪伴 拥抱 亲吻 微笑 眼泪 哭泣 伤心 难过 快乐 幸福
    开心 孤独 寂寞 自由 梦想 希望 失望 绝望 勇气 坚强 温柔 温暖 阳光 月光 星光 星空 星星
    月亮 太阳 天空 大海 海洋 海浪 沙滩 海边 风景 微风 起风 吹过 城市 街道 夜晚 深夜 凌晨
    清晨 黄昏 夕阳 四季 春天 夏天 秋天 冬天 雪花 雨滴 下雨 雨天 故事 童话 电影 歌曲 音乐
    旋律 节奏 吉他 钢琴 声音 歌声 青春 少年 少女 女孩 男孩 朋友 兄弟 姐妹 家人 父母 爸爸
    妈妈 孩子 名字 人生 生命 生活 岁月 时光 流年 年华 终点 起点 开始 结束 继续 前行 出发
    旅行 远方 家乡 故乡 人间 天堂 天使 英雄 传奇 传说 神话 公主 王子 骑士 城堡 魔法 奇迹
    光芒 光线 光影 影子 黑暗 黑夜 黎明 彩虹 烟火 烟花 花火 火焰 燃烧 热情 心跳 呼吸 灵魂
    心情 心事 心愿 信号 电话 信息 消息 回答 答案 问题 结果 原因 理由 借口 承诺 誓言 约定
    祝福 祈祷 感谢 谢谢 对不起 没关系 你好 晚安 早安 平安 健康 顺利 成功 失败 努力 坚持
    放弃 选择 决定 发现 寻找 追逐 奔跑 飞翔 翅膀 山河 河流 湖水 湖泊 溪流 泉水 雨露 风霜
    冰雪 云雾 云朵 大地 草原 沙漠 森林 花朵 花瓣 树叶 落叶 春风 夏雨 秋风 冬雪
    晴天 稻香 夜曲 成都 故乡 周杰伦
""".trimIndent().split(Regex("""\s+""")).filter { it.isNotEmpty() }.toSet()
