package com.mathboard.nativeapp.canvas

import android.graphics.Matrix
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.strokes.Stroke
import com.mathboard.nativeapp.model.InkStroke

/** Shared by writable panes. Only the host view receives Android touch events. */
class JetpackInkLayer(private val host: FrameLayout) {
    private val wet = InProgressStrokesView(host.context)
    private val origin = IntArray(2)
    private val board = IntArray(2)
    private var active: InProgressStrokeId? = null
    private var pointer = -1
    private var closed = false
    private data class Pending(val view: MathBoardCanvasView, val ink: InkStroke, val signature: Int, val owner: InkMeshStore? = view.meshes)
    private val pending = linkedMapOf<InProgressStrokeId, Pending>()
    private val timeout = Runnable {
        if (active == null && pending.isNotEmpty()) fail(IllegalStateException("Ink handoff timed out"))
    }

    init {
        wet.textureBitmapStore = JetpackInkTextureStore
        wet.isClickable = false
        wet.isFocusable = false
        wet.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        wet.addFinishedStrokesListener(object : InProgressStrokesFinishedListener {
            override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
                guarded {
                    val ids = strokes.keys.toSet()
                    var target: MathBoardCanvasView? = null
                    for ((id, mesh) in strokes) {
                        val p = pending.remove(id) ?: continue
                        if (strokeSignature(p.ink) == p.signature && mesh.inputs.size > 0) {
                            p.owner?.takeIf { it === p.view.meshes }?.let { owner ->
                                JetpackInkMeshCache.scoped(owner) { JetpackInkMeshCache.putFinished(p.ink, mesh) }
                            }
                        }
                        target = p.view
                        p.view.invalidate()
                    }
                    if (pending.isEmpty()) wet.removeCallbacks(timeout)
                    val view = target
                    fun retire() {
                        if (!closed) guarded { wet.removeFinishedStrokes(ids) }
                    }
                    if (view == null || !view.isAttachedToWindow) retire()
                    else if (view.isHardwareAccelerated) {
                        view.viewTreeObserver.registerFrameCommitCallback { wet.post { retire() } }
                    } else view.postOnAnimation { retire() }
                }
            }
        })
        host.addView(wet, FrameLayout.LayoutParams(-1, -1))
    }

    fun start(view: MathBoardCanvasView, event: MotionEvent, ink: InkStroke,
              x: Float, y: Float, zoom: Float, a4: Boolean): Boolean {
        if (closed || !JetpackInkMeshCache.enabled || !view.isHardwareAccelerated ||
            wet.width == 0 || wet.height == 0 || !JetpackInkBrushMapper.supports(ink.tool)) return false
        return guarded {
            view.getLocationInWindow(board)
            wet.getLocationInWindow(origin)
            val left = (board[0] - origin[0]).toFloat()
            val top = (board[1] - origin[1]).toFloat()
            wet.motionEventToViewTransform = Matrix().apply { setTranslate(left, top) }
            val inverse = Matrix().apply { setTranslate(-x, -y); postScale(1f / zoom, 1f / zoom) }
            // maskPath is the excluded area in view pixels, including the other pane.
            wet.maskPath = Path().apply {
                fillType = Path.FillType.EVEN_ODD
                addRect(0f, 0f, wet.width.toFloat(), wet.height.toFloat(), Path.Direction.CW)
                val l = if (a4) maxOf(0f, x) else 0f
                val t = if (a4) maxOf(0f, y) else 0f
                val r = if (a4) minOf(view.width.toFloat(), x + zoom * MathBoardCanvasView.A4_WIDTH) else view.width.toFloat()
                val b = if (a4) minOf(view.height.toFloat(), y + zoom * MathBoardCanvasView.A4_HEIGHT) else view.height.toFloat()
                if (r > l && b > t) addRect(left + l, top + t, left + r, top + b, Path.Direction.CW)
            }
            pointer = event.getPointerId(0)
            active = wet.startStroke(event, pointer, JetpackInkBrushMapper.brush(ink, zoom), inverse)
        }
    }

    fun move(event: MotionEvent, prediction: MotionEvent?): Boolean {
        val id = active ?: return false
        return guarded { wet.addToStroke(event, pointer, id, prediction) }
    }

    fun finish(view: MathBoardCanvasView, event: MotionEvent, ink: InkStroke) {
        val id = active ?: return
        active = null
        guarded {
            pending[id] = Pending(view, ink, strokeSignature(ink))
            wet.removeCallbacks(timeout)
            wet.postDelayed(timeout, 3000L)
            wet.finishStroke(event, pointer, id)
        }
    }

    fun awaiting(view: MathBoardCanvasView, ink: InkStroke): Boolean =
        pending.isNotEmpty() && pending.values.any { it.view === view && it.ink === ink }

    fun cancel(event: MotionEvent? = null) {
        val id = active ?: return
        active = null
        guarded { wet.cancelStroke(id, event) }
        if (pending.isNotEmpty()) { wet.removeCallbacks(timeout); wet.postDelayed(timeout, 3000L) }
    }

    private inline fun guarded(action: () -> Unit): Boolean {
        if (closed) return false
        return try { action(); true }
        catch (e: RuntimeException) { fail(e) }
        catch (e: LinkageError) { fail(e) }
    }

    private fun fail(error: Throwable): Boolean {
        release()
        return JetpackInkMeshCache.disable(error)
    }

    fun release() {
        if (closed) return
        closed = true
        wet.removeCallbacks(timeout)
        pending.values.forEach { it.view.invalidatePageContent() }
        pending.clear()
        active = null
        wet.visibility = View.INVISIBLE
        runCatching { wet.clearFinishedStrokesListeners(); wet.cancelUnfinishedStrokes() }
        runCatching { host.removeView(wet) }
    }
}
