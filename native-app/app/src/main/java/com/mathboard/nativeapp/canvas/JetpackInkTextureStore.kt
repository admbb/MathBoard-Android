package com.mathboard.nativeapp.canvas

import android.graphics.Bitmap
import androidx.ink.brush.TextureBitmapStore
import kotlin.random.Random

internal object JetpackInkTextureStore : TextureBitmapStore {
    const val GRAIN = "pencil_graphite_grain_v1"
    private val grain by lazy {
        val rng = Random(854)
        val pixels = IntArray(256 * 256) {
            val opacity = if (rng.nextInt(10) == 0) 15 else rng.nextInt(72, 256)
            (opacity shl 24) or 0xffffff
        }
        Bitmap.createBitmap(pixels, 256, 256, Bitmap.Config.ARGB_8888)
    }
    override fun get(clientTextureId: String): Bitmap? =
        if (clientTextureId == GRAIN) grain else null
}
