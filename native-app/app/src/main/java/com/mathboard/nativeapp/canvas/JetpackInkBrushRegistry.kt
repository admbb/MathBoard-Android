package com.mathboard.nativeapp.canvas

import androidx.ink.brush.*
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import com.mathboard.nativeapp.model.*

internal object JetpackInkBrushRegistry {
    private fun behavior(source: SourceNode.Source, limit: Float, target: TargetNode.Target,
                         from: Float, to: Float) =
        BrushBehavior(TargetNode(target, from, to, SourceNode(source, 0f, limit)))

    private fun pencil(grade: PencilGrade): BrushFamily {
        // ToolSize and the document already include the grade's width and base alpha.
        val tile = 112f / grade.widthScale
        val paint = BrushPaint(listOf(BrushPaint.TilingTexture(JetpackInkTextureStore.GRAIN, tile, tile)))
        val tip = BrushTip(behaviors = listOf(
            behavior(SourceNode.Source.NORMALIZED_PRESSURE, 1f, TargetNode.Target.OPACITY_MULTIPLIER,
                .20f + grade.alpha / 1500f, 1f),
            behavior(SourceNode.Source.TILT_IN_RADIANS, 1.45f, TargetNode.Target.WIDTH_MULTIPLIER, 1f, 2.8f),
            behavior(SourceNode.Source.TILT_IN_RADIANS, 1.45f, TargetNode.Target.HEIGHT_MULTIPLIER, 1f, 1.45f)
        ))
        return BrushFamily(listOf(BrushCoat(tip, paint)))
    }

    private val families: Map<String, BrushFamily> by lazy {
        val nib = BrushTip(scaleY = .32f, cornerRounding = .25f, rotationDegrees = -38f,
            behaviors = listOf(
                behavior(SourceNode.Source.TILT_X_IN_RADIANS, 1.57f,
                    TargetNode.Target.ROTATION_OFFSET_IN_RADIANS, 0f, .55f),
                behavior(SourceNode.Source.NORMALIZED_PRESSURE, 1f,
                    TargetNode.Target.SIZE_MULTIPLIER, .65f, 1.25f)))
        mapOf(
            "pen_fountain" to StockBrushes.pressurePen(),
            "pen_ballpoint" to StockBrushes.marker(),
            "pen_calligraphy" to BrushFamily(listOf(BrushCoat(nib))),
            "highlighter" to StockBrushes.highlighter(SelfOverlap.DISCARD),
            "pencil_2h" to pencil(PencilGrade.H2), "pencil_hb" to pencil(PencilGrade.HB),
            "pencil_2b" to pencil(PencilGrade.B2), "pencil_4b" to pencil(PencilGrade.B4)
        )
    }

    fun key(ink: InkStroke): String = when (ink.tool) {
        ToolType.PENCIL -> "pencil_" + PencilGrade.entries.minBy { kotlin.math.abs(it.alpha - ink.alpha) }.label.lowercase()
        ToolType.HIGHLIGHTER -> "highlighter"
        ToolType.PEN -> "pen_" + ink.nibStyle.name.lowercase()
        else -> "pen_ballpoint"
    }

    fun family(ink: InkStroke) = families.getValue(key(ink))
}
