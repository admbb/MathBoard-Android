package com.mathboard.nativeapp.canvas

import android.graphics.Canvas

fun interface RemoteInkOverlay {
    fun draw(canvas: Canvas, page: String, zoom: Float)
}
