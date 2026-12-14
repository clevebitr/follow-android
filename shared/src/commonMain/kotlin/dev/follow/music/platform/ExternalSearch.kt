package dev.follow.music.platform

// 只唤起对方搜索页，应用内不调搜索接口
// agents see: .agents/memories/codes/platform-ExternalSearch.md#唤起对方应用的边界
/**
 * 唤起哔哩哔哩的搜索页。
 *
 * 只把关键词交给对方应用或网页，由用户自己挑视频再分享回来；
 * 本应用不调用任何搜索接口，也不抓取搜索结果。
 */
expect fun openBilibiliSearch(keyword: String)
