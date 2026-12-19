package dev.follow.music.core

// 正则使用顶层常量，避免重复编译
// agents see: .agents/memories/codes/core-ChartEntry.md#匹配开销
// 归一化规则集中在一处
// agents see: .agents/memories/codes/core-PlaylistShare.md#归一化正则
/** 括号内的补充说明不参与标题匹配。 */
private val MatchBracket = Regex("""[（(【\[].*?[)）】\]]""")

/** 标题与作者比较时忽略的空白与标点。 */
private val MatchPunctuation = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")

/** 转为小写并去除括号内容与标点，减少不同写法造成的匹配失败。 */
internal fun normalizeMatchText(text: String): String =
    MatchPunctuation.replace(MatchBracket.replace(text.lowercase(), ""), "")

/** 去除空白与标点并转为小写，用于缓存键等只需统一写法的场景。 */
internal fun normalizePunctuationText(text: String): String =
    MatchPunctuation.replace(text.lowercase(), "")

/** 判断两个名字是否存在包含关系，兼容合作者写法的差异。 */
internal fun nameMatches(localName: String, remoteName: String): Boolean =
    normalizedNameMatches(normalizeMatchText(localName), normalizeMatchText(remoteName))

/** 与 [nameMatches] 规则相同，供已经归一化过名字的调用方使用。 */
internal fun normalizedNameMatches(local: String, remote: String): Boolean {
    if (local.isEmpty() || remote.isEmpty()) return false
    return local.contains(remote) || remote.contains(local)
}
