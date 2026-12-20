package com.mathboard.nativeapp.canvas

import android.view.MotionEvent
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_HEIGHT
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_WIDTH
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.model.ToolType
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal class CanvasViewportController(
    private val board: MathBoardCanvasView,
    private val document: () -> NotebookDoc
) {
    // Viewport transform: screen = world * zoom + offset
    var zoom: Float = 1.0f
        private set
    var offsetX: Float = 0f
        private set
    var offsetY: Float = 0f
        private set
    private var viewportAnimator: android.animation.ValueAnimator? = null
    var hasFittedOnce: Boolean = false
    var isPanning: Boolean = false
    var isPinching: Boolean = false
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var lastPinchDist: Float = 0f
    private var lastPinchMidX: Float = 0f
    private var lastPinchMidY: Float = 0f
    var referenceInset = 0f
        private set
    private var panOriginY = 0f
    private var pullStartX = 0f
    private var pullStartY = 0f
    private var pullLimit: Float? = null
    private var pullPercent = 0

    fun cancelViewportAnimation() {
        viewportAnimator?.cancel()
        viewportAnimator = null
    }

    fun animateViewport(scale: Float, x: Float, y: Float, animate: Boolean) {
        cancelViewportAnimation()
        val z0 = zoom
        val x0 = offsetX
        val y0 = offsetY
        hasFittedOnce = true
        fun render(t: Float) {
            zoom = z0 + (scale - z0) * t
            offsetX = x0 + (x - x0) * t
            offsetY = y0 + (y - y0) * t
            board.listener?.onZoomChanged((zoom * 100f).toInt())
            board.invalidate()
        }
        if (!animate) return render(1f)
        viewportAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 160L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { render(it.animatedFraction) }
            start()
        }
    }

    private fun userViewportGesture() {
        cancelViewportAnimation()
        board.onUserViewportGesture?.invoke()
    }
    fun reserveReference(px:Float) {
        if (px == referenceInset) return
        offsetX += (px-referenceInset)/2f
        referenceInset=px
        board.onViewportChanged?.invoke()
        board.invalidate()
    }

    fun fitPageToView() {
        cancelViewportAnimation()
        if (board.width <= 0 || board.height <= 0) return
        val marginX = board.width * 0.06f
        val marginY = board.height * 0.13f
        val availW = (board.width - referenceInset - marginX * 2f).coerceAtLeast(200f)
        val availH = (board.height - marginY * 2f).coerceAtLeast(200f)
        zoom = min(availW / A4_WIDTH, availH / A4_HEIGHT).coerceIn(0.35f, 2.5f)
        offsetX = (board.width + referenceInset - A4_WIDTH * zoom) / 2f
        offsetY = (board.height - A4_HEIGHT * zoom) / 2f
        hasFittedOnce = true
        board.onViewportChanged?.invoke()
        board.listener?.onZoomChanged((zoom * 100f).toInt())
        board.invalidate()
    }

    fun resetZoom() { userViewportGesture(); fitPageToView() }

    fun stopPull() {
        pullLimit?.let { if (offsetY < it) { offsetY = it; board.onViewportChanged?.invoke() } }
        pullLimit = null
        if (pullPercent > 0) {
            pullPercent = 0
            board.listener?.onPagePull(0)
            board.invalidate()
        }
    }

    fun handleSingleFingerPan(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPanning = true
                lastTouchX = event.x
                lastTouchY = event.y
                if (event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER &&
                    document().mode == CanvasMode.A4_PAGED && document().design.pullToAdd &&
                    board.panePage == null && document().activePageIndex == document().pages.lastIndex) {
                    panOriginY = offsetY
                    pullStartX = event.x
                    pullStartY = event.y
                    // Consume the remaining scroll distance before counting overscroll.
                    pullLimit = min(offsetY, board.height * .87f - A4_HEIGHT * zoom)
                }
            }
            MotionEvent.ACTION_MOVE -> if (isPanning) {
                if (event.x == lastTouchX && event.y == lastTouchY) return
                userViewportGesture()
                offsetX += event.x - lastTouchX
                val limit = pullLimit
                if (limit == null) offsetY += event.y - lastTouchY
                else {
                    val dy = pullStartY - event.y
                    val raw = panOriginY - dy
                    val excess = (limit - raw).coerceAtLeast(0f)
                    val dp = board.resources.displayMetrics.density
                    offsetY = max(raw, limit) - min(excess * .32f, 52f * dp)
                    val vertical = dy > kotlin.math.abs(event.x - pullStartX) * 1.25f
                    val progress = if (vertical && excess >= 12f * dp)
                        (excess * 100 / (96f * dp)).toInt().coerceAtMost(100) else 0
                    if (progress != pullPercent) {
                        pullPercent = progress
                        board.listener?.onPagePull(progress)
                    }
                }
                lastTouchX = event.x
                lastTouchY = event.y
                board.onViewportChanged?.invoke()
                board.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val add = isPanning && event.actionMasked == MotionEvent.ACTION_UP &&
                    pullLimit != null && pullPercent == 100
                isPanning = false
                stopPull()
                board.invalidate()
                if (add) board.listener?.onPullReleased()
            }
        }
    }

    fun handleTwoFingerGesture(event: MotionEvent) {
        val x0 = event.getX(0); val y0 = event.getY(0)
        val x1 = event.getX(1); val y1 = event.getY(1)
        val dist = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(10f)
        val midX = (x0 + x1) / 2f; val midY = (y0 + y1) / 2f

        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> {
                userViewportGesture()
                isPinching = true; lastPinchDist = dist; lastPinchMidX = midX; lastPinchMidY = midY
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isPinching) {
                    isPinching = true; lastPinchDist = dist; lastPinchMidX = midX; lastPinchMidY = midY; return
                }
                val factor = (dist / lastPinchDist).coerceIn(0.85f, 1.18f)
                val newZoom = (zoom * factor).coerceIn(0.25f, 5.0f)
                val actualFactor = newZoom / zoom
                offsetX = midX - (midX - offsetX) * actualFactor + (midX - lastPinchMidX)
                offsetY = midY - (midY - offsetY) * actualFactor + (midY - lastPinchMidY)
                userViewportGesture()
                zoom = newZoom
                board.onViewportChanged?.invoke()
                lastPinchDist = dist; lastPinchMidX = midX; lastPinchMidY = midY
                board.listener?.onZoomChanged((zoom * 100f).toInt())
                board.invalidate()
            }
            // Consume the remaining finger through UP, especially with text and eraser selected.
            MotionEvent.ACTION_POINTER_UP -> isPinching = true
            MotionEvent.ACTION_CANCEL -> isPinching = false
        }
    }

    fun screenToWorld(sx: Float, sy: Float, pressure: Float, tilt: Float): StrokePoint {
        val p = if (board.activeTool == ToolType.PEN) 0.5f + (pressure - 0.5f) * board.penPressureSensitivity else pressure
        return StrokePoint((sx - offsetX) / zoom, (sy - offsetY) / zoom, p.coerceIn(0.08f, 1f),
            if (board.activeTool == ToolType.PENCIL && !board.pencilTiltShading) 0f else tilt)
    }
}
