package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.snapshotPage
import android.content.Context
import android.graphics.Bitmap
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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.input.motionprediction.MotionEventPredictor
import com.mathboard.nativeapp.ink.PalmRejectionController
import com.mathboard.nativeapp.ink.SmartShapeRecognizer
import com.mathboard.nativeapp.rust.RustMathCore
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.FormulaCard
import com.mathboard.nativeapp.model.GraphCard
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

    internal var doc: NotebookDoc = NotebookDoc()
    internal var pdfBgBitmap: Bitmap? = null

    private val predictor: MotionEventPredictor? = try {
        MotionEventPredictor.newInstance(this)
    } catch (_: Throwable) {
        null
    }

    internal val viewport = CanvasViewportController(this) { doc }
    internal val zoom get() = viewport.zoom
    internal val offsetX get() = viewport.offsetX
    internal val offsetY get() = viewport.offsetY
    internal val referenceInset get() = viewport.referenceInset
    var onViewportChanged: (() -> Unit)? = null
    var onUserViewportGesture: (() -> Unit)? = null

    fun <T> readViewport(block: (Float, Float, Float, Int, Int) -> T): T =
        block(zoom, offsetX, offsetY, width, height)

    fun cancelViewportAnimation() = viewport.cancelViewportAnimation()
    fun animateViewport(scale: Float, x: Float, y: Float, animate: Boolean) =
        viewport.animateViewport(scale, x, y, animate)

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
        cards.selectionBounds?.let { tape.add(RectF(it).apply { inset(-8f,-8f) }) }
    }

    internal val pageBoundary get() = if (doc.mode == CanvasMode.A4_PAGED) a4Boundary else null
    internal fun onPaper(x: Float, y: Float) = pageBoundary?.contains(x, y) != false
    private var contactPage: NotePage? = null
    private var outsideDown = false
    private var strokeEndedAtEdge = false
    private val eraserCandidates = EraserCandidates()
    private val pipeline = StrokePipeline(viewport::screenToWorld) {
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
    internal var activeStroke: InkStroke? = null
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
    private val cards = CardInteractionController(this)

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
        viewport.stopPull()
        cancelHoldSnap()
        contactPage = null
        outsideDown = false
        activeStroke = null
        activeStrokeSnapped = false
        preSnapStroke = null
        predictedPoint = null
        strokeEndedAtEdge = false
        viewport.isPanning = false
        viewport.isPinching = false
        isSideButtonErasing = false
        erasingNow = false
        eraserChanged = false
        precision?.cancel()
        precision = null
        eraserCandidates.clear()
        cards.pendingTapVideo = null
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
            viewport.hasFittedOnce = false
            fitPageToView()
        }
        invalidate()
    }

    fun updatePdfBackground(pdfBitmap: Bitmap?) {
        staticPage.dirty(viewPage().id)
        pdfBgBitmap = pdfBitmap
        invalidate()
    }

    fun reserveReference(px: Float) = viewport.reserveReference(px)
    fun fitPageToView() = viewport.fitPageToView()
    fun resetZoom() = viewport.resetZoom()

    fun hasSelection(): Boolean = cards.hasSelection()
    fun hasSelectedHandwriting(): Boolean = cards.hasSelectedHandwriting()
    fun clearSelection() = cards.clearSelection()
    fun insertRichNoteCard(markdown:String) = cards.insertRichNoteCard(markdown)
    fun scaleSelection(factor: Float) = cards.scaleSelection(factor)
    fun getSelectedFormulaLatex(): String? = cards.getSelectedFormulaLatex()
    fun getSelectedFormulaCard(): FormulaCard? = cards.getSelectedFormulaCard()
    fun getSelectedTextCard(): TextCard? = cards.getSelectedTextCard()
    fun getSelectedVideoCard(): VideoCard? = cards.getSelectedVideoCard()
    fun getSelectedCardType(): String? = cards.getSelectedCardType()
    fun updateFormulaLatex(id: String, newLatex: String, bgColor: Int? = null) = cards.updateFormulaLatex(id, newLatex, bgColor)
    fun updateTextContent(id: String, newText: String) = cards.updateTextContent(id, newText)
    fun getSelectedOrRecentStrokes(): List<InkStroke> = cards.getSelectedOrRecentStrokes()
    fun replaceSelectedStrokesWithText(text: String) = cards.replaceSelectedStrokesWithText(text)
    fun insertTextNearStrokes(text: String) = cards.insertTextNearStrokes(text)
    fun replaceSelectedStrokesWithFormula(latex: String, bgColor: Int = Color.TRANSPARENT) = cards.replaceSelectedStrokesWithFormula(latex, bgColor)
    fun updateVideoCover(id: String, coverBase64: String) = cards.updateVideoCover(id, coverBase64)
    fun deleteSelection() = cards.deleteSelection()
    fun duplicateSelection() = cards.duplicateSelection()

    var panePage: NotePage? = null
    internal fun viewPage() = panePage ?: doc.currentPage()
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
    fun exportPagePayload() = cards.exportPagePayload()
    fun putGgb(card: GeoGebraCard, update: Boolean = false) = cards.putGgb(card, update)
    fun exportSelectionPayload(): SelectionPayload? = cards.exportSelectionPayload()
    fun importSelectionPayload(payload: SelectionPayload, whole: Boolean = false) = cards.importSelectionPayload(payload, whole)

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
        if (page.strokes.none { it.tool.isHandwriting && cards.visibleInk(it) }) return false
        pushUndoSnapshot(page)
        page.strokes.removeAll { it.tool.isHandwriting && cards.visibleInk(it) }
        clearSelection()
        notifyHistoryAndSave()
        return true
    }

    fun addTeachingFormula(latex: String) = cards.addTeachingFormula(latex)
    fun addFormulaCard(latex: String, bgColor: Int = Color.TRANSPARENT) = cards.addFormulaCard(latex, bgColor)
    fun addTextCard(worldX: Float, worldY: Float, text: String) = cards.addTextCard(worldX, worldY, text)
    fun selectedGraph() = cards.selectedGraph()
    fun saveGraph(card: GraphCard) = cards.saveGraph(card)
    fun addVideoCard(card: VideoCard) = cards.addVideoCard(card)
    fun addImageCard(base64Png: String, width: Float = 460f, height: Float = 320f) = cards.addImageCard(base64Png, width, height)
    fun insertReference(png:String, aspect:Float, panelLeft:Float, panelRight:Float) = cards.insertReference(png, aspect, panelLeft, panelRight)
    fun referenceTarget() = cards.referenceTarget()

    var onAudienceFrame: (() -> Unit)? = null
    private val capture = CanvasCapture(this, cards)
    fun drawAudience(c:Canvas,w:Float,h:Float,policy:com.mathboard.nativeapp.feature.presentation.ViewportPolicy) = capture.drawAudience(c, w, h, policy)
    fun exportCurrentPageBitmap(): Bitmap = capture.exportCurrentPageBitmap()
    fun captureForAssistant(selectionOnly: Boolean): Bitmap? = capture.captureForAssistant(selectionOnly)
    fun exportSelectionOrPageBitmap(): Bitmap = capture.exportSelectionOrPageBitmap()
    fun exportInkOnlyForOcrBitmap(): Bitmap = capture.exportInkOnlyForOcrBitmap()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if ((!viewport.hasFittedOnce || w != oldw) && w > 0 && h > 0) fitPageToView()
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
                viewport.handleTwoFingerGesture(event)
            }
            invalidate()
            return true
        }
        if (action != MotionEvent.ACTION_MOVE && !(nativeWet && action == MotionEvent.ACTION_UP)) endPreview()
        // The original DOWN is already on the canvas. Dismiss chrome without consuming or replaying it.
        if (action == MotionEvent.ACTION_DOWN) {
            predicting = false
            viewport.stopPull()
            viewport.isPanning = false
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
            viewport.isPanning = false
            invalidate()
            cards.lassoPathPoints.clear()
            applyPrecision(true)
            if (eraserChanged) notifyHistoryAndSave()
            eraserChanged = false
            eraserCandidates.clear()
            if (cards.isDraggingSelection || cards.isResizingSelection) notifyHistoryAndSave()
            cards.isDraggingSelection = false
            cards.isResizingSelection = false
            erasingNow = false
            viewport.stopPull()
            viewport.handleTwoFingerGesture(event)
            return true
        }
        if (viewport.isPinching && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            viewport.isPinching = false
            return true
        }
        if (viewport.isPinching) return true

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
                val p = viewport.screenToWorld(event.x,event.y,.5f,0f)
                if (openRect(it, badgeRect).contains(p.x,p.y)) listener?.onGeoGebraCardTapped(it)
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) opening = null
            return true
        }
        if (cards.fingerResizesCard(event)) {
            cards.handleLassoTouch(event)
            return true
        }
        when (inputRouter.route(event, activeTool, readOnlyReferenceMode)) {
            InputRouter.Target.LASSO -> {
                if (action == MotionEvent.ACTION_DOWN) clearSelection()
                cards.handleLassoTouch(event)
                return true
            }
            InputRouter.Target.CARD -> { cards.handleHandOrCardTouch(event); return true }
            InputRouter.Target.PAN -> { viewport.handleSingleFingerPan(event); return true }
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
            cards.handleHandOrCardTouch(event)
            return true
        }

        if (effectiveTool == ToolType.HAND) {
            viewport.handleSingleFingerPan(event)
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
            val start = viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
            outsideDown = !onPaper(start.x, start.y) && effectiveTool != ToolType.ERASER &&
                !(effectiveTool == ToolType.LASSO && cards.isNearResizeHandle(start.x, start.y))
        }
        if (outsideDown) {
            if (!isStylus) viewport.handleSingleFingerPan(event)
            return true
        }

        // 3. Text insert tool
        if (effectiveTool == ToolType.TEXT) {
            if (action == MotionEvent.ACTION_UP) {
                val wp = viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
                if (onPaper(wp.x, wp.y)) listener?.onRequestTextInsert(wp.x, wp.y)
            }
            return true
        }

        // 4. Lasso selection & drag tool
        if (effectiveTool == ToolType.LASSO) {
            cards.handleLassoTouch(event)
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
                val wp = viewport.screenToWorld(event.x, event.y, event.getPressure(0), event.getAxisValue(MotionEvent.AXIS_TILT, 0))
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
                val wp = viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
                laserDown = true
                if (laserMode == LaserMode.DOT) laserTrail.clear()
                laserTrail.addLast(LaserSample(wp.x, wp.y, now, breakBefore = true))
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (laserMode == LaserMode.DOT) laserTrail.clear()
                else for (h in 0 until event.historySize) {
                    val hp = viewport.screenToWorld(event.getHistoricalX(0, h), event.getHistoricalY(0, h), 0.5f, 0f)
                    laserTrail.addLast(LaserSample(hp.x, hp.y, now, breakBefore = false))
                }
                val wp = viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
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

    internal fun renderLaserTrail(canvas: Canvas) {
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

    internal fun pushUndoSnapshot(page: NotePage) = pushEdit(PageEdit.Snapshot(snapshotPage(page)))

    private fun pushEdit(edit: PageEdit) {
        undoStack.addLast(edit)
        if (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
    }

    internal fun notifyHistoryAndSave(appended: Boolean = false) {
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

    internal var ownedMeshes: InkMeshStore? = null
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

    internal val staticPage = StaticPageCache()
    private val compactInk = Runnable {
        if (staticPage.needsCompaction && activeStroke == null && !erasingNow &&
            !viewport.isPinching && !viewport.isPanning && !cards.isDraggingSelection && !cards.isResizingSelection) {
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
        if (prefetchJob?.isActive != true && !cards.isDraggingSelection && !cards.isResizingSelection &&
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
        CanvasOverlayRenderer.drawSelection(canvas, cards.lassoPathPoints, lassoMode, cards.selectedLassoPoints,
            cards.selectionBounds, zoom, readOnlyReferenceMode, lassoLoop, selBoxFill, lassoPaint, hFill, hStroke,
            cards.freeHandles, resources.displayMetrics.density)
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
        internal val pageRect = RectF(0f, 0f, a4Boundary.width, a4Boundary.height)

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
