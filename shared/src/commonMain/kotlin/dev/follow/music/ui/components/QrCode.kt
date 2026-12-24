package dev.follow.music.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/** 二维码点阵：按行保存模块，true 表示深色模块。 */
class QrMatrix(val size: Int, private val modules: BooleanArray) {
    fun at(x: Int, y: Int): Boolean = modules[y * size + x]
}

/** 把文本编码为二维码点阵（含四模块静区）；平台实现失败时返回 null。 */
expect fun encodeQrMatrix(text: String): QrMatrix?

/** 绘制二维码；无法编码时只画背景，由调用方提供失败提示。 */
@Composable
fun QrCodeImage(
    text: String,
    modifier: Modifier = Modifier,
    foreground: Color = Color.Black,
    background: Color = Color.White,
) {
    val matrix = remember(text) { encodeQrMatrix(text) }
    if (matrix == null) {
        Box(modifier)
        return
    }
    Canvas(modifier) {
        drawRect(background)
        val count = matrix.size
        if (count <= 0) return@Canvas
        val cell = minOf(size.width, size.height) / count
        val offsetX = (size.width - cell * count) / 2f
        val offsetY = (size.height - cell * count) / 2f
        for (y in 0 until count) {
            for (x in 0 until count) {
                if (!matrix.at(x, y)) continue
                drawRect(
                    color = foreground,
                    topLeft = Offset(offsetX + x * cell, offsetY + y * cell),
                    // 多画半个像素避免相邻模块之间出现缝隙。
                    size = Size(cell + 0.5f, cell + 0.5f),
                )
            }
        }
    }
}
