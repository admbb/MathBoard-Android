package com.mathboard.nativeapp.ui.gemini

import kotlin.math.cos
import kotlin.math.sin

/** Coordinates in dp shared by the painted rail and its controls. */
internal object WheelLayout {
    data class Point(val x: Float, val y: Float)
    fun quarterPoint(angleDegrees: Float): Point {
        val angle = Math.toRadians(angleDegrees.toDouble())
        return Point(18f + 150f * sin(angle).toFloat(), 182f - 150f * cos(angle).toFloat())
    }
    fun quickNeedsList(heightDp: Float): Boolean = heightDp < 300f
}
