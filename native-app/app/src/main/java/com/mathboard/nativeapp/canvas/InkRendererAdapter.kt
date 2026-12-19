package com.mathboard.nativeapp.canvas

import android.graphics.*
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import com.mathboard.nativeapp.model.*

internal interface InkRendererAdapter {
    fun update(view: MathBoardCanvasView, stroke: InkStroke, x: Float, y: Float, zoom: Float, a4: Boolean): Boolean
    fun finish(view: View)
    fun clear()
    fun release()
}

// Carry the previous endpoint across batches without retaining the live list.
internal fun frontSegment(stroke: InkStroke, sent: Int): InkStroke {
    // StrokePoint is immutable. Snapshot just the list, without subList and toArray copies.
    val start = (sent - 1).coerceAtLeast(0)
    val end = stroke.points.size
    val points = ArrayList<StrokePoint>(end - start)
    for (i in start until end) points.add(stroke.points[i])
    return stroke.copy(points = points)
}

/** One transparent surface for the whole workspace. The committed page always belongs to the View. */
internal class FrontInk(host: FrameLayout) : InkRendererAdapter {
    private val surface = SurfaceView(host.context).apply {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        isClickable = false
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val position = IntArray(2)
    private val origin = IntArray(2)
    private data class Delta(
        val stroke: InkStroke, val first: Int,
        val left: Int, val top: Int, val width: Int, val height: Int,
        val x: Float, val y: Float, val zoom: Float, val a4: Boolean
    )
    private val renderer = CanvasFrontBufferedRenderer(surface, object : CanvasFrontBufferedRenderer.Callback<Delta> {
        override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: Delta) {
            // The front buffer retains prior segments. Only clear when starting a new stroke.
            if (param.first == 0) canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val saved = canvas.save()
            try {
                canvas.translate(param.left.toFloat(), param.top.toFloat())
                canvas.clipRect(0, 0, param.width, param.height)
                canvas.translate(param.x, param.y)
                canvas.scale(param.zoom, param.zoom)
                if (param.a4) canvas.clipRect(0f, 0f, MathBoardCanvasView.A4_WIDTH, MathBoardCanvasView.A4_HEIGHT)
                MathBoardCanvasView.drawSingleStroke(canvas, param.stroke, null, param.first)
            } finally { canvas.restoreToCount(saved) }
        }
        override fun onDrawMultiBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, params: Collection<Delta>) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }
    })
    init { host.addView(surface, FrameLayout.LayoutParams(-1, -1)) }

    private var id: String? = null
    private var sent = 0
    private var disabled = false
    override fun update(view: MathBoardCanvasView, stroke: InkStroke,
                        x: Float, y: Float, zoom: Float, a4: Boolean): Boolean {
        if (disabled) return false
        return try {
            submit(view, stroke, x, y, zoom, a4)
        } catch (failure: RuntimeException) {
            disabled = true
            android.util.Log.w("MathBoardInk", "Using canvas until the next surface", failure)
            clear()
            surface.visibility = View.INVISIBLE
            false
        }
    }

    private fun submit(view: MathBoardCanvasView, stroke: InkStroke,
                       x: Float, y: Float, zoom: Float, a4: Boolean): Boolean {
        if (!view.isHardwareAccelerated || !surface.holder.surface.isValid || !renderer.isValid()) return false
        if (stroke.id != id || sent > stroke.points.size) {
            clear()
            if (disabled) return false
            id = stroke.id
        }
        if (sent == 0) {
            view.getLocationInWindow(position)
            surface.getLocationInWindow(origin)
        }
        val end = stroke.points.size
        if (end == sent) return true
        val delta = frontSegment(stroke, sent)
        renderer.renderFrontBufferedLayer(Delta(delta, sent, position[0]-origin[0], position[1]-origin[1],
            view.width, view.height, x, y, zoom, a4))
        sent = end
        return true
    }

    override fun finish(view: View) {
        val completed = id ?: return
        if (!view.isAttachedToWindow || !view.isHardwareAccelerated) return clear()
        // Keep ink visible until the regular canvas submits the committed frame.
        view.viewTreeObserver.registerFrameCommitCallback {
            view.post { if (id == completed) clear() }
        }
    }

    override fun clear() {
        val cancel = id != null
        sent = 0
        id = null
        if (cancel) try {
            if (renderer.isValid()) renderer.cancel()
        } catch (failure: RuntimeException) {
            disabled = true
            surface.visibility = View.INVISIBLE
            android.util.Log.w("MathBoardInk", "Front surface unavailable", failure)
        }
    }
    override fun release() {
        clear()
        renderer.release(true)
        (surface.parent as? FrameLayout)?.removeView(surface)
    }
}
