package dev.follow.music.core

import kotlin.math.roundToInt

/** 浮层窗口左上角在屏幕坐标系里的像素位置。 */
data class FloatingLyricsOffsets(
    val x: Int,
    val y: Int,
)

// 分数是窗口中心，窗口坐标是左上角
// agents see: .agents/memories/codes/core-FloatingLyricsGeometry.md#位置分数是窗口中心
/**
 * 把「窗口中心的屏幕分数」换算成窗口左上角像素。
 *
 * 位置存分数是为了转屏与分屏之后仍落在相对同一处；而带 `Gravity.TOP|START`
 * 的 `WindowManager.LayoutParams` 取的是左上角，两者相差半个窗口。
 * 差的是窗口，不是屏幕：窗口被 `WRAP_CONTENT` 收到一两百像素宽时，
 * 按半个屏幕去减会把浮层整个送出屏幕，看起来就是「浮层不显示」。
 *
 * 换算结果整体钳进屏幕：分数由拖拽保存到文件，越界的历史数据也不该让浮层消失。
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
