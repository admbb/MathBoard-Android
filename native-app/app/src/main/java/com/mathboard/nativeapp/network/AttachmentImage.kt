package com.mathboard.nativeapp.network

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

internal fun encodeAttachment(bitmap: Bitmap): ByteArray {
    val scale = 1920f / maxOf(bitmap.width, bitmap.height)
    val image = if (scale >= 1f) bitmap else Bitmap.createScaledBitmap(
        bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true
    )
    return try {
        val bytes = ByteArrayOutputStream()
        check(image.compress(Bitmap.CompressFormat.PNG, 100, bytes)) { "图片编码失败" }
        bytes.toByteArray()
    } finally {
        if (image !== bitmap) image.recycle()
    }
}
