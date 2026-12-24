package dev.follow.music.data

import dev.follow.music.core.BilibiliAccount

/** 哔哩哔哩账号凭据的本地存储，放在数据库键值表中。 */
object BilibiliAccountStore {

    private const val KEY = "bilibili_account"

    fun load(): BilibiliAccount =
        readDbJson(KEY, BilibiliAccount.serializer(), BilibiliAccount())

    fun save(account: BilibiliAccount) {
        writeDbJson(KEY, BilibiliAccount.serializer(), account)
    }
}
