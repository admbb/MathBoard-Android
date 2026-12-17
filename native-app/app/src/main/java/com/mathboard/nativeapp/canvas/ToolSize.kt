package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*

internal object ToolSize {
    fun base(tool: ToolType, width: Float, nib: PenNibStyle, grade: PencilGrade, highlighter: Float) =
        when (tool) {
            ToolType.PENCIL -> (width * .85f * grade.widthScale).coerceAtLeast(1.4f)
            ToolType.HIGHLIGHTER -> highlighter.coerceIn(8f,44f)
            ToolType.PEN -> width * when (nib) {
                PenNibStyle.FOUNTAIN -> 1f
                PenNibStyle.BALLPOINT -> .92f
                PenNibStyle.CALLIGRAPHY -> 1.25f
            }
            else -> width
        }

    // Stationary tip. Moving ink additionally responds to speed, angle and pressure.
    fun diameter(tool: ToolType, width: Float, nib: PenNibStyle, grade: PencilGrade,
                 highlighter: Float, eraserRadius: Float, zoom: Float): Float =
        if (tool == ToolType.ERASER) 2 * eraserRadius
        else base(tool, width, nib, grade, highlighter) * zoom
}
