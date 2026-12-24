package dev.follow.tv.core

/** 标题与作者匹配时使用的归一化规则，与手机端保持一致。 */
internal val MatchBracket = Regex("""[（(【\[].*?[)）】\]]""")
internal val MatchPunctuation = Regex("""[\s\-_/·:：,，.。!！?？'"“”‘’]""")

internal fun normalizeMatchText(text: String): String =
    MatchPunctuation.replace(MatchBracket.replace(text.lowercase(), ""), "")

internal fun nameMatches(localName: String, remoteName: String): Boolean {
    val local = normalizeMatchText(localName)
    val remote = normalizeMatchText(remoteName)
    if (local.isEmpty() || remote.isEmpty()) return false
    return local.contains(remote) || remote.contains(local)
}
