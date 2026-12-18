package com.mathboard.nativeapp.feature.reference

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Decodes from the original image rather than a downscaled screen preview. */
internal suspend fun exportReferenceImage(resolver: ContentResolver, uri: Uri, region: NormalizedRegion,
    maxEdge: Int = 2048): Bitmap = withContext(Dispatchers.IO) {
    require(maxEdge > 0)
    val descriptor = resolver.openFileDescriptor(uri, "r") ?: error("无法读取原图")
    descriptor.use { fd ->
        val decoder = BitmapRegionDecoder.newInstance(fd.fileDescriptor, false) ?: error("不支持该图片格式")
        try {
            val bounds = Rect(floor(region.left * decoder.width).toInt().coerceIn(0, decoder.width - 1),
                floor(region.top * decoder.height).toInt().coerceIn(0, decoder.height - 1),
                ceil(region.right * decoder.width).toInt().coerceIn(1, decoder.width),
                ceil(region.bottom * decoder.height).toInt().coerceIn(1, decoder.height))
            require(bounds.width() > 0 && bounds.height() > 0) { "选区为空" }
            var sample = 1
            while (max(bounds.width(), bounds.height()).toLong() > maxEdge.toLong() * sample) sample *= 2
            decoder.decodeRegion(bounds, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }) ?: error("无法解码原图选区")
        } finally { decoder.recycle() }
    }
}
