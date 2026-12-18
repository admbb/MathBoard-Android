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
    fun quickNeedsList(heightDp: Float): Boolean = heightDp < 344f

    // Distances measured leftward and downward from the right edge midpoint.
    fun quickPoint(index: Int, radius: Float): Point {
        val degrees = when (index) {
            in 0..4 -> (index - 2) * 27
            in 5..7 -> (index - 6) * 45
            8 -> -78
            9 -> 78
            else -> error("Unknown wheel slot")
        }
        val track = when (index) {
            in 0..4 -> radius * .78f
            in 5..7 -> maxOf(72f, radius * .36f)
            else -> radius * .82f
        }
        val angle = Math.toRadians(degrees.toDouble())
        return Point(track * cos(angle).toFloat(), track * sin(angle).toFloat())
    }
}
