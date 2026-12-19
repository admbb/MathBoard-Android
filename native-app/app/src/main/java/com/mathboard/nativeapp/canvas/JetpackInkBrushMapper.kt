package com.mathboard.nativeapp.canvas

import androidx.ink.brush.Brush
import com.mathboard.nativeapp.model.*

internal object JetpackInkBrushMapper {
    @Volatile var enabled = false
    fun supports(tool: ToolType) = tool.isHandwriting

    fun canRender(s: InkStroke) = supports(s.tool) || (!s.dashed && !s.filled &&
        (s.tool == ToolType.LINE || s.tool.canFill))

    fun brush(ink: InkStroke, zoom: Float = 1f): Brush {
        val family = JetpackInkBrushRegistry.family(ink)
        val size = ink.width.coerceAtLeast(.01f)
        val color = (ink.color and 0xffffff) or (ink.alpha.coerceIn(0, 255) shl 24)
        return Brush.createWithColorIntArgb(family, color, size,
            minOf(size, (.1f / zoom).coerceIn(.02f, .1f)))
    }
}
