package com.mathboard.nativeapp.canvas

import android.graphics.Canvas
import android.graphics.Paint
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.TextCard

/** Instrumentation probes stay out of the release API. */
object InkDebugChecks {
    fun measureCard(card: TextCard, paint: Paint) = RichNoteCardRenderer.measureCard(card, paint)

    fun drawCard(canvas: Canvas, card: TextCard, theme: PaperTheme, paint: Paint) =
        RichNoteCardRenderer.drawCard(canvas, card, theme, paint)

    fun hasMeshes(board: MathBoardCanvasView, page: NotePage): Boolean {
        val owner = board.meshes ?: return false
        return JetpackInkMeshCache.scoped(owner) {
            page.strokes.all { JetpackInkMeshCache.existing(it) != null }
        }
    }
}
