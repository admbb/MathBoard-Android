package com.mathboard.nativeapp.canvas

import androidx.ink.brush.Brush
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.StockBrushes
import com.mathboard.nativeapp.model.*

internal object JetpackInkBrushMapper {
    fun supports(tool: ToolType) = tool == ToolType.PEN || tool == ToolType.HIGHLIGHTER

    fun brush(ink: InkStroke, zoom: Float = 1f): Brush {
        val family = when {
            ink.tool == ToolType.HIGHLIGHTER -> StockBrushes.highlighter(SelfOverlap.DISCARD)
            ink.nibStyle == PenNibStyle.BALLPOINT -> StockBrushes.marker()
            else -> StockBrushes.pressurePen()
        }
        val size = ink.width.coerceAtLeast(.01f)
        val color = (ink.color and 0xffffff) or (ink.alpha.coerceIn(0, 255) shl 24)
        return Brush.createWithColorIntArgb(family, color, size,
            minOf(size, (.1f / zoom).coerceIn(.02f, .1f)))
    }
}
