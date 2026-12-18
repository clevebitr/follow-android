package dev.follow.music.ui.player

/** 播放页的三个分页；枚举顺序即左右滑动顺序。 */
enum class PlayerPage(val label: String) {
    Cover("封面"),
    Lyrics("歌词"),
    Stats("统计"),
}
