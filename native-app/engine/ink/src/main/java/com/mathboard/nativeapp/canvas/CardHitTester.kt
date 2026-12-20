package com.mathboard.nativeapp.canvas

import android.graphics.Paint
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.VideoCard
import kotlin.math.max

enum class CardKind { FORMULA, TEXT, VIDEO, GRAPH, GEOGEBRA, IMAGE }
data class CardHit(val kind: CardKind, val id: String, val video: VideoCard? = null)

object CardHitTester {
    fun containsText(t:com.mathboard.nativeapp.model.TextCard,x:Float,y:Float,size:Pair<Float,Float>):Boolean =
        x in t.x..t.x+size.first && y in t.y..t.y+size.second

    /** Preserves the canvas hit priority and the topmost item within each category. */
    fun hit(page: NotePage, x: Float, y: Float, paint: Paint): CardHit? {
        page.texts.lastOrNull { t ->
            !t.isDeleted && containsText(t,x,y,RichNoteCardRenderer.measureCard(t,paint))
        }?.let { return CardHit(CardKind.TEXT, it.id) }
        page.formulas.lastOrNull { f ->
            paint.textSize = f.fontSize
            val (w, h) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, paint)
            x in f.x..(f.x + w + 44f) && y in f.y..(f.y + h + 30f)
        }?.let { return CardHit(CardKind.FORMULA, it.id) }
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
