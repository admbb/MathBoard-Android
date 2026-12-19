package com.mathboard.nativeapp.canvas

import android.graphics.Paint
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.VideoCard
import kotlin.math.max

internal enum class CardKind { FORMULA, TEXT, VIDEO, GRAPH, GEOGEBRA, IMAGE }
internal data class CardHit(val kind: CardKind, val id: String, val video: VideoCard? = null)

internal object CardHitTester {
    /** Preserves the canvas hit priority and the topmost item within each category. */
    fun hit(page: NotePage, x: Float, y: Float, paint: Paint): CardHit? {
        page.formulas.lastOrNull { f ->
            paint.textSize = f.fontSize
            val (w, h) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, paint)
            x in f.x..(f.x + w + 44f) && y in f.y..(f.y + h + 30f)
        }?.let { return CardHit(CardKind.FORMULA, it.id) }
        page.texts.lastOrNull { t ->
            val lines = t.text.split("\n")
            val w = max(120f, (lines.maxOfOrNull { it.length } ?: 6) * t.fontSize * .65f)
            val h = max(44f, lines.size * t.fontSize * 1.35f)
            x in (t.x - 10f)..(t.x + w + 16f) && y in (t.y - 8f)..(t.y + h + 12f)
        }?.let { return CardHit(CardKind.TEXT, it.id) }
        page.videos.lastOrNull { x in it.x..(it.x + it.width) && y in it.y..(it.y + it.height) }
            ?.let { return CardHit(CardKind.VIDEO, it.id, it) }
        page.graphs.lastOrNull { x in it.x..(it.x + it.width) && y in it.y..(it.y + it.height) }
            ?.let { return CardHit(CardKind.GRAPH, it.id) }
        page.geogebras.lastOrNull { x in it.x..(it.x + it.width) && y in it.y..(it.y + it.height) }
            ?.let { return CardHit(CardKind.GEOGEBRA, it.id) }
        page.images.lastOrNull { x in it.x..(it.x + it.width) && y in it.y..(it.y + it.height) }
            ?.let { return CardHit(CardKind.IMAGE, it.id) }
        return null
    }
}
