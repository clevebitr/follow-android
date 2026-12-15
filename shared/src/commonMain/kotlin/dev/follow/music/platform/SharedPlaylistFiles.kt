package dev.follow.music.platform

/**
 * 歌单分享文件的平台出入口。
 *
 * 导出交给系统分享面板，导入交给系统文件选择器；两边的平台实现只负责取文本，
 * 编解码与校验留在共享层，界面只面对文本。
 */

/**
 * 让用户挑一个歌单分享文件并读出全文。
 *
 * 取消选择或读不出内容时回调 null，由界面保持安静，不把「用户取消」当失败提示。
 */
expect fun pickSharedPlaylistFile(onLoaded: (String?) -> Unit)

/**
 * 把分享内容写成临时文件并唤起系统分享面板。
 *
 * 返回是否成功唤起；失败时由调用方给出提示，不抛异常。
 */
expect fun shareSharedPlaylistFile(fileName: String, content: String): Boolean
