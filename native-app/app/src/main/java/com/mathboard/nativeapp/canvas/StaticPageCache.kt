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
    // Seal small groups instead of periodically re-recording the PDF, cards and entire page.
    // A partial group uses one node per new stroke so a lift never replays the whole tail.
    private val groups = ArrayList<RenderNode>()
    private val recent = ArrayList<RenderNode>(InkBatches.SIZE)
    private var baked = 0
    private var expected = 0

    val needsCompaction get() = expected - baked >= InkBatches.IDLE_LIMIT
    internal val layerCount get() = 1 + groups.size + recent.size

    fun appended(current: NotePage) {
        if (page !== current || recorded != revision || current.strokes.size != expected + 1) dirty()
        else expected++
    }

    private fun releaseRecent() {
        for (i in recent.indices) recent[i].discardDisplayList()
        recent.clear()
    }

    private fun releaseInk() {
        releaseRecent()
        for (i in groups.indices) groups[i].discardDisplayList()
        groups.clear()
    }

    fun dirty() { revision++ }
    fun release() {
        JetpackInkMeshCache.clear()
        releaseInk()
        node.discardDisplayList()
        page = null
        background = null
        dirty()
    }

    fun draw(target: Canvas, current: NotePage, doc: NotebookDoc, pdf: Bitmap?, render: (Canvas) -> Unit, deferred: Int = 0) {
        if (!target.isHardwareAccelerated) {
            render(target)
            return
        }
        val id = if (pdf == null || pdf.isRecycled) 0 else pdf.generationId
        if (!node.hasDisplayList() || (deferred == 0 && InkBatches.mustCompact(expected - baked)) || expected != current.strokes.size || recorded != revision || page !== current ||
            theme != doc.paperTheme || mode != doc.mode || style != current.paperStyle ||
            background !== pdf || id != generation) {
            recorded = -1
            val recording = node.beginRecording()
            try { render(recording) } finally { node.endRecording() }
            releaseInk()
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
        val count = (expected - baked - deferred).coerceAtLeast(0)
        val full = InkBatches.full(count)
        if (full > groups.size) releaseRecent()
        for (i in 0 until full) {
            val start = baked + i * InkBatches.SIZE
            drawInk(target, current, groups, i, start, start + InkBatches.SIZE)
        }
        val tailStart = baked + full * InkBatches.SIZE
        for (i in tailStart until baked + count) {
            drawInk(target, current, recent, i - tailStart, i, i + 1)
        }
    }

    private fun drawInk(target: Canvas, current: NotePage, layers: ArrayList<RenderNode>,
                        slot: Int, start: Int, end: Int) {
        if (slot == layers.size) layers.add(RenderNode("committed_ink").apply {
            setPosition(0, 0, 1260, 1780)
            setClipToBounds(false)
        })
        val layer = layers[slot]
        if (!layer.hasDisplayList()) {
            val c = layer.beginRecording()
            try {
                if (mode == CanvasMode.A4_PAGED)
                    c.clipRect(0f, 0f, MathBoardCanvasView.A4_WIDTH, MathBoardCanvasView.A4_HEIGHT)
                for (i in start until end) {
                    val stroke = current.strokes[i]
                    if (!stroke.isDeleted) MathBoardCanvasView.drawSingleStroke(c, stroke, null)
                }
            } finally { layer.endRecording() }
        }
        target.drawRenderNode(layer)
    }
}

internal object InkBatches {
    const val SIZE = 16
    // Prefer a quiet interval in the last four groups. Even without one, never
    // replay 32 sealed groups plus another unbounded tail.
    const val IDLE_LIMIT = 28 * SIZE
    fun mustCompact(count: Int) = count >= 32 * SIZE
    fun full(count: Int) = count / SIZE
}
