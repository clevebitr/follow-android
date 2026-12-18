package dev.follow.music.platform

// 只打开对方搜索页，应用内不调用搜索接口
// agents see: .agents/memories/codes/platform-ExternalSearch.md#唤起对方应用的边界
/**
 * 打开哔哩哔哩的搜索页。
 *
 * 只将关键词交给对方应用或网页，由用户选择视频后再分享回本应用；
 * 本应用不调用搜索接口，也不抓取搜索结果。
 */
expect fun openBilibiliSearch(keyword: String)
