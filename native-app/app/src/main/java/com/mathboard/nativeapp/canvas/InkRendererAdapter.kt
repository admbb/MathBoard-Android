package com.mathboard.nativeapp.canvas

import android.graphics.*
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import com.mathboard.nativeapp.model.*

internal interface InkRendererAdapter {
    fun update(view: MathBoardCanvasView, stroke: InkStroke, predicted: StrokePoint?, x: Float, y: Float, zoom: Float, a4: Boolean): Boolean
    fun clear()
    fun release()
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
        val stroke: InkStroke, val first: Int, val predicted: StrokePoint?,
        val left: Int, val top: Int, val width: Int, val height: Int,
        val x: Float, val y: Float, val zoom: Float, val a4: Boolean
    )
    private val renderer = CanvasFrontBufferedRenderer(surface, object : CanvasFrontBufferedRenderer.Callback<Delta> {
        // The callback thread owns this list. Neither predicted points nor UI-thread mutable lists are retained.
        private var ink: InkStroke? = null
        override fun onDrawFrontBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: Delta) {
            val stroke = param.stroke
            if (param.first == 0) ink = stroke.copy(points = mutableListOf())
            val current = ink ?: return
            if (current.id != stroke.id || current.points.size != param.first) return
            current.points.addAll(stroke.points)
            // Remove the previous prediction without ever baking it into the committed stroke.
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val saved = canvas.save()
            try {
                canvas.translate(param.left.toFloat(), param.top.toFloat())
                canvas.clipRect(0, 0, param.width, param.height)
                canvas.translate(param.x, param.y)
                canvas.scale(param.zoom, param.zoom)
                if (param.a4) canvas.clipRect(0f, 0f, MathBoardCanvasView.A4_WIDTH, MathBoardCanvasView.A4_HEIGHT)
                MathBoardCanvasView.drawSingleStroke(canvas, current, param.predicted)
            } finally { canvas.restoreToCount(saved) }
        }
        override fun onDrawMultiBufferedLayer(canvas: Canvas, bufferWidth: Int, bufferHeight: Int, params: Collection<Delta>) {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        }
    })
    init { host.addView(surface, FrameLayout.LayoutParams(-1, -1)) }

    private var id: String? = null
    private var sent = 0
    override fun update(view: MathBoardCanvasView, stroke: InkStroke, predicted: StrokePoint?,
                        x: Float, y: Float, zoom: Float, a4: Boolean): Boolean {
        if (!view.isHardwareAccelerated || !surface.holder.surface.isValid || !renderer.isValid()) return false
        if (stroke.id != id || sent > stroke.points.size) { clear(); id = stroke.id }
        view.getLocationInWindow(position)
        surface.getLocationInWindow(origin)
        val end = stroke.points.size
        val delta = stroke.copy(points = stroke.points.subList(sent, end).toMutableList())
        renderer.renderFrontBufferedLayer(Delta(delta, sent, predicted, position[0]-origin[0], position[1]-origin[1],
            view.width, view.height, x, y, zoom, a4))
        sent = end
        return true
    }

    override fun clear() {
        if (id != null) renderer.cancel()
        sent = 0
        id = null
    }
    override fun release() {
        clear()
        renderer.release(true)
        (surface.parent as? FrameLayout)?.removeView(surface)
    }
}
