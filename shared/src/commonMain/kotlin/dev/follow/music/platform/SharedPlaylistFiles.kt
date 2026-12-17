package dev.follow.music.platform

/**
 * 歌单分享文件的平台入口。
 *
 * 导出通过系统分享面板完成，导入通过系统文件选择器完成；平台实现只负责读写文本，
 * 编解码与校验在共享层完成，界面只处理文本。
 */

/**
 * 让用户选择歌单分享文件并读取全文。
 *
 * 取消选择或无法读取内容时回调 null，界面不因此显示失败提示。
 */
expect fun pickSharedPlaylistFile(onLoaded: (String?) -> Unit)

/**
 * 将分享内容写入临时文件并打开系统分享面板。
 *
 * 返回是否成功打开分享面板；失败时不抛出异常，由调用方处理提示。
 */
expect fun shareSharedPlaylistFile(fileName: String, content: String): Boolean
