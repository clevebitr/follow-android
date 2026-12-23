package dev.follow.music.ui.desktop

import androidx.compose.ui.input.pointer.PointerIcon

/** 横向调整宽度的鼠标指针；不支持的平台返回默认指针。 */
expect fun horizontalResizePointerIcon(): PointerIcon
