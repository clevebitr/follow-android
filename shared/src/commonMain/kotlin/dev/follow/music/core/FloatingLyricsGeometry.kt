package dev.follow.music.core

import kotlin.math.roundToInt

/** 浮层窗口左上角在屏幕坐标系中的像素位置。 */
data class FloatingLyricsOffsets(
    val x: Int,
    val y: Int,
)

// 分数是窗口中心，窗口坐标是左上角
// agents see: .agents/memories/codes/core-FloatingLyricsGeometry.md#位置分数是窗口中心
/**
 * 把窗口中心的屏幕比例坐标换算为窗口左上角的像素坐标。
 *
 * 位置以屏幕比例保存，转屏或分屏后仍落在相对同一位置；而使用
 * `Gravity.TOP|START` 的 `WindowManager.LayoutParams` 需要左上角坐标，
 * 两者相差半个窗口宽高。相减的是窗口宽高的一半，不是屏幕宽高的一半：
 * 窗口使用 `WRAP_CONTENT` 时宽高只有一两百像素，减半个屏幕会使窗口移出屏幕。
 *
 * 换算结果限制在屏幕范围内，因此拖拽保存到文件的越界数据也不会使浮层不可见。
 */
fun floatingLyricsOffsets(
    placement: FloatingLyricsPlacement,
    screenWidthPx: Int,
    screenHeightPx: Int,
    windowWidthPx: Int,
    windowHeightPx: Int,
): FloatingLyricsOffsets {
    if (screenWidthPx <= 0 || screenHeightPx <= 0) return FloatingLyricsOffsets(0, 0)

    val windowWidth = windowWidthPx.coerceAtLeast(0)
    val windowHeight = windowHeightPx.coerceAtLeast(0)
    val maxX = (screenWidthPx - windowWidth).coerceAtLeast(0)
    val maxY = (screenHeightPx - windowHeight).coerceAtLeast(0)

    val x = (placement.xFraction * screenWidthPx - windowWidth / 2f).roundToInt()
    val y = (placement.yFraction * screenHeightPx - windowHeight / 2f).roundToInt()
    return FloatingLyricsOffsets(
        x = x.coerceIn(0, maxX),
        y = y.coerceIn(0, maxY),
    )
}
