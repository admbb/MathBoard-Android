package com.mathboard.nativeapp.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderNode
import com.mathboard.nativeapp.model.*

/** One world-space display list per pane. Never record transient ink or audience UI. */
internal class StaticPageCache {
    private val node = RenderNode("page_static_layer").apply {
        setPosition(0, 0, 1260, 1780)
        setClipToBounds(false)
    }
    private var page: NotePage? = null
    private var theme: PaperTheme? = null
    private var style: PaperStyle? = null
    private var mode: CanvasMode? = null
    private var background: Bitmap? = null
    private var generation = 0
    private var revision = 0L
    private var recorded = -1L
    internal var recordings = 0
        private set
    // Recent ink is above all page content. Keep a bounded set of small display lists
    // so lifting the pen need not re-record every old stroke, image and formula.
    private val recent = ArrayList<RenderNode>(64)
    private var baked = 0
    private var expected = 0

    fun appended(current: NotePage) {
        if (page !== current || recorded != revision || current.strokes.size != expected + 1 ||
            expected - baked >= 64) dirty()
        else expected++
    }

    private fun releaseRecent() {
        for (i in recent.indices) recent[i].discardDisplayList()
        recent.clear()
    }

    fun dirty() { revision++ }
    fun release() {
        releaseRecent()
        node.discardDisplayList()
        page = null
        background = null
        dirty()
    }

    fun draw(target: Canvas, current: NotePage, doc: NotebookDoc, pdf: Bitmap?, render: (Canvas) -> Unit) {
        if (!target.isHardwareAccelerated) {
            render(target)
            return
        }
        val id = if (pdf == null || pdf.isRecycled) 0 else pdf.generationId
        if (!node.hasDisplayList() || expected != current.strokes.size || recorded != revision || page !== current ||
            theme != doc.paperTheme || mode != doc.mode || style != current.paperStyle ||
            background !== pdf || id != generation) {
            recorded = -1
            val recording = node.beginRecording()
            try { render(recording) } finally { node.endRecording() }
            releaseRecent()
            baked = current.strokes.size
            expected = baked
            page = current
            theme = doc.paperTheme
            style = current.paperStyle
            mode = doc.mode
            background = pdf
            generation = id
            recorded = revision
            recordings++
        }
        target.drawRenderNode(node)
        for (index in baked until expected) {
            val slot = index - baked
            if (slot == recent.size) recent.add(RenderNode("committed_ink").apply {
                setPosition(0,0,1260,1780)
                setClipToBounds(false)
            })
            val layer = recent[slot]
            if (!layer.hasDisplayList()) {
                val c = layer.beginRecording()
                try {
                    if (doc.mode == CanvasMode.A4_PAGED)
                        c.clipRect(0f,0f,MathBoardCanvasView.A4_WIDTH,MathBoardCanvasView.A4_HEIGHT)
                    MathBoardCanvasView.drawSingleStroke(c,current.strokes[index],null)
                } finally { layer.endRecording() }
            }
            target.drawRenderNode(layer)
        }
    }
}
