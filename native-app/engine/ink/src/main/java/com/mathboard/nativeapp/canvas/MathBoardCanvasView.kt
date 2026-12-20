package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.snapshotPage
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.Base64
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor
import com.mathboard.nativeapp.ink.PalmRejectionController
import com.mathboard.nativeapp.ink.SmartShapeRecognizer
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.rust.RustMathCore
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.FormulaCard
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.model.ImageCard
import com.mathboard.nativeapp.model.GeoGebraCard
import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.model.TextCard
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.isHandwriting
import com.mathboard.nativeapp.model.isGeometry
import com.mathboard.nativeapp.model.canFill
import com.mathboard.nativeapp.model.VideoCard
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-Featured 100% Pure Native Hardware-Accelerated MathBoard Canvas View (SM-X620).
 * Zero WebView, zero SurfaceView black-screen issues.
 */
class MathBoardCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onCanvasContact() {}
        fun onPagePull(percent: Int) {}
        fun onPullReleased() {}
        fun onDocumentMutated()
        fun onStrokeAppended() = onDocumentMutated()
        fun onZoomChanged(zoomPercent: Int)
        fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean)
        fun onSelectionChanged(hasSelection: Boolean)
        fun onRequestTextInsert(worldX: Float, worldY: Float)
        fun onVideoCardTapped(video: VideoCard)
        fun onFormulaDoubleTapped(card: FormulaCard) {}
        fun onTextDoubleTapped(card: TextCard) {}
        fun onGeoGebraCardTapped(card: GeoGebraCard) {}
    }

    var listener: Listener? = null
    val palmRejection = PalmRejectionController()

    var lassoMode = LassoMode.FREE
    val currentZoom get() = zoom
    var activeTool: ToolType = ToolType.PEN
    var activeColor: Int = Color.parseColor("#111827")
    var activeWidth: Float = 3.2f
    var penNibStyle: PenNibStyle = PenNibStyle.FOUNTAIN
    var penPressureSensitivity: Float = 0.85f
    var pencilGrade: PencilGrade = PencilGrade.HB
    var pencilTiltShading: Boolean = true
    var highlighterAlpha: Int = 92
    var highlighterWidth: Float = 18f
    var eraserMode: EraserMode = EraserMode.STROKE
    var eraserRadius: Float = 26f
    var eraserHighlighterOnly: Boolean = false
    var laserMode: LaserMode = LaserMode.TRAIL
        set(value) {
            if (field != value) {
                laserTrail.clear()
                laserDown = false
                field = value
            }
        }
    var laserColor: Int = Color.parseColor("#EF4444")
    var laserDurationMs: Int = 1300
    var laserRadius = 15f
    var highlighterStraight = false
    var shapeDashed = false
    var shapeFilled = false
    var doubleArrow = false
    private var laserDown = false
    var autoStraightenLine: Boolean = true

    private data class LaserSample(val x: Float, val y: Float, val timeMs: Long, val breakBefore: Boolean)
    private val laserTrail = ArrayDeque<LaserSample>()
    private val laserHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val laserCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val laserDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var doc: NotebookDoc = NotebookDoc()
    private var pdfBgBitmap: Bitmap? = null

    private val predictor: MotionEventPredictor? = try {
        MotionEventPredictor.newInstance(this)
    } catch (_: Throwable) {
        null
    }

    // Viewport transform: screen = world * zoom + offset
    private var zoom: Float = 1.0f
    private var offsetX: Float = 0f
    private var offsetY: Float = 0f
    var onViewportChanged: (() -> Unit)? = null
    var onUserViewportGesture: (() -> Unit)? = null
    private var viewportAnimator: android.animation.ValueAnimator? = null

    fun <T> readViewport(block: (Float, Float, Float, Int, Int) -> T): T =
        block(zoom, offsetX, offsetY, width, height)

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
            listener?.onZoomChanged((zoom * 100f).toInt())
            invalidate()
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
        onUserViewportGesture?.invoke()
    }
    private var hasFittedOnce: Boolean = false

    // Active stroke / lasso / drag state
    val infiniteTape get() = doc.mode != CanvasMode.A4_PAGED
    val tape = StudyTape(this, ::viewPage) { change ->
        if (!readOnlyReferenceMode) {
            pushUndoSnapshot(viewPage())
            change()
            clearSelection()
            notifyHistoryAndSave()
        }
    }
    fun maskSelection() {
        selectionBounds?.let { tape.add(RectF(it).apply { inset(-8f,-8f) }) }
    }

    private val pageBoundary get() = if (doc.mode == CanvasMode.A4_PAGED) a4Boundary else null
    private fun onPaper(x: Float, y: Float) = pageBoundary?.contains(x, y) != false
    private var contactPage: NotePage? = null
    private var outsideDown = false
    private var strokeEndedAtEdge = false
    private val eraserCandidates = EraserCandidates()
    private val pipeline = StrokePipeline(::screenToWorld) {
        predictedPoint = null
        cancelHoldSnap()
    }
    private val inputRouter = InputRouter(palmRejection)
    private var stylusPen = false
    private var precision: PrecisionPass? = null
    private var eraserChanged = false
    var jetpackInk: JetpackInkLayer? = null
        set(value) {
            if (field !== value) endPreview()
            field = value
        }
    private var nativeWet = false
    private var predicting = false
    private fun recordPrediction(event: MotionEvent) {
        if (!predicting) return
        try {
            predictor?.record(event)
        } catch (failure: RuntimeException) {
            predicting = false
            predictedPoint = null
            android.util.Log.w("MathBoardInk", "Prediction stopped for this stroke", failure)
        }
    }
    private fun endPreview() {
        if (nativeWet) jetpackInk?.cancel()
        nativeWet = false
    }

    private fun strokeNeedsPrediction(tool: ToolType) = tool.isHandwriting &&
        !(tool == ToolType.HIGHLIGHTER && highlighterStraight)

    var roomSample: ((InkStroke,Boolean)->Unit)? = null
    var remoteInk: RemoteInkOverlay? = null
    private var activeStroke: InkStroke? = null
    private var activeStrokeSnapped: Boolean = false
    private var preSnapStroke: InkStroke? = null
    private var holdAnchorX: Float = 0f
    private var holdAnchorY: Float = 0f
    private var holdDeadline = 0L
    private fun cancelHoldSnap() {
        if (holdDeadline != 0L) removeCallbacks(holdSnapRunnable)
        holdDeadline = 0L
    }
    private fun armHoldSnap() {
        val pending = holdDeadline != 0L
        holdDeadline = android.os.SystemClock.uptimeMillis() + 360L
        if (!pending && !postDelayed(holdSnapRunnable, 360L)) holdDeadline = 0L
    }
    private val holdSnapRunnable: Runnable = Runnable {
        if (holdDeadline == 0L) return@Runnable
        val remaining = holdDeadline - android.os.SystemClock.uptimeMillis()
        if (remaining > 0L) {
            resumeHoldSnap(remaining)
            return@Runnable
        }
        holdDeadline = 0L
        val st = activeStroke ?: return@Runnable
        if (!autoStraightenLine || activeStrokeSnapped) return@Runnable
        if (st.tool != ToolType.PEN && st.tool != ToolType.PENCIL) return@Runnable
        val recognized = SmartShapeRecognizer.recognize(st.points) ?: return@Runnable
        if (recognized.points.any { !onPaper(it.x,it.y) }) return@Runnable
        preSnapStroke = st.copy(points = st.points.toMutableList())
        st.points.clear()
        st.points.addAll(recognized.points)
        endPreview()
        activeStrokeSnapped = true
        predictedPoint = null
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }
    private fun resumeHoldSnap(delay: Long) {
        if (!postDelayed(holdSnapRunnable, delay)) holdDeadline = 0L
    }
    private var predictedPoint: StrokePoint? = null
    private var isSideButtonErasing: Boolean = false
    private var isPanning: Boolean = false
    private var isPinching: Boolean = false
    private var lastTouchX: Float = 0f
    private var lastTouchY: Float = 0f
    private var lastPinchDist: Float = 0f
    private var lastPinchMidX: Float = 0f
    private var lastPinchMidY: Float = 0f

    // Lasso selection state
    private val lassoPathPoints = mutableListOf<StrokePoint>()
    private val freeHandles = FreeLassoHandles()
    private val selection = SelectionController()
    private val selectedLassoPoints get() = selection.selectedLassoPoints
    private val selectedStrokeIds get() = selection.selectedStrokeIds
    private val selectedFormulaIds get() = selection.selectedFormulaIds
    private val selectedTextIds get() = selection.selectedTextIds
    private val selectedGraphIds get() = selection.selectedGraphIds
    private val selectedVideoIds get() = selection.selectedVideoIds
    private val selectedImageIds get() = selection.selectedImageIds
    private val selectedGgbIds get() = selection.selectedGgbIds
    private var selectionBounds: RectF? = null
    private var transformSaved = false
    private var isDraggingSelection: Boolean = false
    private var isResizingSelection: Boolean = false
    private var dragDownScreenX = 0f
    private var dragDownScreenY = 0f
    private var pendingTapVideo: VideoCard? = null
    private var lastTapCardId: String? = null
    private var lastTapTimeMs: Long = 0L
    private var lastDragWorldX: Float = 0f
    private var lastDragWorldY: Float = 0f

    // Hover cursor preview
    private var erasingNow = false
    private var hoverVisible: Boolean = false
    private var hoverX: Float = 0f
    private var hoverY: Float = 0f
    private var hoverEraser: Boolean = false

    // Undo / Redo snapshots
    private val undoStack = ArrayDeque<PageEdit>()
    private val redoStack = ArrayDeque<PageEdit>()

    private val hoverRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f }
    private val hoverFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(38, 15, 23, 42) }
    private val lassoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2563EB")
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }
    private val selBoxFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(24, 37, 99, 235) }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    private fun resetContact() {
        endPreview()
        stopPull()
        cancelHoldSnap()
        contactPage = null
        outsideDown = false
        activeStroke = null
        activeStrokeSnapped = false
        preSnapStroke = null
        predictedPoint = null
        strokeEndedAtEdge = false
        isPanning = false
        isPinching = false
        isSideButtonErasing = false
        erasingNow = false
        eraserChanged = false
        precision?.cancel()
        precision = null
        eraserCandidates.clear()
        pendingTapVideo = null
        laserDown = false
        laserTrail.clear()
        if (palmRejection.isStylusDown) {
            palmRejection.onStylusTouchState(MotionEvent.ACTION_CANCEL, android.os.SystemClock.uptimeMillis())
        }
    }

    fun changeMode(mode: CanvasMode) {
        if (doc.mode == mode) return
        resetContact()
        clearSelection()
        doc.mode = mode
        if (mode == CanvasMode.A4_PAGED) fitPageToView()
        invalidate()
    }

    fun bindDocument(document: NotebookDoc, pdfBitmap: Bitmap? = null, resetView: Boolean = true) {
        cancelViewportAnimation()
        tape.stop()
        resetContact()
        cancelPrefetch()
        if (doc !== document) {
            staticPage.clearAll()
            releaseMeshes()
        }
        doc = document
        pdfBgBitmap = pdfBitmap ?: staticPage.backgroundFor(viewPage())
        if (isAttachedToWindow) prefetchVisiblePages()
        clearSelection()
        undoStack.clear()
        redoStack.clear()
        listener?.onHistoryChanged(false, false)
        if (resetView) {
            hasFittedOnce = false
            fitPageToView()
        }
        invalidate()
    }

    fun updatePdfBackground(pdfBitmap: Bitmap?) {
        staticPage.dirty(viewPage().id)
        pdfBgBitmap = pdfBitmap
        invalidate()
    }

    private var referenceInset = 0f
    fun reserveReference(px:Float) {
        if (px == referenceInset) return
        offsetX += (px-referenceInset)/2f
        referenceInset=px
        onViewportChanged?.invoke()
        invalidate()
    }

    fun fitPageToView() {
        cancelViewportAnimation()
        if (width <= 0 || height <= 0) return
        val marginX = width * 0.06f
        val marginY = height * 0.13f
        val availW = (width - referenceInset - marginX * 2f).coerceAtLeast(200f)
        val availH = (height - marginY * 2f).coerceAtLeast(200f)
        zoom = min(availW / A4_WIDTH, availH / A4_HEIGHT).coerceIn(0.35f, 2.5f)
        offsetX = (width + referenceInset - A4_WIDTH * zoom) / 2f
        offsetY = (height - A4_HEIGHT * zoom) / 2f
        hasFittedOnce = true
        onViewportChanged?.invoke()
        listener?.onZoomChanged((zoom * 100f).toInt())
        invalidate()
    }

    fun resetZoom() { userViewportGesture(); fitPageToView() }

    fun hasSelection(): Boolean = selectionBounds != null
    fun hasSelectedHandwriting(): Boolean = viewPage().strokes.any {
        it.id in selectedStrokeIds && it.tool.isHandwriting
    }

    fun clearSelection() {
        lassoPathPoints.clear()
        freeHandles.invalidate()
        selectedLassoPoints.clear()
        selectedStrokeIds.clear()
        selectedFormulaIds.clear()
        selectedTextIds.clear()
        selectedGraphIds.clear()
        selectedVideoIds.clear()
        selectedImageIds.clear()
        selectedGgbIds.clear()
        selectionBounds = null
        isDraggingSelection = false
        isResizingSelection = false
        listener?.onSelectionChanged(false)
        invalidate()
    }

    private val richPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private var richDrag: RichResize? = null
    private fun singleFrame(): TextCard? {
        if (selectedTextIds.size != 1 || selectedStrokeIds.isNotEmpty() || selectedFormulaIds.isNotEmpty() ||
            selectedGraphIds.isNotEmpty() || selectedVideoIds.isNotEmpty() || selectedImageIds.isNotEmpty() ||
            selectedGgbIds.isNotEmpty()) return null
        return viewPage().texts.firstOrNull { it.id in selectedTextIds && (it.richMarkdown || it.width>0) }
    }

    fun insertRichNoteCard(markdown:String) {
        if(readOnlyReferenceMode || markdown.isBlank()) return
        val page=viewPage()
        val center=screenToWorld(width/2f,height/2f,.5f,0f)
        val t=TextCard(x=0f,y=0f,text=markdown,fontSize=26f,width=680f,richMarkdown=true,bgColor=0xf5f8fafc.toInt())
        val (w,h)=RichNoteCardRenderer.measureCard(t,richPaint)
        t.x=center.x-w/2
        t.y=selectionBounds?.bottom?.plus(24f) ?: (center.y-h/2)
        if(pageBoundary!=null) {
            t.x=t.x.coerceIn(24f,A4_WIDTH-w-24f)
            t.y=t.y.coerceIn(24f,max(24f,A4_HEIGHT-h-24f))
        }
        pushUndoSnapshot(page)
        clearSelection()
        page.texts.add(t)
        selectedTextIds.add(t.id)
        recomputeSelectionBounds()
        listener?.onSelectionChanged(true)
        notifyHistoryAndSave()
    }

    private fun frameDrag(x:Float,y:Float,left:Boolean,top:Boolean):RichResize? {
        val t=singleFrame() ?: return null
        val b=selectionBounds ?: return null
        return RichResize(b.left,b.top,b.width(),b.height(),t.fontSize,left,top,x,y)
    }

    private fun resizeFrame(drag:RichResize,x:Float,y:Float) {
        val t=singleFrame() ?: return
        if(!isResizingSelection || !transformSaved) pushUndoSnapshot(viewPage())
        transformSaved=true
        drag.apply(t,x,y,pageBoundary!=null) { RichNoteCardRenderer.measureCard(it,richPaint).second }
        staticPage.dirty(viewPage().id)
        recomputeSelectionBounds()
        if(!isResizingSelection) notifyHistoryAndSave() else invalidate()
    }

    fun scaleSelection(factor: Float) {
        staticPage.dirty(viewPage().id)
        if (readOnlyReferenceMode) return
        if (!hasSelection() || !factor.isFinite() || factor <= 0f) return
        val page = viewPage()
        val bounds = selectionBounds ?: return
        frameDrag(0f,0f,false,false)?.let {
            resizeFrame(it,bounds.width()*(factor-1),bounds.height()*(factor-1))
            return
        }
        val free = isResizingSelection && selectedLassoPoints.size >= 3
        if (free) freeHandles.update(selectedLassoPoints)
        val opposite = 3 - resizeIndex
        val pivotX = if (free) freeHandles.x[opposite] else if (isResizingSelection && resizeLeft) bounds.right else bounds.left
        val pivotY = if (free) freeHandles.y[opposite] else if (isResizingSelection && resizeTop) bounds.bottom else bounds.top
        var ratio=factor
        if(pageBoundary!=null && ratio>1f) {
            fun limit(distance:Float,room:Float) {
                if(distance>0f) ratio=min(ratio,max(1f,room/distance))
            }
            limit(pivotX-bounds.left,pivotX)
            limit(bounds.right-pivotX,A4_WIDTH-pivotX)
            limit(pivotY-bounds.top,pivotY)
            limit(bounds.bottom-pivotY,A4_HEIGHT-pivotY)
        }
        fun sx(x: Float) = pivotX + (x-pivotX)*ratio
        fun sy(y: Float) = pivotY + (y-pivotY)*ratio
        // Reject a resize that would
        // send any previously visible stroke completely off the page.
        if (ratio>1f && pageBoundary != null && selectedStrokeIds.isNotEmpty()) {
            for (stroke in page.strokes) {
                if (stroke.id !in selectedStrokeIds) continue
                val points = stroke.points.mapTo(mutableListOf()) { p ->
                    p.copy(x = sx(p.x),
                        y = sy(p.y))
                }
                if (stroke.isVisibleOnPage() && !stroke.copy(points = points).isVisibleOnPage()) return
            }
        }
        if (!isResizingSelection || !transformSaved) pushUndoSnapshot(page)
        transformSaved = true
        page.geogebras.filter { it.id in selectedGgbIds }.forEach {
            it.x = sx(it.x)
            it.y = sy(it.y)
            it.width = (it.width * ratio).coerceIn(240f, 1200f)
            it.height = (it.height * ratio).coerceIn(160f, 1000f)
        }
        if (selectedStrokeIds.isNotEmpty()) {
            page.strokes.forEachIndexed { i, stroke ->
                if (stroke.id in selectedStrokeIds) {
                    ownedMeshes?.evict(stroke.id)
                    val points = stroke.points.mapTo(mutableListOf()) { p ->
                        p.copy(x = sx(p.x), y = sy(p.y))
                    }
                    page.strokes[i] = stroke.copy(points = points, width = (stroke.width * ratio).coerceIn(0.2f, 128f))
                }
            }
        }
        page.images.filter { it.id in selectedImageIds }.forEach { im ->
            im.x = sx(im.x)
            im.y = sy(im.y)
            im.width = (im.width * ratio).coerceIn(100f, 1600f)
            im.height = (im.height * ratio).coerceIn(80f, 1600f)
        }
        page.graphs.filter { it.id in selectedGraphIds }.forEach { g ->
            g.x = sx(g.x)
            g.y = sy(g.y)
            g.width = (g.width * ratio).coerceIn(220f, 1200f)
            g.height = (g.height * ratio).coerceIn(180f, 1000f)
        }
        page.videos.filter { it.id in selectedVideoIds }.forEach { v ->
            v.x = sx(v.x)
            v.y = sy(v.y)
            v.width = (v.width * ratio).coerceIn(200f, 1000f)
            v.height = (v.height * ratio).coerceIn(130f, 700f)
        }
        page.formulas.filter { it.id in selectedFormulaIds }.forEach { f ->
            f.x = sx(f.x)
            f.y = sy(f.y)
            f.fontSize = (f.fontSize * ratio).coerceIn(18f, 96f)
        }
        page.texts.filter { it.id in selectedTextIds }.forEach { t ->
            t.x = sx(t.x)
            t.y = sy(t.y)
            if(t.width>0) t.width *= ratio
            t.fontSize = (t.fontSize * ratio).coerceIn(16f, 96f)
        }
        freeHandles.invalidate()
        for (i in selectedLassoPoints.indices) {
            val p = selectedLassoPoints[i]
            selectedLassoPoints[i] = p.copy(x = sx(p.x), y = sy(p.y))
        }
        recomputeSelectionBounds()
        if (!isResizingSelection) notifyHistoryAndSave() else invalidate()
    }

    fun getSelectedFormulaLatex(): String? {
        val id = selectedFormulaIds.firstOrNull() ?: return null
        return viewPage().formulas.firstOrNull { it.id == id }?.latex
    }

    fun getSelectedFormulaCard(): FormulaCard? {
        val id = selectedFormulaIds.firstOrNull() ?: return null
        return viewPage().formulas.firstOrNull { it.id == id }
    }

    fun getSelectedTextCard(): TextCard? {
        val id = selectedTextIds.firstOrNull() ?: return null
        return viewPage().texts.firstOrNull { it.id == id }
    }

    fun getSelectedVideoCard(): VideoCard? {
        val id = selectedVideoIds.firstOrNull() ?: return null
        return viewPage().videos.firstOrNull { it.id == id }
    }

    fun getSelectedCardType(): String? = when {
        selectedFormulaIds.isNotEmpty() -> "formula"
        selectedVideoIds.isNotEmpty() -> "video"
        selectedTextIds.isNotEmpty() -> "text"
        selectedImageIds.isNotEmpty() -> "image"
        selectedGgbIds.isNotEmpty() -> "ggb"
        selectedGraphIds.isNotEmpty() -> "graph"
        selectedStrokeIds.isNotEmpty() -> "stroke"
        else -> null
    }

    fun updateFormulaLatex(id: String, newLatex: String, bgColor: Int? = null) {
        if (readOnlyReferenceMode) return
        val card = viewPage().formulas.firstOrNull { it.id == id } ?: return
        pushUndoSnapshot(viewPage())
        card.latex = newLatex
        if (bgColor != null) card.bgColor = bgColor
        recomputeSelectionBounds()
        notifyHistoryAndSave()
    }

    fun updateTextContent(id: String, newText: String) {
        if (readOnlyReferenceMode) return
        val card = viewPage().texts.firstOrNull { it.id == id } ?: return
        pushUndoSnapshot(viewPage())
        card.text = newText
        if (pageBoundary!=null && (card.richMarkdown || card.width>0)) {
            val (w,h)=RichNoteCardRenderer.measureCard(card,richPaint)
            card.x=card.x.coerceIn(0f,max(0f,A4_WIDTH-w))
            card.y=card.y.coerceIn(0f,max(0f,A4_HEIGHT-h))
        }
        recomputeSelectionBounds()
        notifyHistoryAndSave()
    }

    private fun InkStroke.isVisibleOnPage(): Boolean =
        if (tool.isGeometry) outlines().any { visiblePath(it) } else visiblePath(points)

    private fun visibleInk(stroke: InkStroke) = visiblePath(stroke.points)

    private fun visiblePath(points: List<StrokePoint>): Boolean {
        val bounds = pageBoundary ?: return true
        if (points.any { bounds.contains(it.x, it.y) }) return true
        return (1 until points.size).any { bounds.intersect(points[it-1], points[it], 0f, 1f) != null }
    }

    fun getSelectedOrRecentStrokes(): List<InkStroke> {
        val page = viewPage()
        if (selectedStrokeIds.isNotEmpty()) {
            return page.strokes.filter { it.id in selectedStrokeIds }
        }
        return page.strokes.filter { (it.tool == ToolType.PEN || it.tool == ToolType.PENCIL) && visibleInk(it) }
    }

    private fun computeStrokesBounds(strokes: List<InkStroke>): RectF? {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (s in strokes) {
            for (pt in s.points) {
                if (pt.x < minX) minX = pt.x
                if (pt.y < minY) minY = pt.y
                if (pt.x > maxX) maxX = pt.x
                if (pt.y > maxY) maxY = pt.y
            }
        }
        return if (minX.isFinite() && maxX >= minX && maxY >= minY) RectF(minX, minY, maxX, maxY) else null
    }

    fun replaceSelectedStrokesWithText(text: String) {
        if (readOnlyReferenceMode) return
        val page = viewPage()
        val targets = getSelectedOrRecentStrokes()
        val targetBounds = if (selectedStrokeIds.isNotEmpty()) selectionBounds ?: computeStrokesBounds(targets) else computeStrokesBounds(targets)
        val targetX = insertX(targetBounds?.left ?: 100f)
        val targetY = insertY(targetBounds?.top ?: 140f)
        if (targets.isNotEmpty()) {
            val targetIds = targets.map { it.id }.toHashSet()
            pushUndoSnapshot(page)
            page.strokes.removeAll { it.id in targetIds }
            clearSelection()
        } else pushUndoSnapshot(page)
        page.texts.add(TextCard(x = targetX, y = targetY, text = text, color = activeColor))
        notifyHistoryAndSave()
    }

    // Leave room for at least the first glyph when placing OCR output near the paper edge.
    private fun insertX(x: Float) = if (pageBoundary == null) x else x.coerceIn(0f, A4_WIDTH - 80f)
    private fun insertY(y: Float) = if (pageBoundary == null) y else y.coerceIn(0f, A4_HEIGHT - 80f)

    fun insertTextNearStrokes(text: String) {
        if (readOnlyReferenceMode) return
        val page = viewPage()
        val targets = getSelectedOrRecentStrokes()
        val b = if (selectedStrokeIds.isNotEmpty()) selectionBounds ?: computeStrokesBounds(targets) else computeStrokesBounds(targets)
        val targetX = insertX(b?.left ?: 100f)
        val targetY = insertY(if (b != null) b.bottom + 24f else 140f)
        pushUndoSnapshot(viewPage())
        page.texts.add(TextCard(x = targetX, y = targetY, text = text, color = activeColor))
        notifyHistoryAndSave()
    }

    fun replaceSelectedStrokesWithFormula(latex: String, bgColor: Int = Color.TRANSPARENT) {
        if (readOnlyReferenceMode) return
        val page = viewPage()
        val targets = getSelectedOrRecentStrokes()
        val targetBounds = if (selectedStrokeIds.isNotEmpty()) selectionBounds ?: computeStrokesBounds(targets) else computeStrokesBounds(targets)
        val targetX = insertX(targetBounds?.left ?: 120f)
        val targetY = insertY(targetBounds?.top ?: 160f)
        if (targets.isNotEmpty()) {
            val targetIds = targets.map { it.id }.toHashSet()
            pushUndoSnapshot(page)
            page.strokes.removeAll { it.id in targetIds }
            clearSelection()
        } else pushUndoSnapshot(page)
        page.formulas.add(FormulaCard(x = targetX, y = targetY, latex = latex, bgColor = bgColor))
        notifyHistoryAndSave()
    }

    fun updateVideoCover(id: String, coverBase64: String) {
        if (readOnlyReferenceMode) return
        val card = viewPage().videos.firstOrNull { it.id == id } ?: return
        pushUndoSnapshot(viewPage())
        card.coverBase64 = coverBase64
        notifyHistoryAndSave()
    }

    fun deleteSelection() {
        if (readOnlyReferenceMode) return
        if (!hasSelection()) return
        val page = viewPage()
        pushUndoSnapshot(page)
        page.strokes.removeAll { it.id in selectedStrokeIds }
        page.formulas.removeAll { it.id in selectedFormulaIds }
        page.texts.removeAll { it.id in selectedTextIds }
        page.graphs.removeAll { it.id in selectedGraphIds }
        page.videos.removeAll { it.id in selectedVideoIds }
        page.images.removeAll { it.id in selectedImageIds }
        page.geogebras.removeAll { it.id in selectedGgbIds }
        clearSelection()
        notifyHistoryAndSave()
    }

    fun duplicateSelection() {
        if (readOnlyReferenceMode) return
        if (!hasSelection()) return
        val page = viewPage()
        pushUndoSnapshot(page)
        val (dx, dy) = selectionDelta(32f, 32f).let { (x, y) ->
            if (x != 0f || y != 0f) x to y else selectionDelta(-32f, -32f)
        }
        val newStrokes = page.strokes.filter { it.id in selectedStrokeIds }.map { s ->
            s.copy(id = UUID.randomUUID().toString(), points = s.points.map { it.copy(x = it.x + dx, y = it.y + dy) }.toMutableList())
        }
        val newFormulas = page.formulas.filter { it.id in selectedFormulaIds }.map { it.copy(id = UUID.randomUUID().toString(), x = it.x + dx, y = it.y + dy) }
        val newTexts = page.texts.filter { it.id in selectedTextIds }.map { it.copy(id = UUID.randomUUID().toString(), x = it.x + dx, y = it.y + dy) }
        val newGraphs = page.graphs.filter { it.id in selectedGraphIds }.map { it.copy(id = UUID.randomUUID().toString(), x = it.x + dx, y = it.y + dy) }
        val newVideos = page.videos.filter { it.id in selectedVideoIds }.map { it.copy(id = UUID.randomUUID().toString(), x = it.x + dx, y = it.y + dy) }
        val newImages = page.images.filter { it.id in selectedImageIds }.map { it.copy(id = UUID.randomUUID().toString(), x = it.x + dx, y = it.y + dy) }
        val newGgb = page.geogebras.filter { it.id in selectedGgbIds }.map { it.copy(id = UUID.randomUUID().toString(), x = it.x + dx, y = it.y + dy) }

        page.strokes.addAll(newStrokes)
        page.formulas.addAll(newFormulas)
        page.texts.addAll(newTexts)
        page.graphs.addAll(newGraphs)
        page.videos.addAll(newVideos)
        page.images.addAll(newImages)
        page.geogebras.addAll(newGgb)

        selectedStrokeIds.clear(); selectedStrokeIds.addAll(newStrokes.map { it.id })
        selectedFormulaIds.clear(); selectedFormulaIds.addAll(newFormulas.map { it.id })
        selectedTextIds.clear(); selectedTextIds.addAll(newTexts.map { it.id })
        selectedGraphIds.clear(); selectedGraphIds.addAll(newGraphs.map { it.id })
        selectedVideoIds.clear(); selectedVideoIds.addAll(newVideos.map { it.id })
        selectedImageIds.clear(); selectedImageIds.addAll(newImages.map { it.id })
        selectedGgbIds.clear(); selectedGgbIds.addAll(newGgb.map { it.id })
        recomputeSelectionBounds()
        notifyHistoryAndSave()
    }

    var panePage: NotePage? = null
    private fun viewPage() = panePage ?: doc.currentPage()
    fun syncFocus() {
        listener?.onHistoryChanged(undoStack.isNotEmpty(),redoStack.isNotEmpty())
        listener?.onSelectionChanged(hasSelection())
        listener?.onZoomChanged((zoom*100).toInt())
    }
    fun historyGgbKeys() = (undoStack + redoStack).filterIsInstance<PageEdit.Snapshot>().flatMap { it.content.geogebras }.map { it.ggbFileName }.toSet()

    fun invalidatePeerHistory() {
        staticPage.dirty(viewPage().id)
        undoStack.clear()
        redoStack.clear()
        prefetchVisiblePages()
        clearSelection()
    }
    var readOnlyReferenceMode = false
    fun exportPagePayload() = SelectionPayload.fromPage(viewPage(),
        SelectionPayload.Bounds(0f,0f,A4_WIDTH,A4_HEIGHT))

    fun putGgb(card: GeoGebraCard, update: Boolean = false) {
        if (readOnlyReferenceMode) return
        val page = viewPage()
        val index = page.geogebras.indexOfFirst { it.id == card.id }
        if (update && index < 0) return
        pushUndoSnapshot(page)
        if (update) page.geogebras[index] = card
        else {
            val pt = screenToWorld(width/2f,height/2f,.5f,0f)
            card.x = pt.x-card.width/2
            card.y = pt.y-card.height/2
            if (pageBoundary != null) {
                card.x = card.x.coerceIn(0f,A4_WIDTH-card.width)
                card.y = card.y.coerceIn(0f,A4_HEIGHT-card.height)
            }
            page.geogebras.add(card)
        }
        clearSelection()
        selectedGgbIds.add(card.id)
        recomputeSelectionBounds()
        listener?.onSelectionChanged(true)
        notifyHistoryAndSave()
    }

    fun exportSelectionPayload(): SelectionPayload? {
        val b = selectionBounds ?: return null
        val page = viewPage()
        val selected = NotePage(
            strokes = page.strokes.filter { it.id in selectedStrokeIds }.toMutableList(),
            formulas = page.formulas.filter { it.id in selectedFormulaIds }.toMutableList(),
            texts = page.texts.filter { it.id in selectedTextIds }.toMutableList(),
            graphs = page.graphs.filter { it.id in selectedGraphIds }.toMutableList(),
            videos = page.videos.filter { it.id in selectedVideoIds }.toMutableList(),
            images = page.images.filter { it.id in selectedImageIds }.toMutableList(),
            geogebras = page.geogebras.filter { it.id in selectedGgbIds }.toMutableList()
        )
        return SelectionPayload.fromPage(selected, SelectionPayload.Bounds(b.left, b.top, b.right, b.bottom))
    }

    fun importSelectionPayload(payload: SelectionPayload, whole: Boolean = false) {
        if (readOnlyReferenceMode) return
        val center = screenToWorld(width / 2f, height / 2f, .5f, 0f)
        val added = payload.place(if (whole) A4_WIDTH/2 else center.x, if (whole) A4_HEIGHT/2 else center.y,
            if (pageBoundary != null) A4_WIDTH else null,
            if (pageBoundary != null) A4_HEIGHT else null)
        val page = viewPage()
        pushUndoSnapshot(page)
        clearSelection()
        page.strokes.addAll(added.strokes); selectedStrokeIds.addAll(added.strokes.map { it.id })
        page.formulas.addAll(added.formulas); selectedFormulaIds.addAll(added.formulas.map { it.id })
        page.texts.addAll(added.texts); selectedTextIds.addAll(added.texts.map { it.id })
        page.graphs.addAll(added.graphs); selectedGraphIds.addAll(added.graphs.map { it.id })
        page.videos.addAll(added.videos); selectedVideoIds.addAll(added.videos.map { it.id })
        page.images.addAll(added.images); selectedImageIds.addAll(added.images.map { it.id })
        page.geogebras.addAll(added.geogebras); selectedGgbIds.addAll(added.geogebras.map { it.id })
        recomputeSelectionBounds()
        listener?.onSelectionChanged(selectionBounds != null)
        notifyHistoryAndSave()
    }

    fun undo() {
        if (readOnlyReferenceMode) return
        if (undoStack.isEmpty()) return
        val page = viewPage()
        redoStack.addLast(undoStack.removeLast().applyTo(page))
        prefetchVisiblePages()
        clearSelection()
        notifyHistoryAndSave()
    }

    fun redo() {
        if (readOnlyReferenceMode) return
        if (redoStack.isEmpty()) return
        val page = viewPage()
        undoStack.addLast(redoStack.removeLast().applyTo(page))
        prefetchVisiblePages()
        clearSelection()
        notifyHistoryAndSave()
    }

    fun clearPageHandwriting(): Boolean {
        val page = viewPage()
        if (page.strokes.none { it.tool.isHandwriting && visibleInk(it) }) return false
        pushUndoSnapshot(page)
        page.strokes.removeAll { it.tool.isHandwriting && visibleInk(it) }
        clearSelection()
        notifyHistoryAndSave()
        return true
    }

    fun addTeachingFormula(latex: String) {
        if (readOnlyReferenceMode || latex.isBlank()) return
        val page = viewPage()
        val center = screenToWorld((width + referenceInset) / 2f, height / 2f, .5f, 0f)
        val card = FormulaCard(x = 0f, y = 0f, latex = latex)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        pen.textSize = card.fontSize
        var (w, h) = NativeMathRenderer.measureFormula(latex, card.fontSize, pen)
        if (pageBoundary != null) {
            repeat(3) {
                val ratio = min((A4_WIDTH - 92f) / w, (A4_HEIGHT - 78f) / h)
                if (ratio < 1f) {
                    card.fontSize = max(6f, card.fontSize * ratio)
                    pen.textSize = card.fontSize
                    val size = NativeMathRenderer.measureFormula(latex, card.fontSize, pen)
                    w = size.first
                    h = size.second
                }
            }
        }
        w += 44f
        h += 30f
        card.x = center.x - w / 2
        card.y = center.y - h / 2
        if (pageBoundary != null) {
            card.x = card.x.coerceIn(24f, max(24f, A4_WIDTH - 24f - w))
            card.y = card.y.coerceIn(24f, max(24f, A4_HEIGHT - 24f - h))
        }
        pushUndoSnapshot(page)
        clearSelection()
        page.formulas.add(card)
        selectedFormulaIds.add(card.id)
        recomputeSelectionBounds()
        notifyHistoryAndSave()
    }

    fun addFormulaCard(latex: String, bgColor: Int = Color.TRANSPARENT) {
        if (readOnlyReferenceMode) return
        val page = viewPage()
        val y = 130f + (page.formulas.size % 7) * 120f
        pushUndoSnapshot(viewPage())
        page.formulas.add(FormulaCard(x = 90f, y = y, latex = latex, bgColor = bgColor))
        notifyHistoryAndSave()
    }

    fun addTextCard(worldX: Float, worldY: Float, text: String) {
        if (readOnlyReferenceMode) return
        if (!onPaper(worldX, worldY)) return
        val page = viewPage()
        pushUndoSnapshot(viewPage())
        page.texts.add(TextCard(x = insertX(worldX), y = insertY(worldY), text = text, color = activeColor))
        notifyHistoryAndSave()
    }

    fun selectedGraph() = viewPage().graphs.firstOrNull { it.id in selectedGraphIds }?.copy()

    fun saveGraph(card: GraphCard) {
        if (readOnlyReferenceMode) return
        val graphs = viewPage().graphs
        val index = graphs.indexOfFirst { it.id == card.id }
        pushUndoSnapshot(viewPage())
        if (index >= 0) graphs[index] = card
        else if (onPaper(card.x, card.y)) graphs.add(card) else return
        recomputeSelectionBounds()
        notifyHistoryAndSave()
    }

    fun addVideoCard(card: VideoCard) {
        if (readOnlyReferenceMode) return
        if (!onPaper(card.x, card.y)) return
        pushUndoSnapshot(viewPage())
        viewPage().videos.add(card)
        notifyHistoryAndSave()
    }

    fun addImageCard(base64Png: String, width: Float = 460f, height: Float = 320f) {
        if (readOnlyReferenceMode) return
        val page = viewPage()
        val y = 150f + (page.images.size % 4) * 60f
        pushUndoSnapshot(viewPage())
        page.images.add(ImageCard(x = 120f, y = y, width = width, height = height, imageBase64 = base64Png))
        notifyHistoryAndSave()
    }

    fun insertReference(png:String, aspect:Float, panelLeft:Float, panelRight:Float) {
        if (readOnlyReferenceMode) return
        val rightGap = width-panelRight
        val available = maxOf(panelLeft,rightGap).takeIf { it > width*.2f } ?: width.toFloat()
        val center = if (rightGap >= panelLeft) width-available/2 else available/2
        val w = minOf(620f, 800f*aspect, available*.75f/zoom, height*.7f*aspect/zoom)
        if (w <= 0) return
        val h = w/aspect
        val x = (center-offsetX)/zoom-w/2
        val y = (height/2-offsetY)/zoom-h/2
        val card = ImageCard(x=if(pageBoundary==null) x else x.coerceIn(0f,A4_WIDTH-w),
            y=if(pageBoundary==null) y else y.coerceIn(0f,A4_HEIGHT-h),width=w,height=h,imageBase64=png)
        clearSelection()
        pushUndoSnapshot(viewPage())
        viewPage().images.add(card)
        selectedImageIds.add(card.id)
        recomputeSelectionBounds()
        notifyHistoryAndSave()
    }

    fun referenceTarget() = viewPage()
    var onAudienceFrame: (() -> Unit)? = null
    fun drawAudience(c:Canvas,w:Float,h:Float,policy:com.mathboard.nativeapp.feature.presentation.ViewportPolicy) {
        val a4 = pageBoundary != null
        val t = com.mathboard.nativeapp.feature.presentation.projectionTransform(A4_WIDTH,A4_HEIGHT,w,h,
            if(a4) policy else com.mathboard.nativeapp.feature.presentation.ViewportPolicy.FOLLOW_PRESENTER,
            ((width+referenceInset)/2f-offsetX)/zoom,(height/2f-offsetY)/zoom,zoom*minOf(w/width.coerceAtLeast(1),h/height.coerceAtLeast(1)))
        c.save()
        c.translate(t.translateX,t.translateY)
        c.scale(t.scale,t.scale)
        if(a4) c.clipRect(pageRect) else c.drawColor(doc.paperTheme.pageColor)
        renderPageToCanvas(c,viewPage(),doc.paperTheme,pdfBgBitmap,a4)
        activeStroke?.let { drawSingleStroke(c,it,null) }
        renderLaserTrail(c)
        c.restore()
    }

    fun exportCurrentPageBitmap(): Bitmap {
        val w = A4_WIDTH.toInt()
        val h = A4_HEIGHT.toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        renderPageToCanvas(c, viewPage(), doc.paperTheme, pdfBgBitmap, drawA4Bounds = true)
        return bmp
    }

    /** Chat never substitutes a page for a missing selection. Render off-page ink in world coordinates. */
    fun captureForAssistant(selectionOnly: Boolean): Bitmap? {
        if (!selectionOnly && doc.mode == CanvasMode.A4_PAGED) return exportCurrentPageBitmap()
        val bounds = if (selectionOnly) {
            RectF(selectionBounds ?: return null).apply { inset(-12f, -12f) }
        } else {
            RectF(-offsetX / zoom, -offsetY / zoom, (width - offsetX) / zoom, (height - offsetY) / zoom)
        }
        if (bounds.isEmpty) return null
        val scale = min(3f, 1920f / max(bounds.width(), bounds.height()))
        val image = Bitmap.createBitmap((bounds.width() * scale).toInt().coerceAtLeast(1),
            (bounds.height() * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(doc.paperTheme.pageColor)
        canvas.scale(scale, scale)
        canvas.translate(-bounds.left, -bounds.top)
        renderPageToCanvas(canvas, viewPage(), doc.paperTheme, pdfBgBitmap, doc.mode == CanvasMode.A4_PAGED)
        return image
    }

    /** Export selected region (if Lasso active) or full page for targeted OCR */
    fun exportSelectionOrPageBitmap(): Bitmap {
        val full = exportCurrentPageBitmap()
        val b = selectionBounds ?: return full
        val pad = 24
        val left = (b.left.toInt() - pad).coerceIn(0, full.width - 2)
        val top = (b.top.toInt() - pad).coerceIn(0, full.height - 2)
        val w = (b.width().toInt() + pad * 2).coerceIn(2, full.width - left)
        val h = (b.height().toInt() + pad * 2).coerceIn(2, full.height - top)
        val cropped = Bitmap.createBitmap(full, left, top, w, h)
        if (full !== cropped) full.recycle()
        return cropped
    }

    /**
     * Render ONLY handwritten ink strokes (selected strokes, or all pen/pencil strokes when nothing
     * else is selected) as crisp black ink on pure white (#FFFFFF) with ZERO grid lines or dark-theme
     * tinting, tightly cropped with balanced padding. Dramatically improves both local Pix2Text-MFR
     * ONNX and online VLM formula OCR accuracy.
     */
    fun exportInkOnlyForOcrBitmap(): Bitmap {
        val page = viewPage()
        val strokes: List<InkStroke> = when {
            selectedStrokeIds.isNotEmpty() -> page.strokes.filter { it.id in selectedStrokeIds }
            hasSelection() -> return exportSelectionOrPageBitmap()
            else -> getSelectedOrRecentStrokes()
        }
        if (strokes.isEmpty()) return exportSelectionOrPageBitmap()

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (s in strokes) {
            val halfW = (s.width * 0.6f).coerceAtLeast(2f)
            for (pt in s.points) {
                if (pt.x - halfW < minX) minX = pt.x - halfW
                if (pt.y - halfW < minY) minY = pt.y - halfW
                if (pt.x + halfW > maxX) maxX = pt.x + halfW
                if (pt.y + halfW > maxY) maxY = pt.y + halfW
            }
        }
        if (pageBoundary != null) {
            minX = max(0f, minX)
            minY = max(0f, minY)
            maxX = min(A4_WIDTH, maxX)
            maxY = min(A4_HEIGHT, maxY)
        }
        if (!minX.isFinite() || maxX <= minX || maxY <= minY) return exportSelectionOrPageBitmap()

        val contentW = (maxX - minX).coerceAtLeast(12f)
        val contentH = (maxY - minY).coerceAtLeast(12f)
        val targetMaxSide = 960f
        val targetMinHeight = 140f
        val scale = minOf(
            targetMaxSide / maxOf(contentW, contentH),
            maxOf(1.5f, targetMinHeight / contentH)
        ).coerceIn(0.6f, 4.0f)

        val scaledW = contentW * scale
        val scaledH = contentH * scale
        val padX = (maxOf(scaledW, scaledH) * 0.10f).coerceIn(22f, 64f)
        val padY = (maxOf(scaledH * 0.16f, scaledW * 0.05f)).coerceIn(22f, 72f)
        val outW = (scaledW + padX * 2f).toInt().coerceIn(64, 1400)
        val outH = (scaledH + padY * 2f).toInt().coerceIn(64, 1400)

        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }

        val offX = padX - minX * scale
        val offY = padY - minY * scale
        if (pageBoundary != null) c.clipRect(offX, offY, offX + A4_WIDTH * scale, offY + A4_HEIGHT * scale)
        val path = Path()
        for (s in strokes) {
            val pts = s.points
            if (pts.isEmpty()) continue
            val strokeW = (s.width * scale).coerceIn(3.6f, 8.0f)
            paint.strokeWidth = strokeW
            if (pts.size == 1) {
                c.drawCircle(pts[0].x * scale + offX, pts[0].y * scale + offY, strokeW * 0.55f, dotPaint)
                continue
            }
            path.reset()
            var x0 = pts[0].x * scale + offX
            var y0 = pts[0].y * scale + offY
            path.moveTo(x0, y0)
            for (i in 1 until pts.size) {
                val x1 = pts[i].x * scale + offX
                val y1 = pts[i].y * scale + offY
                val midX = (x0 + x1) * 0.5f
                val midY = (y0 + y1) * 0.5f
                path.quadTo(x0, y0, midX, midY)
                x0 = x1
                y0 = y1
            }
            path.lineTo(x0, y0)
            c.drawPath(path, paint)
        }
        return bmp
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if ((!hasFittedOnce || w != oldw) && w > 0 && h > 0) fitPageToView()
        else if (h != oldh) onViewportChanged?.invoke()
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (event.pointerCount <= 0) return super.onHoverEvent(event)
        val toolType = event.getToolType(0)
        if (!PalmRejectionController.isStylusTool(toolType)) return super.onHoverEvent(event)

        palmRejection.onHoverEvent(event.actionMasked, toolType, event.eventTime)
        val wasEraser = hoverEraser
        hoverEraser = PalmRejectionController.isSideButtonErase(event.buttonState, toolType) || activeTool == ToolType.ERASER

        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                if (hoverVisible && hoverX == event.x && hoverY == event.y && wasEraser == hoverEraser) return true
                hoverVisible = true
                hoverX = event.x
                hoverY = event.y
                invalidate()
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hoverVisible = false
                invalidate()
            }
        }
        return true
    }

    private var opening: GeoGebraCard? = null
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val owner = meshes ?: return super.dispatchTouchEvent(event)
        return JetpackInkMeshCache.scoped(owner) { super.dispatchTouchEvent(event) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.pointerCount <= 0) return false
        val action = event.actionMasked
        if (tape.touch(event,(event.x-offsetX)/zoom,(event.y-offsetY)/zoom,zoom)) return true
        if (nativeWet && (event.pointerCount > 1 || action == MotionEvent.ACTION_CANCEL ||
                (action == MotionEvent.ACTION_UP && event.flags and MotionEvent.FLAG_CANCELED != 0))) {
            jetpackInk?.cancel(event)
            resetContact()
            if (event.pointerCount >= 2 && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER &&
                action != MotionEvent.ACTION_CANCEL) {
                contactPage = viewPage()
                handleTwoFingerGesture(event)
            }
            invalidate()
            return true
        }
        if (action != MotionEvent.ACTION_MOVE && !(nativeWet && action == MotionEvent.ACTION_UP)) endPreview()
        // The original DOWN is already on the canvas. Dismiss chrome without consuming or replaying it.
        if (action == MotionEvent.ACTION_DOWN) {
            predicting = false
            stopPull()
            isPanning = false
            listener?.onCanvasContact()
            contactPage = viewPage()
            outsideDown = false
            strokeEndedAtEdge = false
            eraserChanged = false
            eraserCandidates.clear()
        } else if (contactPage !== viewPage()) {
            resetContact()
            return true
        }
        val primaryTool = event.getToolType(0)
        if (event.pointerCount > 1) opening = null

        // 1. Two-finger pinch-zoom & pan
        if (event.pointerCount >= 2 && primaryTool == MotionEvent.TOOL_TYPE_FINGER) {
            cancelHoldSnap()
            activeStroke = null
            predictedPoint = null
            isPanning = false
            invalidate()
            lassoPathPoints.clear()
            applyPrecision(true)
            if (eraserChanged) notifyHistoryAndSave()
            eraserChanged = false
            eraserCandidates.clear()
            if (isDraggingSelection || isResizingSelection) notifyHistoryAndSave()
            isDraggingSelection = false
            isResizingSelection = false
            erasingNow = false
            stopPull()
            handleTwoFingerGesture(event)
            return true
        }
        if (isPinching && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            isPinching = false
            return true
        }
        if (isPinching) return true

        if (action == MotionEvent.ACTION_DOWN) {
            opening = null
            val cards = viewPage().geogebras
            if (cards.isNotEmpty()) {
                val x = (event.x - offsetX) / zoom
                val y = (event.y - offsetY) / zoom
                if (onPaper(x, y)) for (i in cards.lastIndex downTo 0) {
                    val card = cards[i]
                    if (!card.isDeleted && openRect(card, badgeRect).contains(x, y)) {
                        opening = card
                        break
                    }
                }
            }
        }
        opening?.let {
            if (action == MotionEvent.ACTION_UP) {
                val p = screenToWorld(event.x,event.y,.5f,0f)
                if (openRect(it, badgeRect).contains(p.x,p.y)) listener?.onGeoGebraCardTapped(it)
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) opening = null
            return true
        }
        if (fingerResizesCard(event)) {
            handleLassoTouch(event)
            return true
        }
        when (inputRouter.route(event, activeTool, readOnlyReferenceMode)) {
            InputRouter.Target.LASSO -> {
                if (action == MotionEvent.ACTION_DOWN) clearSelection()
                handleLassoTouch(event)
                return true
            }
            InputRouter.Target.CARD -> { handleHandOrCardTouch(event); return true }
            InputRouter.Target.PAN -> { handleSingleFingerPan(event); return true }
            InputRouter.Target.CONSUME -> return true
            InputRouter.Target.TOOLS -> Unit
        }
        val isStylus = PalmRejectionController.isStylusTool(primaryTool)
        val sideErase = isStylus && PalmRejectionController.isSideButtonErase(event.buttonState, primaryTool)
        val effectiveTool = CanvasGestureRouter.effectiveTool(activeTool, sideErase, isSideButtonErasing, action == MotionEvent.ACTION_DOWN)

        // A barrel-button transition has no second DOWN. Finish the visible prefix
        // before starting a separate undoable erase gesture, even if the next event is UP.
        if (sideErase && !isSideButtonErasing && action != MotionEvent.ACTION_DOWN &&
            (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
            cancelHoldSnap()
            endPreview()
            predicting = false
            predictedPoint = null
            activeStroke?.let { prefix ->
                commitInk(prefix, preSnapStroke)
                activeStroke = null
                preSnapStroke = null
                activeStrokeSnapped = false
            }
            isSideButtonErasing = true
        }

        if (effectiveTool == ToolType.POINTER) {
            handleHandOrCardTouch(event)
            return true
        }

        if (effectiveTool == ToolType.HAND) {
            handleSingleFingerPan(event)
            return true
        }

        // 2.5. 90Hz Fade-Out Laser Pointer (never mutates page strokes or undo history)
        if (effectiveTool == ToolType.LASER) {
            handleLaserTouch(event)
            roomSample?.let { send -> laserTrail.lastOrNull()?.let { p ->
                send(InkStroke(id="laser",tool=ToolType.PEN,color=laserColor,width=laserRadius*.4f,
                    points=mutableListOf(StrokePoint(p.x,p.y))),true)
            } }
            return true
        }

        // A gesture that started on the desk never becomes ink or an insertion on re-entry.
        // A selected resize handle can project beyond the page.
        if (action == MotionEvent.ACTION_DOWN) {
            val start = screenToWorld(event.x, event.y, 0.5f, 0f)
            outsideDown = !onPaper(start.x, start.y) && effectiveTool != ToolType.ERASER &&
                !(effectiveTool == ToolType.LASSO && isNearResizeHandle(start.x, start.y))
        }
        if (outsideDown) {
            if (!isStylus) handleSingleFingerPan(event)
            return true
        }

        // 3. Text insert tool
        if (effectiveTool == ToolType.TEXT) {
            if (action == MotionEvent.ACTION_UP) {
                val wp = screenToWorld(event.x, event.y, 0.5f, 0f)
                if (onPaper(wp.x, wp.y)) listener?.onRequestTextInsert(wp.x, wp.y)
            }
            return true
        }

        // 4. Lasso selection & drag tool
        if (effectiveTool == ToolType.LASSO) {
            handleLassoTouch(event)
            return true
        }

        if (action == MotionEvent.ACTION_DOWN && isStylus && effectiveTool.isHandwriting && isAttachedToWindow) {
            requestUnbufferedDispatch(event)
        }
        if (action != MotionEvent.ACTION_DOWN) recordPrediction(event)

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                hoverVisible = false
                if (hasSelection()) clearSelection()
                isSideButtonErasing = sideErase
                if (effectiveTool == ToolType.ERASER) {
                    eraseAtScreenPoint(event.x, event.y)
                    invalidate()
                    return true
                }
                val wp = screenToWorld(event.x, event.y, event.getPressure(0), event.getAxisValue(MotionEvent.AXIS_TILT, 0))
                val alpha = when (effectiveTool) {
                    ToolType.HIGHLIGHTER -> highlighterAlpha.coerceIn(40, 180)
                    ToolType.PENCIL -> pencilGrade.alpha
                    else -> 255
                }
                val strokeWidth = ToolSize.base(effectiveTool, activeWidth, penNibStyle, pencilGrade, highlighterWidth)
                stylusPen = effectiveTool == ToolType.PEN && primaryTool == MotionEvent.TOOL_TYPE_STYLUS
                if (stylusPen) pipeline.sampler.begin(event.eventTime)
                activeStroke = InkStroke(
                    tool = effectiveTool,
                    color = activeColor,
                    width = strokeWidth,
                    alpha = alpha,
                    nibStyle = penNibStyle,
                    dashed = effectiveTool.isGeometry && shapeDashed,
                    filled = effectiveTool.canFill && shapeFilled,
                    doubleArrow = effectiveTool == ToolType.ARROW && doubleArrow,
                    points = mutableListOf(wp.apply { eventTimeMs = event.eventTime })
                )
                activeStrokeSnapped = false
                preSnapStroke = null
                holdAnchorX = event.x
                holdAnchorY = event.y
                cancelHoldSnap()
                predictedPoint = null
                nativeWet = !readOnlyReferenceMode && strokeNeedsPrediction(effectiveTool) &&
                    jetpackInk?.start(this, event, activeStroke!!, offsetX, offsetY, zoom, pageBoundary != null) == true
                predicting = strokeNeedsPrediction(effectiveTool)
                recordPrediction(event)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (effectiveTool == ToolType.ERASER || isSideButtonErasing) {
                    endPreview()
                    for (h in 0 until event.historySize) {
                        eraseAtScreenPoint(event.getHistoricalX(0, h), event.getHistoricalY(0, h))
                    }
                    eraseAtScreenPoint(event.x, event.y)
                    invalidate()
                    return true
                }
                val stroke = activeStroke ?: return true
                if (activeStrokeSnapped || strokeEndedAtEdge) return true
                recordSamples(stroke, event)
                roomSample?.invoke(stroke,false)
                if (strokeEndedAtEdge || stroke.tool.isGeometry ||
                    (stroke.tool == ToolType.HIGHLIGHTER && highlighterStraight)) {
                    endPreview()
                    invalidate()
                    return true
                }

                // Hold-to-Snap 360ms stationary detection for Circle/Ellipse/Triangle/Rectangle/Line
                if (stroke.tool != ToolType.HIGHLIGHTER && autoStraightenLine && stroke.points.size >= 8) {
                    val dx = event.x - holdAnchorX
                    val dy = event.y - holdAnchorY
                    if (dx * dx + dy * dy > 144f) {
                        holdAnchorX = event.x
                        holdAnchorY = event.y
                        armHoldSnap()
                    }
                }

                predictedPoint = null
                if (nativeWet) {
                    val predicted = if (predicting) runCatching { predictor?.predict() }.getOrNull() else null
                    try {
                        if (jetpackInk?.move(event, predicted) == true) {
                            onAudienceFrame?.invoke()
                            return true
                        }
                    } finally { predicted?.recycle() }
                    endPreview()
                }
                val predEvent = if (predicting) runCatching { predictor?.predict() }.getOrNull() else null
                if (predEvent != null) {
                    try {
                        if (predEvent.pointerCount > 0) {
                            val px = predEvent.getX(0)
                            val py = predEvent.getY(0)
                            predictedPoint = predictedTip(stroke.points,
                                (px - offsetX) / zoom, (py - offsetY) / zoom, zoom)
                        }
                    } finally {
                        predEvent.recycle()
                    }
                }
                postInvalidateOnAnimation()
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelHoldSnap()
                if (effectiveTool == ToolType.ERASER || isSideButtonErasing) {
                    eraseAtScreenPoint(event.x, event.y)
                    isSideButtonErasing = false
                    erasingNow = false
                    applyPrecision(true)
                    if (eraserChanged) notifyHistoryAndSave() else invalidate()
                    eraserChanged = false
                    eraserCandidates.clear()
                    return true
                }
                var stroke = activeStroke
                val wasSnapped = activeStrokeSnapped
                val originalStroke = preSnapStroke
                preSnapStroke = null
                activeStroke = null
                activeStrokeSnapped = false
                predictedPoint = null
                if (stroke != null && stroke.points.isNotEmpty()) {
                    if (!wasSnapped && !strokeEndedAtEdge) recordSamples(stroke, event)
                    // Keep the native mesh and the sampled document stroke together at lift-off.
                    if (nativeWet) {
                        if (strokeEndedAtEdge) endPreview()
                        else {
                            jetpackInk?.finish(this, event, stroke)
                            nativeWet = false
                        }
                    } else if (!wasSnapped && stylusPen) {
                        if (autoStraightenLine && !strokeEndedAtEdge) pipeline.sampler.straighten(stroke.points, zoom)
                    } else if (!wasSnapped && jetpackInk == null && stroke.tool == ToolType.PEN && stroke.points.size >= 3) {
                        val fitted = RustMathCore.smoothStroke(
                            stroke.points,
                            autoStraightenLine
                        )
                        if (fitted !== stroke.points && fitted.all { onPaper(it.x, it.y) }) stroke = stroke.copy(points = fitted)
                    }
                    commitInk(stroke, originalStroke)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelHoldSnap()
                activeStroke = null
                activeStrokeSnapped = false
                preSnapStroke = null
                predictedPoint = null
                isSideButtonErasing = false
                erasingNow = false
                applyPrecision(true)
                if (eraserChanged) notifyHistoryAndSave()
                eraserChanged = false
                eraserCandidates.clear()
                invalidate()
                return true
            }
        }
        return true
    }

    private fun commitInk(stroke: InkStroke, originalStroke: InkStroke?) {
        val page = viewPage()
        pushEdit(PageEdit.RemoveStroke(stroke.id))
        if (originalStroke != null) {
            page.strokes.add(originalStroke)
            pushUndoSnapshot(page)
            page.strokes.removeAt(page.strokes.lastIndex)
        }
        page.strokes.add(stroke)
        notifyHistoryAndSave(appended = true)
    }

    private var resizeIndex = 0
    private var resizeLeft = false
    private var resizeTop = false

    private fun resizeFactor(x: Float, y: Float, bounds: RectF): Float {
        if (selectedLassoPoints.size >= 3) {
            freeHandles.update(selectedLassoPoints)
            val vx = freeHandles.x[resizeIndex] - freeHandles.x[3-resizeIndex]
            val vy = freeHandles.y[resizeIndex] - freeHandles.y[3-resizeIndex]
            return (1f + ((x-lastDragWorldX)*vx + (y-lastDragWorldY)*vy) /
                max(1f,vx*vx+vy*vy)).coerceIn(.85f,1.18f)
        }
        val dx = (x-lastDragWorldX) * (if (resizeLeft) -1 else 1)
        val dy = (y-lastDragWorldY) * (if (resizeTop) -1 else 1)
        val w = bounds.width()
        val h = bounds.height()
        return (1f + (dx*w + dy*h) / max(1f,w*w+h*h)).coerceIn(.85f,1.18f)
    }

    private fun fingerResizesCard(event: MotionEvent): Boolean {
        if (readOnlyReferenceMode || activeTool != ToolType.LASSO || event.pointerCount != 1 ||
            event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER ||
            palmRejection.isStylusDown || palmRejection.isStylusHovering) return false
        if (isResizingSelection) return true
        return event.actionMasked == MotionEvent.ACTION_DOWN && event.getTouchMajor(0) <= 44f &&
            singleFrame() != null && isNearResizeHandle((event.x - offsetX) / zoom, (event.y - offsetY) / zoom)
    }

    private fun isNearResizeHandle(wx: Float, wy: Float): Boolean {
        val b = selectionBounds ?: return false
        if (readOnlyReferenceMode) return false
        if (selectedLassoPoints.size >= 3) {
            freeHandles.update(selectedLassoPoints)
            val index = freeHandles.hit(wx, wy, resources.displayMetrics.density/zoom)
            if (index < 0) return false
            resizeIndex = index
            return true
        }
        val hitR = max(28f, 36f / zoom)
        resizeLeft = wx < b.centerX()
        resizeTop = wy < b.centerY()
        return hypot(wx - (if (resizeLeft) b.left else b.right), wy - (if (resizeTop) b.top else b.bottom)) <= hitR
    }

    private fun hitTestAndSelectCard(wx: Float, wy: Float): VideoCard? {
        val hit = CardHitTester.hit(viewPage(), wx, wy, Paint(Paint.ANTI_ALIAS_FLAG)) ?: return null
        clearSelection()
        when (hit.kind) {
            CardKind.FORMULA -> selectedFormulaIds.add(hit.id)
            CardKind.TEXT -> selectedTextIds.add(hit.id)
            CardKind.VIDEO -> selectedVideoIds.add(hit.id)
            CardKind.GRAPH -> selectedGraphIds.add(hit.id)
            CardKind.GEOGEBRA -> selectedGgbIds.add(hit.id)
            CardKind.IMAGE -> selectedImageIds.add(hit.id)
        }
        recomputeSelectionBounds()
        listener?.onSelectionChanged(true)
        return hit.video
    }
    private fun handleHandOrCardTouch(event: MotionEvent) {
        val wp = screenToWorld(event.x, event.y, 0.5f, 0f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragDownScreenX = event.x
                dragDownScreenY = event.y
                pendingTapVideo = null
                if (hasSelection() && isNearResizeHandle(wp.x, wp.y)) {
                    transformSaved = false
                    isResizingSelection = true
                    richDrag=frameDrag(wp.x,wp.y,resizeLeft,resizeTop)
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    invalidate()
                    return
                }
                if (!onPaper(wp.x, wp.y)) {
                    clearSelection()
                    handleSingleFingerPan(event)
                    return
                }
                val b = selectionBounds
                if (b != null && b.contains(wp.x, wp.y)) {
                    transformSaved = false
                    isDraggingSelection = true
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    pendingTapVideo = viewPage().videos.firstOrNull { it.id in selectedVideoIds }
                    invalidate()
                    return
                }
                val tappedVideo = hitTestAndSelectCard(wp.x, wp.y)
                if (hasSelection()) {
                    transformSaved = false
                    isDraggingSelection = true
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    pendingTapVideo = tappedVideo
                    invalidate()
                    return
                }
                clearSelection()
                handleSingleFingerPan(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (isResizingSelection) {
                    val b = selectionBounds ?: return
                    val drag=richDrag
                    if(drag!=null) resizeFrame(drag,wp.x,wp.y) else scaleSelection(resizeFactor(wp.x, wp.y, b))
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    return
                }
                if (isDraggingSelection) {
                    val dx = wp.x - lastDragWorldX
                    val dy = wp.y - lastDragWorldY
                    moveSelectionBy(dx, dy)
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    invalidate()
                    return
                }
                handleSingleFingerPan(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isResizingSelection) {
                    isResizingSelection = false
                    notifyHistoryAndSave()
                    invalidate()
                    return
                }
                if (isDraggingSelection) {
                    isDraggingSelection = false
                    val moved = hypot((event.x - dragDownScreenX).toDouble(), (event.y - dragDownScreenY).toDouble())
                    val vid = pendingTapVideo
                    pendingTapVideo = null
                    if (vid != null && moved < 14.0) {
                        listener?.onVideoCardTapped(vid)
                    } else if (moved < 14.0) {
                        val now = android.os.SystemClock.uptimeMillis()
                        val tappedFormula = getSelectedFormulaCard()
                        val tappedText = getSelectedTextCard()
                        val tappedId = tappedFormula?.id ?: tappedText?.id
                        if (tappedId != null && tappedId == lastTapCardId && now - lastTapTimeMs < 360L) {
                            lastTapCardId = null
                            if (tappedFormula != null) listener?.onFormulaDoubleTapped(tappedFormula)
                            else if (tappedText != null) listener?.onTextDoubleTapped(tappedText)
                        } else {
                            lastTapCardId = tappedId
                            lastTapTimeMs = now
                        }
                    } else {
                        listener?.onDocumentMutated()
                    }
                    invalidate()
                    return
                }
                handleSingleFingerPan(event)
            }
        }
    }

    private fun handleLassoTouch(event: MotionEvent) {
        val wp = screenToWorld(event.x, event.y, 0.5f, 0f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hasSelection() && isNearResizeHandle(wp.x, wp.y)) {
                    transformSaved = false
                    isResizingSelection = true
                    richDrag=frameDrag(wp.x,wp.y,resizeLeft,resizeTop)
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    invalidate()
                    return
                }
                val b = selectionBounds
                if (b != null && b.contains(wp.x, wp.y)) {
                    transformSaved = false
                    isDraggingSelection = true
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                } else {
                    clearSelection()
                    lassoPathPoints.add(wp)
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (isResizingSelection) {
                    val b = selectionBounds ?: return
                    val drag=richDrag
                    if(drag!=null) resizeFrame(drag,wp.x,wp.y) else scaleSelection(resizeFactor(wp.x, wp.y, b))
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                } else if (isDraggingSelection) {
                    val dx = wp.x - lastDragWorldX
                    val dy = wp.y - lastDragWorldY
                    moveSelectionBy(dx, dy)
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                } else {
                    for (h in 0 until event.historySize) {
                        addLassoPoint(screenToWorld(event.getHistoricalX(h), event.getHistoricalY(h), 0.5f, 0f))
                    }
                    addLassoPoint(wp)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isResizingSelection) {
                    isResizingSelection = false
                    notifyHistoryAndSave()
                } else if (isDraggingSelection) {
                    isDraggingSelection = false
                    notifyHistoryAndSave()
                } else {
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) lassoPathPoints.clear()
                    else {
                        addLassoPoint(wp)
                        finalizeLassoSelection()
                    }
                }
                invalidate()
            }
        }
    }

    private fun selectionDelta(dx: Float, dy: Float): Pair<Float, Float> {
        val page = pageBoundary ?: return dx to dy
        val b = selectionBounds ?: return dx to dy
        if(singleFrame()!=null) {
            return dx.coerceIn(-b.left,max(-b.left,page.width-b.right)) to
                dy.coerceIn(-b.top,max(-b.top,page.height-b.bottom))
        }
        // Group selection decoration adds 10 world units on every side.
        val shiftX = page.translation(dx, b.left + 10f, b.right - 10f, page.width)
        val shiftY = page.translation(dy, b.top + 10f, b.bottom - 10f, page.height)
        if (b.width() <= page.width + 20f && b.height() <= page.height + 20f) return shiftX to shiftY

        // An oversized group may span both page edges. Keep each member reachable.
        val content = viewPage()
        fun misses(x: Float, y: Float, w: Float, h: Float) =
            x + shiftX >= page.width || y + shiftY >= page.height || x + shiftX + w <= 0 || y + shiftY + h <= 0
        if (content.geogebras.any { it.id in selectedGgbIds && misses(it.x,it.y,it.width,it.height) } ||
            content.images.any { it.id in selectedImageIds && misses(it.x,it.y,it.width,it.height) } ||
            content.videos.any { it.id in selectedVideoIds && misses(it.x,it.y,it.width,it.height) } ||
            content.graphs.any { it.id in selectedGraphIds && misses(it.x,it.y,it.width,it.height) }) return 0f to 0f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (item in content.formulas) if (item.id in selectedFormulaIds) {
            val (w,h) = NativeMathRenderer.measureFormula(item.latex, item.fontSize, paint)
            if (misses(item.x,item.y,w+44f,h+30f)) return 0f to 0f
        }
        for (item in content.texts) if (item.id in selectedTextIds) {
            val (w,h)=RichNoteCardRenderer.measureCard(item,paint)
            if (misses(item.x,item.y,w,h)) return 0f to 0f
        }
        for (stroke in content.strokes) if (stroke.id in selectedStrokeIds) {
            val shifted = stroke.points.mapTo(mutableListOf()) { it.copy(x=it.x+shiftX,y=it.y+shiftY) }
            if (!stroke.copy(points=shifted).isVisibleOnPage()) return 0f to 0f
        }
        return shiftX to shiftY
    }

    private fun moveSelectionBy(requestX: Float, requestY: Float) {
        staticPage.dirty(viewPage().id)
        val (dx, dy) = selectionDelta(requestX, requestY)
        if (dx == 0f && dy == 0f) return
        val page = viewPage()
        if (!transformSaved) {
            pushUndoSnapshot(page)
            transformSaved = true
        }
        freeHandles.invalidate()
        selection.translate(page, dx, dy, ownedMeshes)
        selectionBounds?.offset(dx, dy)
    }

    private fun addLassoPoint(sample: StrokePoint) {
        val last = lassoPathPoints.lastOrNull() ?: return
        val p = pageBoundary?.exit(lassoPathPoints.first(), sample) ?: sample
        if (lassoMode == LassoMode.RECTANGLE) {
            if (lassoPathPoints.size == 1) lassoPathPoints.add(p) else lassoPathPoints[1] = p
        } else if (hypot(last.x - p.x, last.y - p.y) * zoom >= 2f) lassoPathPoints.add(p)
    }

    private fun finalizeLassoSelection() {
        val first = lassoPathPoints.firstOrNull() ?: return
        val rectangle = lassoMode == LassoMode.RECTANGLE
        if (lassoPathPoints.size < (if (rectangle) 2 else 3) ||
            lassoPathPoints.all { hypot(it.x - first.x, it.y - first.y) * zoom < 7f }) {
            lassoPathPoints.clear()
            hitTestAndSelectCard(first.x, first.y)
            return
        }
        val region = LassoRegion(lassoPathPoints, rectangle)
        val page = viewPage()
        page.strokes.forEach { if (region.hits(it)) selectedStrokeIds.add(it.id) }
        val mp = Paint(Paint.ANTI_ALIAS_FLAG)
        page.formulas.forEach { f ->
            mp.textSize = f.fontSize
            val (w,h) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, mp)
            if (region.intersectsBox(f.x, f.y, f.x+w+44f, f.y+h+30f)) selectedFormulaIds.add(f.id)
        }
        page.texts.forEach { t ->
            val (w,h)=RichNoteCardRenderer.measureCard(t,mp)
            if (!t.isDeleted && region.intersectsBox(t.x,t.y,t.x+w,t.y+h)) selectedTextIds.add(t.id)
        }
        page.graphs.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedGraphIds.add(it.id) }
        page.videos.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedVideoIds.add(it.id) }
        page.images.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedImageIds.add(it.id) }
        page.geogebras.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedGgbIds.add(it.id) }

        recomputeSelectionBounds()
        freeHandles.invalidate()
        selectedLassoPoints.clear()
        if (!rectangle && selectionBounds != null && singleFrame()==null) selectedLassoPoints.addAll(lassoPathPoints)
        lassoPathPoints.clear()
        listener?.onSelectionChanged(selectionBounds != null)
    }

    private fun recomputeSelectionBounds() {
        val page = viewPage()
        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        fun include(x0: Float, y0: Float, x1: Float, y1: Float) {
            minX = min(minX, x0); minY = min(minY, y0); maxX = max(maxX, x1); maxY = max(maxY, y1)
        }
        page.strokes.filter { it.id in selectedStrokeIds }.forEach { s ->
            s.points.forEach { include(it.x, it.y, it.x, it.y) }
        }
        val mp = Paint(Paint.ANTI_ALIAS_FLAG)
        page.formulas.filter { it.id in selectedFormulaIds }.forEach { f ->
            mp.textSize = f.fontSize
            val (mw, mh) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, mp)
            include(f.x, f.y, f.x + mw + 44f, f.y + mh + 30f)
        }
        page.texts.filter { it.id in selectedTextIds }.forEach { t ->
            val (w,h)=RichNoteCardRenderer.measureCard(t,mp)
            include(t.x,t.y,t.x+w,t.y+h)
        }
        page.graphs.filter { it.id in selectedGraphIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }
        page.videos.filter { it.id in selectedVideoIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }
        page.images.filter { it.id in selectedImageIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }
        page.geogebras.filter { it.id in selectedGgbIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }

        if(singleFrame()!=null) {
            selectionBounds=RectF(minX,minY,maxX,maxY)
            return
        }
        selectionBounds = if (minX.isFinite()) RectF(minX - 10f, minY - 10f, maxX + 10f, maxY + 10f) else null
    }

    private var panOriginY = 0f
    private var pullStartX = 0f
    private var pullStartY = 0f
    private var pullLimit: Float? = null
    private var pullPercent = 0

    private fun stopPull() {
        pullLimit?.let { if (offsetY < it) { offsetY = it; onViewportChanged?.invoke() } }
        pullLimit = null
        if (pullPercent > 0) {
            pullPercent = 0
            listener?.onPagePull(0)
            invalidate()
        }
    }

    private fun handleSingleFingerPan(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPanning = true
                lastTouchX = event.x
                lastTouchY = event.y
                if (event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER &&
                    doc.mode == CanvasMode.A4_PAGED && doc.design.pullToAdd &&
                    panePage == null && doc.activePageIndex == doc.pages.lastIndex) {
                    panOriginY = offsetY
                    pullStartX = event.x
                    pullStartY = event.y
                    // Consume the remaining scroll distance before counting overscroll.
                    pullLimit = min(offsetY, height * .87f - A4_HEIGHT * zoom)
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
                    val dp = resources.displayMetrics.density
                    offsetY = max(raw, limit) - min(excess * .32f, 52f * dp)
                    val vertical = dy > kotlin.math.abs(event.x - pullStartX) * 1.25f
                    val progress = if (vertical && excess >= 12f * dp)
                        (excess * 100 / (96f * dp)).toInt().coerceAtMost(100) else 0
                    if (progress != pullPercent) {
                        pullPercent = progress
                        listener?.onPagePull(progress)
                    }
                }
                lastTouchX = event.x
                lastTouchY = event.y
                onViewportChanged?.invoke()
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val add = isPanning && event.actionMasked == MotionEvent.ACTION_UP &&
                    pullLimit != null && pullPercent == 100
                isPanning = false
                stopPull()
                invalidate()
                if (add) listener?.onPullReleased()
            }
        }
    }

    private fun handleTwoFingerGesture(event: MotionEvent) {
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
                onViewportChanged?.invoke()
                lastPinchDist = dist; lastPinchMidX = midX; lastPinchMidY = midY
                listener?.onZoomChanged((zoom * 100f).toInt())
                invalidate()
            }
            // Consume the remaining finger through UP, especially with text and eraser selected.
            MotionEvent.ACTION_POINTER_UP -> isPinching = true
            MotionEvent.ACTION_CANCEL -> isPinching = false
        }
    }

    private fun screenToWorld(sx: Float, sy: Float, pressure: Float, tilt: Float): StrokePoint {
        val p = if (activeTool == ToolType.PEN) 0.5f + (pressure - 0.5f) * penPressureSensitivity else pressure
        return StrokePoint((sx - offsetX) / zoom, (sy - offsetY) / zoom, p.coerceIn(0.08f, 1f),
            if (activeTool == ToolType.PENCIL && !pencilTiltShading) 0f else tilt)
    }

    private fun recordSamples(stroke: InkStroke, event: MotionEvent) {
        if (pipeline.recordSamples(stroke, event, pageBoundary, zoom, highlighterStraight, nativeWet, stylusPen)) {
            strokeEndedAtEdge = true
        }
    }

    private fun handleLaserTouch(event: MotionEvent) {
        val now = android.os.SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                hoverVisible = false
                val wp = screenToWorld(event.x, event.y, 0.5f, 0f)
                laserDown = true
                if (laserMode == LaserMode.DOT) laserTrail.clear()
                laserTrail.addLast(LaserSample(wp.x, wp.y, now, breakBefore = true))
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (laserMode == LaserMode.DOT) laserTrail.clear()
                else for (h in 0 until event.historySize) {
                    val hp = screenToWorld(event.getHistoricalX(0, h), event.getHistoricalY(0, h), 0.5f, 0f)
                    laserTrail.addLast(LaserSample(hp.x, hp.y, now, breakBefore = false))
                }
                val wp = screenToWorld(event.x, event.y, 0.5f, 0f)
                laserTrail.addLast(LaserSample(wp.x, wp.y, now, breakBefore = false))
                while (laserTrail.size > 360) laserTrail.removeFirst()
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                laserDown = false
                if (laserMode == LaserMode.DOT) laserTrail.clear()
                invalidate()
            }
        }
    }

    private fun renderLaserTrail(canvas: Canvas) {
        if (laserTrail.isEmpty()) return
        val now = android.os.SystemClock.uptimeMillis()
        val maxAge = laserDurationMs.coerceIn(400, 3500).toFloat()
        while (laserTrail.size > (if (laserDown) 1 else 0) && now - laserTrail.first().timeMs > maxAge) {
            laserTrail.removeFirst()
        }
        if (laserTrail.isEmpty()) return

        val baseR = Color.red(laserColor)
        val baseG = Color.green(laserColor)
        val baseB = Color.blue(laserColor)
        val beamW = laserRadius * 0.44f / zoom

        if (laserMode == LaserMode.TRAIL && laserTrail.size >= 2) {
            val list = laserTrail
            for (i in 1 until list.size) {
                val p0 = list[i - 1]
                val p1 = list[i]
                if (p1.breakBefore) continue
                val life = (1f - (now - p1.timeMs) / maxAge).coerceIn(0f, 1f)
                if (life <= 0.02f) continue

                laserHaloPaint.color = Color.argb((life * 92).toInt(), baseR, baseG, baseB)
                laserHaloPaint.strokeWidth = beamW * (2.6f * life + 0.6f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserHaloPaint)

                laserCorePaint.color = Color.argb((life * 225).toInt(), baseR, baseG, baseB)
                laserCorePaint.strokeWidth = beamW * (1.1f * life + 0.35f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserCorePaint)

                laserCorePaint.color = Color.argb((life * 245).toInt(), 255, 255, 255)
                laserCorePaint.strokeWidth = beamW * (0.42f * life + 0.15f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserCorePaint)
            }
        }

        // Bright glowing laser tip dot at the newest point
        val tip = laserTrail.last()
        val tipLife = if (laserDown) 1f else (1f - (now - tip.timeMs) / maxAge).coerceIn(0f, 1f)
        if (tipLife > 0.02f) {
            val dotR = laserRadius * (if (laserMode == LaserMode.DOT) 1f else 0.7f) / zoom
            laserDotPaint.color = Color.argb((tipLife * 75).toInt(), baseR, baseG, baseB)
            canvas.drawCircle(tip.x, tip.y, dotR * 1.9f, laserDotPaint)
            laserDotPaint.color = Color.argb((tipLife * 215).toInt(), baseR, baseG, baseB)
            canvas.drawCircle(tip.x, tip.y, dotR, laserDotPaint)
            laserDotPaint.color = Color.argb((tipLife * 255).toInt(), 255, 255, 255)
            canvas.drawCircle(tip.x, tip.y, dotR * 0.45f, laserDotPaint)
        }
        if (!laserDown || (laserMode == LaserMode.TRAIL && laserTrail.size > 1)) postInvalidateOnAnimation()
    }

    private fun applyPrecision(finish: Boolean) {
        val page = viewPage()
        precision?.publish(page, finish) {
            if (!eraserChanged) pushUndoSnapshot(page)
            eraserChanged = true
            staticPage.dirty(viewPage().id)
        }
        if (finish) precision = null
    }

    private fun eraseAtScreenPoint(sx: Float, sy: Float) {
        val steps = if (erasingNow) {
            kotlin.math.ceil(hypot(sx-hoverX, sy-hoverY) / eraserRadius.coerceAtLeast(1f)).toInt().coerceIn(1, 128)
        } else 1
        val page = viewPage()
        for (step in 1..steps) {
            val t = step.toFloat() / steps
            val x = (hoverX + t*(sx-hoverX) - offsetX)/zoom
            val y = (hoverY + t*(sy-hoverY) - offsetY)/zoom
            if (!onPaper(x, y)) continue
            val dx = if (erasingNow) (sx-hoverX) / (steps * zoom) else 0f
            val dy = if (erasingNow) (sy-hoverY) / (steps * zoom) else 0f
            if (!eraserHighlighterOnly && page.tapes.isNotEmpty()) {
                val mask = page.tapes.lastOrNull { x in it.x..it.x+it.width && y in it.y..it.y+it.height }
                if (mask != null) {
                    if (!eraserChanged) pushUndoSnapshot(page)
                    eraserChanged = true
                    page.tapes.remove(mask)
                    continue
                }
            }
            val eraser = InkEraser(x, y, eraserRadius / zoom, pageBoundary, x - dx, y - dy)
            if (eraserMode == EraserMode.PRECISION && JetpackInkBrushMapper.enabled) {
                if (precision == null) precision = PrecisionPass(page, eraserHighlighterOnly)
                precision?.add(eraser)
                continue
            }
            val iterator = page.strokes.listIterator()
            while (iterator.hasNext()) {
                val stroke = iterator.next()
                if (eraserHighlighterOnly && stroke.tool != ToolType.HIGHLIGHTER) continue
                val pieces = eraserCandidates.erase(eraser, stroke, eraserMode) ?: continue
                if (!eraserChanged) {
                    pushUndoSnapshot(page)
                    eraserChanged = true
                }
                staticPage.dirty(viewPage().id)
                JetpackInkMeshCache.evict(stroke.id)
                iterator.remove()
                pieces.forEach(iterator::add)
            }
        }
        applyPrecision(false)
        erasingNow = true
        hoverX = sx
        hoverY = sy
    }

    private fun pushUndoSnapshot(page: NotePage) = pushEdit(PageEdit.Snapshot(snapshotPage(page)))

    private fun pushEdit(edit: PageEdit) {
        undoStack.addLast(edit)
        if (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun notifyHistoryAndSave(appended: Boolean = false) {
        if (appended) {
            staticPage.appended(viewPage())
            if (staticPage.needsCompaction) {
                removeCallbacks(compactInk)
                postDelayed(compactInk, 500L)
            }
        } else staticPage.dirty(viewPage().id)
        listener?.onHistoryChanged(undoStack.isNotEmpty(), redoStack.isNotEmpty())
        if (appended) listener?.onStrokeAppended() else listener?.onDocumentMutated()
        invalidate()
    }

    private var ownedMeshes: InkMeshStore? = null
    internal val meshes: InkMeshStore?
        get() = ownedMeshes ?: if (isAttachedToWindow) {
            InkMeshStore.acquire(doc).also { ownedMeshes = it }
        } else null

    private fun releaseMeshes() {
        ownedMeshes?.let { InkMeshStore.release(doc, it) }
        ownedMeshes = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prefetchVisiblePages()
    }

    fun hasCachedBackground(page: NotePage) =
        pdfBgBitmap != null && pdfBgBitmap === staticPage.backgroundFor(page)

    private var prefetchJob: kotlinx.coroutines.Job? = null
    private val warmMissing = Runnable {
        if (isAttachedToWindow) prefetchVisiblePages(refreshProvisional = false)
    }

    private fun cancelPrefetch() {
        removeCallbacks(warmMissing)
        prefetchJob?.cancel()
        prefetchJob = null
    }

    fun trimPageCache() {
        cancelPrefetch()
        staticPage.clearAll()
    }

    fun invalidateCachedPage(id: String) {
        staticPage.dirty(id)
    }

    fun prefetchVisiblePages(refreshProvisional: Boolean = true) {
        cancelPrefetch()
        if (!JetpackInkMeshCache.enabled) return
        val current = viewPage()
        val index = if (panePage == null) doc.activePageIndex else doc.pages.indexOfFirst { it === current }
        if (index !in doc.pages.indices) return
        val pages = listOfNotNull(current, doc.pages.getOrNull(index + 1), doc.pages.getOrNull(index - 1))
        // A previous job may have filled the cache just before it was cancelled.
        if (refreshProvisional && staticPage.invalidateProvisional(current.id)) invalidate()
        val task = JetpackInkMeshCache.scoped(meshes ?: return) { JetpackInkMeshCache.prefetchPages(pages) { id ->
            if (staticPage.invalidateProvisional(id) && viewPage().id == id) invalidate()
        }
        }
        prefetchJob = task
        if (task == null && !refreshProvisional && staticPage.invalidateProvisional(current.id)) invalidate()
        // An edit may have missed the cache while a neighbour was warming.
        task?.invokeOnCompletion { cause ->
            if (cause == null) post {
                if (prefetchJob === task && isAttachedToWindow && staticPage.takeMiss()) {
                    post(warmMissing)
                }
            }
        }
    }

    private val staticPage = StaticPageCache()
    private val compactInk = Runnable {
        if (staticPage.needsCompaction && activeStroke == null && !erasingNow &&
            !isPinching && !isPanning && !isDraggingSelection && !isResizingSelection) {
            staticPage.dirty(viewPage().id)
            invalidate()
        }
    }
    private val renderStatic: (Canvas) -> Unit = ::drawCommitted
    private val badgeRect = RectF()
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lassoLoop = Path()
    private val hFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff0b57d0.toInt() }
    private val hStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE }

    fun invalidatePageContent() {
        eraserCandidates.clear()
        staticPage.dirty(viewPage().id)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelViewportAnimation()
        cancelHoldSnap()
        endPreview()
        removeCallbacks(compactInk)
        cancelPrefetch()
        releaseMeshes()
        staticPage.release()
        super.onDetachedFromWindow()
    }

    private fun drawCommitted(canvas: Canvas) {
        val theme = doc.paperTheme
        val page = viewPage()
        if (doc.mode == CanvasMode.A4_PAGED) {
            canvas.drawRoundRect(10f, 14f, A4_WIDTH + 10f, A4_HEIGHT + 14f, 8f, 8f, shadowPaint)
            renderPageToCanvas(canvas, page, theme, pdfBgBitmap, drawA4Bounds = true, drawMasks = false)
        } else {
            renderAllContent(canvas, page, theme)
        }

    }

    private fun drawOpenBadges(canvas: Canvas, page: NotePage) {
        if (page.geogebras.isNotEmpty()) {
            canvas.save()
            if (pageBoundary != null) canvas.clipRect(pageRect)
            val p = badgePaint
            for (card in page.geogebras) {
                if(card.isDeleted) continue
                val r = openRect(card, badgeRect)
                val scale = cardScale(card)
                p.color = 0xffe2ebff.toInt()
                canvas.drawRoundRect(r,22f*scale,22f*scale,p)
                p.color = 0xff2452a1.toInt()
                p.textSize = 19f * scale
                canvas.drawText("打开 GeoGebra ↗",r.left+14*scale,r.top+29*scale,p)
            }
            canvas.restore()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        onAudienceFrame?.invoke()
        val theme = doc.paperTheme
        canvas.drawColor(theme.deskColor)

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(zoom, zoom)

        if (doc.mode != CanvasMode.A4_PAGED) renderInfiniteGrid(canvas, theme)
        val page = viewPage()
        var deferred = 0
        val layer = jetpackInk
        if (layer != null && canvas.isHardwareAccelerated) {
            while (deferred < page.strokes.size && layer.awaiting(this, page.strokes[page.strokes.lastIndex - deferred])) deferred++
        }
        val owner = meshes
        if (owner == null) staticPage.draw(canvas, page, doc, pdfBgBitmap, renderStatic, deferred)
        else JetpackInkMeshCache.scoped(owner) {
            staticPage.draw(canvas, page, doc, pdfBgBitmap, renderStatic, deferred)
        }
        if (prefetchJob?.isActive != true && !isDraggingSelection && !isResizingSelection &&
            !erasingNow && staticPage.takeMiss()) {
            removeCallbacks(warmMissing)
            post(warmMissing)
        }
        drawOpenBadges(canvas, viewPage())
        if (!nativeWet || !canvas.isHardwareAccelerated) activeStroke?.let {
            val saved = canvas.save()
            if (pageBoundary != null) canvas.clipRect(pageRect)
            drawSingleStroke(canvas, it, predictedPoint)
            canvas.restoreToCount(saved)
        }

        remoteInk?.let { ink ->
            val token=canvas.save()
            if(pageBoundary!=null) canvas.clipRect(pageRect)
            ink.draw(canvas,viewPage().id,zoom)
            canvas.restoreToCount(token)
        }
        tape.draw(canvas)
        CanvasOverlayRenderer.drawSelection(canvas, lassoPathPoints, lassoMode, selectedLassoPoints,
            selectionBounds, zoom, readOnlyReferenceMode, lassoLoop, selBoxFill, lassoPaint, hFill, hStroke,
            freeHandles, resources.displayMetrics.density)
        renderLaserTrail(canvas)

        canvas.restore()

        // S Pen hover tip preview ring
        if (hoverVisible || erasingNow) {
            val erase = erasingNow || hoverEraser
            val tool = if (erase) ToolType.ERASER else activeTool
            val r = when (tool) {
                ToolType.LASER -> laserRadius * (if (laserMode == LaserMode.DOT) 1f else 0.7f)
                ToolType.LASSO, ToolType.HAND, ToolType.POINTER, ToolType.TEXT -> 5f
                else -> ToolSize.diameter(tool, activeWidth, penNibStyle, pencilGrade, highlighterWidth, eraserRadius, zoom) / 2
            }
            val color = if (erase) 0xFFDB3742.toInt() else if (tool == ToolType.LASER) laserColor else activeColor
            hoverRingPaint.color = color
            hoverRingPaint.strokeWidth = min(2.5f, r)
            hoverFillPaint.color = Color.argb(if (erase) 35 else 112, Color.red(color), Color.green(color), Color.blue(color))
            canvas.drawCircle(hoverX, hoverY, r, hoverFillPaint)
            canvas.drawCircle(hoverX, hoverY, r - hoverRingPaint.strokeWidth * .5f, hoverRingPaint)
        }
    }

    private fun renderInfiniteGrid(canvas: Canvas, theme: PaperTheme) {
        gridPaint.apply { color = theme.ruleColor; strokeWidth = 1f / zoom }
        val step = 64f
        val left = ((-offsetX) / zoom / step).toInt() * step - step
        val top = ((-offsetY) / zoom / step).toInt() * step - step
        val right = ((width - offsetX) / zoom) + step
        val bottom = ((height - offsetY) / zoom) + step
        var x = left; while (x <= right) { canvas.drawLine(x, top, x, bottom, gridPaint); x += step }
        var y = top; while (y <= bottom) { canvas.drawLine(left, y, right, y, gridPaint); y += step }
    }

    companion object {
        const val A4_WIDTH = 1240f
        const val A4_HEIGHT = 1754f
        private val a4Boundary = PageBoundary(A4_WIDTH, A4_HEIGHT)
        private val pageRect = RectF(0f, 0f, a4Boundary.width, a4Boundary.height)

        fun renderPageToCanvas(
            canvas: Canvas,
            page: NotePage,
            theme: PaperTheme,
            pdfBg: Bitmap?,
            drawA4Bounds: Boolean,
            drawMasks: Boolean = true
        ) {
            if (!drawA4Bounds) {
                renderAllContent(canvas, page, theme)
                if (drawMasks) page.tapes.forEach { drawTape(canvas,it) }
                return
            }
            val saved = canvas.save()
            try {
                canvas.clipRect(pageRect)
                val bgPaint = Paint().apply { color = theme.pageColor }
                canvas.drawRect(0f, 0f, A4_WIDTH, A4_HEIGHT, bgPaint)
                if (pdfBg != null && !pdfBg.isRecycled) {
                    canvas.drawBitmap(pdfBg, null, RectF(0f, 0f, A4_WIDTH, A4_HEIGHT), null)
                } else {
                    drawPaperTemplate(canvas, page.paperStyle, theme)
                }
                renderAllContent(canvas, page, theme)
                if (drawMasks) page.tapes.forEach { drawTape(canvas,it) }
            } finally {
                canvas.restoreToCount(saved)
            }
        }

        private fun drawPaperTemplate(canvas: Canvas, style: PaperStyle, theme: PaperTheme) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.ruleColor; strokeWidth = 1.4f }
            when (style) {
                PaperStyle.BLANK -> Unit
                PaperStyle.LINED -> {
                    var y = 120f; while (y < A4_HEIGHT - 80f) { canvas.drawLine(72f, y, A4_WIDTH - 72f, y, paint); y += 56f }
                }
                PaperStyle.GRID -> {
                    val step = 48f
                    var x = 64f; while (x <= A4_WIDTH - 64f) { canvas.drawLine(x, 64f, x, A4_HEIGHT - 64f, paint); x += step }
                    var y = 64f; while (y <= A4_HEIGHT - 64f) { canvas.drawLine(64f, y, A4_WIDTH - 64f, y, paint); y += step }
                }
                PaperStyle.DOT -> {
                    val step = 48f
                    var x = 72f
                    while (x <= A4_WIDTH - 72f) {
                        var y = 72f; while (y <= A4_HEIGHT - 72f) { canvas.drawCircle(x, y, 2.2f, paint); y += step }
                        x += step
                    }
                }
                PaperStyle.CORNELL -> {
                    canvas.drawLine(0f, 160f, A4_WIDTH, 160f, paint)
                    canvas.drawLine(340f, 160f, 340f, A4_HEIGHT - 220f, paint)
                    canvas.drawLine(0f, A4_HEIGHT - 220f, A4_WIDTH, A4_HEIGHT - 220f, paint)
                    var y = 216f; while (y < A4_HEIGHT - 230f) { canvas.drawLine(356f, y, A4_WIDTH - 56f, y, paint); y += 52f }
                }
            }
        }

        /**
         * Procedural 64x64 paper-tooth graphite grain shader (cached once, zero per-frame allocations).
         * Lets fine paper pores show through pencil strokes so Pencil looks unmistakably like matte
         * graphite rather than liquid fountain-pen ink.
         */
        private val graphiteGrainShader: BitmapShader by lazy {
            val size = 64
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(size * size)
            var seed = 0x5EED1234
            for (y in 0 until size) {
                for (x in 0 until size) {
                    seed = seed xor (seed shl 13)
                    seed = seed xor (seed ushr 17)
                    seed = seed xor (seed shl 5)
                    val n1 = (seed and 0xFF)
                    val ridge = ((x * 3 + y * 5) and 7) * 8
                    val tooth = ((n1 * 3 + ridge) / 4).coerceIn(0, 255)
                    val alpha = if (tooth < 52) tooth + 16 else (tooth + 62).coerceAtMost(255)
                    pixels[y * size + x] = Color.argb(alpha, 255, 255, 255)
                }
            }
            bmp.setPixels(pixels, 0, size, 0, 0, size, size)
            BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }

        // Export may run concurrently with the presenter. Scratch objects belong to the rendering thread.
        private class StrokeBrush {
            val paint = Paint()
            val fill = Paint()
            val rect = RectF()
            val path = Path()
            private var dashUnit = 0f
            private var dash: DashPathEffect? = null
            fun dashed(unit: Float): DashPathEffect {
                if (unit != dashUnit) {
                    dash = DashPathEffect(floatArrayOf(unit * 4, unit * 3), 0f)
                    dashUnit = unit
                }
                return dash!!
            }
            private var tint = 0
            private var filter: PorterDuffColorFilter? = null
            fun graphite(color: Int): PorterDuffColorFilter {
                if (filter == null || tint != color) {
                    filter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                    tint = color
                }
                return filter!!
            }
        }
        private val brushes = ThreadLocal.withInitial { StrokeBrush() }
        fun drawRemoteStroke(canvas: Canvas, stroke: InkStroke) {
            drawSingleStroke(canvas, stroke, null)
        }

        internal fun drawSingleStroke(canvas: Canvas, stroke: InkStroke, predicted: StrokePoint?, frontStart: Int? = null) {
            if (frontStart == null && predicted == null && JetpackInkMeshCache.draw(canvas, stroke)) return
            val brush = brushes.get()!!
            val pts = stroke.points
            if (pts.isEmpty()) return

            val paint = brush.paint.apply {
                reset()
                isAntiAlias = true
                color = stroke.color
                alpha = stroke.alpha
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = stroke.width
            }

            if (stroke.tool.isGeometry && pts.size >= 2) {
                val a = pts.first()
                val b = pts.last()
                if (stroke.dashed) {
                    val unit = stroke.width.coerceAtLeast(2f)
                    paint.pathEffect = brush.dashed(unit)
                }
                if (stroke.tool.canFill) {
                    val rect = brush.rect.apply { set(min(a.x,b.x), min(a.y,b.y), max(a.x,b.x), max(a.y,b.y)) }
                    val path = brush.path.apply {
                        rewind()
                        when (stroke.tool) {
                            ToolType.RECT -> addRect(rect, Path.Direction.CW)
                            ToolType.OVAL -> addOval(rect, Path.Direction.CW)
                            else -> {
                                moveTo(rect.centerX(), rect.top)
                                lineTo(rect.left, rect.bottom)
                                lineTo(rect.right, rect.bottom)
                                close()
                            }
                        }
                    }
                    if (stroke.filled) {
                        val fill = brush.fill.apply {
                            set(paint)
                            style = Paint.Style.FILL
                            pathEffect = null
                            alpha = stroke.alpha / 5
                        }
                        canvas.drawPath(path, fill)
                    }
                    canvas.drawPath(path, paint)
                } else {
                    // The renderer, lasso and eraser share the exact same arrowheads and axes.
                    for (edge in stroke.outlines()) {
                        if (edge.size == 3) paint.pathEffect = null
                        val path = brush.path.apply { rewind() }
                        path.moveTo(edge.first().x, edge.first().y)
                        for (i in 1 until edge.size) path.lineTo(edge[i].x, edge[i].y)
                        canvas.drawPath(path, paint)
                    }
                }
                return
            }

            if (pts.size == 1) {
                paint.style = Paint.Style.FILL
                if (stroke.tool == ToolType.PENCIL) {
                    paint.shader = graphiteGrainShader
                    paint.colorFilter = brush.graphite(stroke.color)
                }
                canvas.drawCircle(pts[0].x, pts[0].y, stroke.width * 0.5f, paint)
                return
            }

            if (stroke.tool == ToolType.HIGHLIGHTER) {
                paint.strokeCap = Paint.Cap.SQUARE
                val path = brush.path.apply { rewind(); moveTo(pts[0].x, pts[0].y) }
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]; val cur = pts[i]
                    path.quadTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                }
                val tail = predicted ?: pts.last()
                path.lineTo(tail.x, tail.y)
                canvas.drawPath(path, paint)
                return
            }

            // Authentic Graphite Pencil: paper-tooth grain texture + pressure darkness + S Pen tilt shading!
            if (stroke.tool == ToolType.PENCIL) {
                paint.shader = graphiteGrainShader
                paint.colorFilter = brush.graphite(stroke.color)
                val baseAlpha = stroke.alpha.coerceIn(70, 245)
                for (i in 1 until pts.size + (if (predicted == null) 0 else 1)) {
                    val p0 = pts[i - 1]
                    val p1 = pts.getOrNull(i) ?: predicted ?: break
                    val pressure = ((p0.pressure + p1.pressure) * 0.5f).coerceIn(0.12f, 1f)
                    val tilt = (p0.tilt + p1.tilt) * 0.5f
                    paint.strokeWidth = Graphite.width(stroke.width, pressure, tilt)
                    paint.alpha = Graphite.opacity(baseAlpha, pressure, tilt)
                    canvas.drawLine(p0.x, p0.y, p1.x, p1.y, paint)
                }
                return
            }

            // Crisp Liquid Ink Pen with distinct nib styles (FOUNTAIN / BALLPOINT / CALLIGRAPHY)
            val n = pts.size
            for (i in 1 until n) {
                val p0 = pts[i - 1]; val p1 = pts[i]
                val avgP = ((p0.pressure + p1.pressure) * 0.5f).coerceIn(0.15f, 1.0f)
                val dx = p1.x - p0.x
                val dy = p1.y - p0.y

                paint.strokeWidth = when (stroke.nibStyle) {
                    PenNibStyle.BALLPOINT -> stroke.width * (0.86f + 0.24f * avgP)
                    PenNibStyle.CALLIGRAPHY -> {
                        val angle = atan2(dy.toDouble(), dx.toDouble())
                        val nibFactor = abs(sin(angle - 0.70)).toFloat()
                        stroke.width * (0.34f + 1.32f * nibFactor) * (0.72f + 0.45f * avgP)
                    }
                    PenNibStyle.FOUNTAIN -> {
                        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                        val speedThin = (1f - (dist / 42f).coerceIn(0f, 0.28f))
                        val endTaper = when {
                            frontStart != null -> if (frontStart <= 1 && i == 1) 0.86f else 1f
                            i <= 2 && n > 6 -> 0.72f + 0.14f * i
                            i >= n - 2 && n > 6 -> 0.72f + 0.14f * (n - 1 - i)
                            else -> 1f
                        }
                        stroke.width * (0.32f + 1.18f * avgP) * speedThin * endTaper
                    }
                }
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, paint)
            }
            if (predicted != null) {
                val last = pts.last()
                val avgP = last.pressure.coerceIn(0.15f, 1.0f)
                paint.strokeWidth = when (stroke.nibStyle) {
                    PenNibStyle.BALLPOINT -> stroke.width * (0.86f + 0.24f * avgP)
                    PenNibStyle.CALLIGRAPHY -> stroke.width * (0.65f + 0.65f * avgP)
                    PenNibStyle.FOUNTAIN -> stroke.width * (0.32f + 1.18f * avgP)
                }
                canvas.drawLine(last.x, last.y, predicted.x, predicted.y, paint)
            }
        }
    }
}

object Graphite {
    private fun slant(tilt: Float) = (tilt - 0.34f).coerceIn(0f, 1.06f)

    fun width(base: Float, pressure: Float, tilt: Float) =
        base * (0.62f + 0.58f * pressure) * (1f + slant(tilt) * 3.2f)

    fun opacity(alpha: Int, pressure: Float, tilt: Float) =
        (alpha * (0.48f + 0.52f * pressure) * (1f - slant(tilt) * 0.45f)).toInt().coerceIn(32, 245)
}
