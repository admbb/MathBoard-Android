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
    fun dirty() { revision++ }
    fun release() {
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
        if (!node.hasDisplayList() || recorded != revision || page !== current ||
            theme != doc.paperTheme || mode != doc.mode || style != current.paperStyle ||
            background !== pdf || id != generation) {
            recorded = -1
            val recording = node.beginRecording()
            try { render(recording) } finally { node.endRecording() }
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
    }
}
