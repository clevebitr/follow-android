package dev.follow.music.ui.components

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

actual fun encodeQrMatrix(text: String): QrMatrix? = runCatching {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0)
    val size = matrix.width
    val modules = BooleanArray(size * size) { index -> matrix[index % size, index / size] }
    QrMatrix(size, modules)
}.getOrNull()
