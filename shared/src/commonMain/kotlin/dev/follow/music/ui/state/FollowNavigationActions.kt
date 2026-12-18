package dev.follow.music.ui.state

import dev.follow.music.core.LibrarySort

fun FollowAppState.navigateTo(target: Screen) {
    // 曲库为空时播放页没有可播放内容；有曲目就允许进入，
    // 因为刚提交导入时播放快照尚未更新。
    if (target is Screen.Player && tracksWithSource().isEmpty()) return
    screen = target
}

/** 切换曲库分区内的页面，由顶部选项点击和左右滑动触发。 */
fun FollowAppState.selectLibraryPage(page: LibraryPage) {
    libraryPage = page
}

/**
 * 曲库的列表或网格显示模式。
 *
 * 保存在曲库数据中而非界面状态：进出播放页会重建整个分区，
 * 使用 `rememberSaveable` 时子树被移除后无法恢复。
 */
val FollowAppState.libraryGrid: Boolean get() = library.libraryGrid

fun FollowAppState.toggleLibraryGrid() {
    library = library.copy(libraryGrid = !library.libraryGrid)
    persistLibrary()
}

/** 曲库的排序方式，随曲库一起保存到文件。 */
val FollowAppState.librarySort: LibrarySort get() = library.librarySort

fun FollowAppState.selectLibrarySort(sort: LibrarySort) {
    if (library.librarySort == sort) return
    library = library.copy(librarySort = sort)
    persistLibrary()
}

/** 返回上一级，返回 false 表示交由系统处理。 */
fun FollowAppState.back(): Boolean {
    if (artistPicker.visible) {
        dismissArtistPicker()
        return true
    }
    if (popDetail()) return true

    return when (screen) {
        is Screen.Player -> {
            screen = lastTab
            true
        }

        // 悬浮歌词样式是设置的下级页面。
        is Screen.FloatingLyrics -> {
            screen = Screen.Settings
            true
        }

        // 歌单详情是曲库的下级页面，返回时回到曲库并停在歌单页。
        is Screen.PlaylistDetail -> {
            screen = Screen.Library
            libraryPage = LibraryPage.Playlists
            true
        }

        else -> false
    }
}
