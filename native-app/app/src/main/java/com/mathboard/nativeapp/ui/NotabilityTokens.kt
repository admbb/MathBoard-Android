package com.mathboard.nativeapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View

/**
 * Exact Apple HIG / Notability-grade design tokens ported from src/design-system/tokens.css.
 */
object NotabilityTokens {
    fun surface(dark: Boolean) = if (dark) Color.parseColor("#1C1C1E") else Color.parseColor("#FFFFFF")
    fun grouped(dark: Boolean) = if (dark) Color.parseColor("#141416") else Color.parseColor("#F5F6F8")
    fun border(dark: Boolean) = if (dark) Color.argb(122, 84, 84, 88) else Color.argb(36, 60, 60, 67)
    fun label(dark: Boolean) = if (dark) Color.parseColor("#F5F5F7") else Color.parseColor("#1C1C1E")
    fun label2(dark: Boolean) = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#515158")
    fun accent(dark: Boolean) = if (dark) Color.parseColor("#409CFF") else Color.parseColor("#0071EC")
    fun accentTint(dark: Boolean) = if (dark) Color.argb(56, 10, 132, 255) else Color.argb(32, 0, 113, 236)
    fun danger(dark: Boolean) = if (dark) Color.parseColor("#FF6961") else Color.parseColor("#C81E1E")
    fun success(dark: Boolean) = if (dark) Color.parseColor("#30D158") else Color.parseColor("#146C43")

    val curatedSwatches = listOf(
        Color.parseColor("#1C1C1E"),
        Color.parseColor("#475569"),
        Color.parseColor("#0055CC"),
        Color.parseColor("#0284C7"),
        Color.parseColor("#C81E1E"),
        Color.parseColor("#E11D48"),
        Color.parseColor("#EA580C"),
        Color.parseColor("#146C43"),
        Color.parseColor("#7C3AED"),
        Color.parseColor("#0F766E")
    )

    fun isLightColor(color: Int): Boolean {
        val lum = (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0
        return lum > 0.65
    }

    fun pillBg(fill: Int, stroke: Int, radiusPx: Float, strokePx: Int = 2): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = radiusPx
            setColor(fill)
            if (stroke != Color.TRANSPARENT && strokePx > 0) {
                setStroke(strokePx, stroke)
            }
        }
    }
}
