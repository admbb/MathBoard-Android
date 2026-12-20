package com.mathboard.nativeapp.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderNode
import com.mathboard.nativeapp.model.*

/** World-space display lists belong to a pane. Native meshes are shared. */
class StaticPageCache {
    private val slots = LinkedHashMap<String, PageSlot>(4, .75f, true)
    private var active: PageSlot? = null
    var recordings = 0
        private set
    val size get() = slots.size
    val layerCount get() = active?.layerCount ?: 0
    val needsCompaction get() = active?.needsCompaction == true

    private fun slot(id: String): PageSlot {
        val current = active
        if (current != null && current.pageId == id) return current
        val next = slots.getOrPut(id) { PageSlot(id) }
        if (slots.size > 3) slots.remove(slots.keys.first())?.release()
        active = next
        return next
    }

    private fun find(id: String) = if (active?.pageId == id) active else slots.values.firstOrNull { it.pageId == id }
    fun takeMiss(): Boolean {
        val entry = active ?: return false
        if (!entry.missed) return false
        entry.missed = false
        return true
    }
    fun backgroundFor(page: NotePage): Bitmap? = find(page.id)?.backgroundFor(page)

    fun dirty() = dirtyAll()
    fun dirty(pageId: String) { find(pageId)?.dirty() }
    fun dirtyAll() = slots.values.forEach { it.dirty() }
    fun appended(page: NotePage) { find(page.id)?.appended(page) }
    fun invalidateProvisional(pageId: String): Boolean {
        val entry = find(pageId) ?: return false
        if (!entry.provisional) return false
        entry.provisional = false
        entry.upgrade()
        return true
    }
    fun clearAll() {
        slots.values.forEach { it.release() }
        slots.clear()
        active = null
    }
    fun release() = clearAll()

    // Keep recording decisions independent of Android's hardware canvas for JVM tests.
    fun recordIfNeeded(current: NotePage, doc: NotebookDoc, pdf: Bitmap?,
                                hasList: Boolean, deferred: Int, record: (() -> Unit) -> Unit) {
        val entry = slot(current.id)
        if (entry.recordIfNeeded(current, doc, pdf, hasList, deferred, record)) recordings++
    }

    fun draw(target: Canvas, current: NotePage, doc: NotebookDoc, pdf: Bitmap?, render: (Canvas) -> Unit, deferred: Int = 0) {
        if (!target.isHardwareAccelerated) {
            render(target)
            return
        }
        val entry = slot(current.id)
        val node = entry.node ?: RenderNode("page_static_layer").apply {
            setPosition(0, 0, MathBoardCanvasView.A4_WIDTH.toInt(), MathBoardCanvasView.A4_HEIGHT.toInt())
            setClipToBounds(false)
        }.also { entry.node = it }
        recordIfNeeded(current, doc, pdf, node.hasDisplayList(), deferred) { miss ->
            val recording = node.beginRecording()
            try { JetpackInkMeshCache.record(miss) { render(recording) } }
            finally { node.endRecording() }
        }
        target.drawRenderNode(node)
        entry.drawTail(target, current, deferred)
    }

    private class PageSlot(val pageId: String) {
        var node: RenderNode? = null
        var provisional = false
        var missed = false
        private var upgrading = false
        private val onMiss: () -> Unit = { provisional = true; missed = !upgrading }
        private var page: NotePage? = null
        private var theme: PaperTheme? = null
        private var style: PaperStyle? = null
        private var mode: CanvasMode? = null
        private var background: Bitmap? = null
        private var pdfName: String? = null
        private var pdfIndex = -1
        private var artwork: String? = null
        private var generation = 0

        fun backgroundFor(current: NotePage): Bitmap? {
            if (current !== page || current.pdfFileName != pdfName ||
                current.pdfPageIndex != pdfIndex || current.artwork != artwork) return null
            return background?.takeUnless { it.isRecycled || it.generationId != generation }
        }

        private var revision = 0L
        private var recorded = -1L
        // Seal small groups instead of periodically re-recording the PDF, cards and entire page.
        // A partial group uses one node per new stroke so a lift never replays the whole tail.
        private val groups = ArrayList<RenderNode>()
        private val recent = ArrayList<RenderNode>(InkBatches.SIZE)
        private var baked = 0
        private var expected = 0

        val needsCompaction get() = expected - baked >= InkBatches.IDLE_LIMIT
        val layerCount get() = 1 + groups.size + recent.size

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

        fun dirty() { revision++; upgrading = false }
        // Non-cacheable strokes (oversized or malformed) must not trigger an endless retry.
        fun upgrade() { revision++; upgrading = true }
        fun release() {
            releaseInk()
            node?.discardDisplayList()
            page = null
            background = null
            dirty()
        }

        fun recordIfNeeded(current: NotePage, doc: NotebookDoc, pdf: Bitmap?, hasList: Boolean,
                           deferred: Int, record: (() -> Unit) -> Unit): Boolean {
            val id = if (pdf == null || pdf.isRecycled) 0 else pdf.generationId
            if (!hasList || (deferred == 0 && InkBatches.mustCompact(expected - baked)) || expected != current.strokes.size || recorded != revision || page !== current ||
                theme != doc.paperTheme || mode != doc.mode || style != current.paperStyle ||
                pdfName != current.pdfFileName || pdfIndex != current.pdfPageIndex || artwork != current.artwork ||
                background !== pdf || id != generation) {
                recorded = -1
                provisional = false
                missed = false
                record(onMiss)
                upgrading = false
                releaseInk()
                baked = current.strokes.size
                expected = baked
                page = current
                theme = doc.paperTheme
                style = current.paperStyle
                mode = doc.mode
                pdfName = current.pdfFileName
                pdfIndex = current.pdfPageIndex
                artwork = current.artwork
                background = pdf
                generation = id
                recorded = revision
                return true
            }
            return false
        }

        fun drawTail(target: Canvas, current: NotePage, deferred: Int) {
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
                setPosition(0, 0, MathBoardCanvasView.A4_WIDTH.toInt(), MathBoardCanvasView.A4_HEIGHT.toInt())
                setClipToBounds(false)
            })
            val layer = layers[slot]
            if (!layer.hasDisplayList()) {
                val c = layer.beginRecording()
                try {
                    if (mode == CanvasMode.A4_PAGED)
                        c.clipRect(0f, 0f, MathBoardCanvasView.A4_WIDTH, MathBoardCanvasView.A4_HEIGHT)
                    JetpackInkMeshCache.record(onMiss) {
                        for (i in start until end) {
                            val stroke = current.strokes[i]
                            if (!stroke.isDeleted) MathBoardCanvasView.drawSingleStroke(c, stroke, null)
                        }
                    }
                } finally { layer.endRecording() }
            }
            target.drawRenderNode(layer)
        }
    }
}

object InkBatches {
    const val SIZE = 16
    // Prefer a quiet interval in the last four groups. Even without one, never
    // replay 32 sealed groups plus another unbounded tail.
    const val IDLE_LIMIT = 28 * SIZE
    fun mustCompact(count: Int) = count >= 32 * SIZE
    fun full(count: Int) = count / SIZE
}
