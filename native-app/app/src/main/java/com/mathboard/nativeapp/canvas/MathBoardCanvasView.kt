package com.mathboard.nativeapp.canvas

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
    private var hasFittedOnce: Boolean = false

    // Active stroke / lasso / drag state
    private val pageBoundary get() = if (doc.mode == CanvasMode.A4_PAGED) a4Boundary else null
    private fun onPaper(x: Float, y: Float) = pageBoundary?.contains(x, y) != false
    private var contactPage: NotePage? = null
    private var outsideDown = false
    private var strokeEndedAtEdge = false
    private var eraserChanged = false
    private var activeStroke: InkStroke? = null
    private var activeStrokeSnapped: Boolean = false
    private var preSnapStroke: InkStroke? = null
    private var holdAnchorX: Float = 0f
    private var holdAnchorY: Float = 0f
    private val holdSnapRunnable = Runnable {
        val st = activeStroke ?: return@Runnable
        if (!autoStraightenLine || activeStrokeSnapped) return@Runnable
        if (st.tool != ToolType.PEN && st.tool != ToolType.PENCIL) return@Runnable
        val recognized = SmartShapeRecognizer.recognize(st.points) ?: return@Runnable
        if (recognized.points.any { !onPaper(it.x,it.y) }) return@Runnable
        preSnapStroke = st.copy(points = st.points.toMutableList())
        st.points.clear()
        st.points.addAll(recognized.points)
        activeStrokeSnapped = true
        predictedPoint = null
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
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
    private val selectedStrokeIds = mutableSetOf<String>()
    private val selectedFormulaIds = mutableSetOf<String>()
    private val selectedTextIds = mutableSetOf<String>()
    private val selectedGraphIds = mutableSetOf<String>()
    private val selectedVideoIds = mutableSetOf<String>()
    private val selectedImageIds = mutableSetOf<String>()
    private val selectedGgbIds = mutableSetOf<String>()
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
    private val undoStack = ArrayDeque<NotePage>()
    private val redoStack = ArrayDeque<NotePage>()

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
        stopPull()
        removeCallbacks(holdSnapRunnable)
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
        resetContact()
        doc = document
        pdfBgBitmap = pdfBitmap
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
        pdfBgBitmap = pdfBitmap
        invalidate()
    }

    private var referenceInset = 0f
    internal fun reserveReference(px:Float) {
        if (px == referenceInset) return
        offsetX += (px-referenceInset)/2f
        referenceInset=px
        invalidate()
    }

    fun fitPageToView() {
        if (width <= 0 || height <= 0) return
        val marginX = width * 0.06f
        val marginY = height * 0.13f
        val availW = (width - referenceInset - marginX * 2f).coerceAtLeast(200f)
        val availH = (height - marginY * 2f).coerceAtLeast(200f)
        zoom = min(availW / A4_WIDTH, availH / A4_HEIGHT).coerceIn(0.35f, 2.5f)
        offsetX = (width + referenceInset - A4_WIDTH * zoom) / 2f
        offsetY = (height - A4_HEIGHT * zoom) / 2f
        hasFittedOnce = true
        listener?.onZoomChanged((zoom * 100f).toInt())
        invalidate()
    }

    fun resetZoom() = fitPageToView()

    fun hasSelection(): Boolean = selectionBounds != null

    fun clearSelection() {
        lassoPathPoints.clear()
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

    fun scaleSelection(factor: Float) {
        if (readOnlyReferenceMode) return
        if (!hasSelection() || !factor.isFinite() || factor <= 0f) return
        val page = viewPage()
        val bounds = selectionBounds ?: return
        val pivotX = if (isResizingSelection && resizeLeft) bounds.right else bounds.left
        val pivotY = if (isResizingSelection && resizeTop) bounds.bottom else bounds.top
        fun sx(x: Float) = pivotX + (x-pivotX)*factor
        fun sy(y: Float) = pivotY + (y-pivotY)*factor
        if (pageBoundary != null && factor > 1f &&
            (sx(bounds.left) < min(0f,bounds.left) || sy(bounds.top) < min(0f,bounds.top) ||
             sx(bounds.right) > max(A4_WIDTH,bounds.right) || sy(bounds.bottom) > max(A4_HEIGHT,bounds.bottom))) return
        // Reject a resize that would
        // send any previously visible stroke completely off the page.
        if (pageBoundary != null && selectedStrokeIds.isNotEmpty()) {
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
            it.width = (it.width * factor).coerceIn(240f, 1200f)
            it.height = (it.height * factor).coerceIn(160f, 1000f)
        }
        if (selectedStrokeIds.isNotEmpty()) {
            page.strokes.forEachIndexed { i, stroke ->
                if (stroke.id in selectedStrokeIds) {
                    val points = stroke.points.mapTo(mutableListOf()) { p ->
                        p.copy(x = sx(p.x), y = sy(p.y))
                    }
                    page.strokes[i] = stroke.copy(points = points, width = (stroke.width * factor).coerceIn(0.2f, 128f))
                }
            }
        }
        page.images.filter { it.id in selectedImageIds }.forEach { im ->
            im.x = sx(im.x)
            im.y = sy(im.y)
            im.width = (im.width * factor).coerceIn(100f, 1600f)
            im.height = (im.height * factor).coerceIn(80f, 1600f)
        }
        page.graphs.filter { it.id in selectedGraphIds }.forEach { g ->
            g.x = sx(g.x)
            g.y = sy(g.y)
            g.width = (g.width * factor).coerceIn(220f, 1200f)
            g.height = (g.height * factor).coerceIn(180f, 1000f)
        }
        page.videos.filter { it.id in selectedVideoIds }.forEach { v ->
            v.x = sx(v.x)
            v.y = sy(v.y)
            v.width = (v.width * factor).coerceIn(200f, 1000f)
            v.height = (v.height * factor).coerceIn(130f, 700f)
        }
        page.formulas.filter { it.id in selectedFormulaIds }.forEach { f ->
            f.x = sx(f.x)
            f.y = sy(f.y)
            f.fontSize = (f.fontSize * factor).coerceIn(18f, 96f)
        }
        page.texts.filter { it.id in selectedTextIds }.forEach { t ->
            t.x = sx(t.x)
            t.y = sy(t.y)
            t.fontSize = (t.fontSize * factor).coerceIn(16f, 96f)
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

    internal var panePage: NotePage? = null
    private fun viewPage() = panePage ?: doc.currentPage()
    internal fun syncFocus() {
        listener?.onHistoryChanged(undoStack.isNotEmpty(),redoStack.isNotEmpty())
        listener?.onSelectionChanged(hasSelection())
        listener?.onZoomChanged((zoom*100).toInt())
    }
    internal fun historyGgbKeys() = (undoStack + redoStack).flatMap { it.geogebras }.map { it.ggbFileName }.toSet()

    internal fun invalidatePeerHistory() {
        undoStack.clear()
        redoStack.clear()
        clearSelection()
    }
    internal var readOnlyReferenceMode = false
    internal fun exportPagePayload() = SelectionPayload.fromPage(viewPage(),
        SelectionPayload.Bounds(0f,0f,A4_WIDTH,A4_HEIGHT))

    internal fun putGgb(card: GeoGebraCard, update: Boolean = false) {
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

    internal fun exportSelectionPayload(): SelectionPayload? {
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

    internal fun importSelectionPayload(payload: SelectionPayload, whole: Boolean = false) {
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
        redoStack.addLast(snapshotPage(page))
        restorePage(page, undoStack.removeLast())
        clearSelection()
        notifyHistoryAndSave()
    }

    fun redo() {
        if (readOnlyReferenceMode) return
        if (redoStack.isEmpty()) return
        val page = viewPage()
        undoStack.addLast(snapshotPage(page))
        restorePage(page, redoStack.removeLast())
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

    internal fun insertReference(png:String, aspect:Float, left:Float) {
        if (readOnlyReferenceMode) return
        val w = minOf(620f, 800f*aspect, (width-left)*.75f/zoom, height*.7f*aspect/zoom)
        if (w <= 0) return
        val h = w/aspect
        val x = ((width+left)/2-offsetX)/zoom-w/2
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

    internal fun referenceTarget() = viewPage()
    internal var onAudienceFrame: (() -> Unit)? = null
    internal fun drawAudience(c:Canvas,w:Float,h:Float,policy:com.mathboard.nativeapp.feature.presentation.ViewportPolicy) {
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
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (event.pointerCount <= 0) return super.onHoverEvent(event)
        val toolType = event.getToolType(0)
        if (!PalmRejectionController.isStylusTool(toolType)) return super.onHoverEvent(event)

        palmRejection.onHoverEvent(event.actionMasked, toolType, event.eventTime)
        hoverEraser = PalmRejectionController.isSideButtonErase(event.buttonState, toolType) || activeTool == ToolType.ERASER

        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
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
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.pointerCount <= 0) return false
        val action = event.actionMasked
        // The original DOWN is already on the canvas. Dismiss chrome without consuming or replaying it.
        if (action == MotionEvent.ACTION_DOWN) {
            stopPull()
            isPanning = false
            listener?.onCanvasContact()
            contactPage = viewPage()
            outsideDown = false
            strokeEndedAtEdge = false
            eraserChanged = false
        } else if (contactPage !== viewPage()) {
            resetContact()
            return true
        }
        val primaryTool = event.getToolType(0)
        if (event.pointerCount > 1) opening = null

        // 1. Two-finger pinch-zoom & pan
        if (event.pointerCount >= 2 && primaryTool == MotionEvent.TOOL_TYPE_FINGER) {
            removeCallbacks(holdSnapRunnable)
            activeStroke = null
            predictedPoint = null
            isPanning = false
            invalidate()
            lassoPathPoints.clear()
            if (eraserChanged) notifyHistoryAndSave()
            eraserChanged = false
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
            val p = screenToWorld(event.x,event.y,.5f,0f)
            opening = viewPage().geogebras.lastOrNull {
                onPaper(p.x,p.y) && openRect(it).contains(p.x,p.y)
            }
        }
        opening?.let {
            if (action == MotionEvent.ACTION_UP) {
                val p = screenToWorld(event.x,event.y,.5f,0f)
                if (openRect(it).contains(p.x,p.y)) listener?.onGeoGebraCardTapped(it)
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) opening = null
            return true
        }
        if (readOnlyReferenceMode) {
            if (activeTool == ToolType.LASSO && (primaryTool != MotionEvent.TOOL_TYPE_FINGER || !palmRejection.stylusOnlyWriting)) {
                if (action == MotionEvent.ACTION_DOWN) clearSelection()
                handleLassoTouch(event)
            } else handleSingleFingerPan(event)
            return true
        }

        // 2. Pointer (select/move cards) & Hand (pure canvas pan) & Pencil Mode (stylus-only writing, finger pans)
        val isStylus = PalmRejectionController.isStylusTool(primaryTool)
        if (!isStylus) {
            if (activeTool == ToolType.POINTER) {
                handleHandOrCardTouch(event)
                return true
            }
            if (activeTool == ToolType.HAND) {
                handleSingleFingerPan(event)
                return true
            }
            val rejectPalm = palmRejection.shouldRejectFingerDraw(primaryTool, event.pointerCount, event.eventTime, event.getTouchMajor(0))
            if (rejectPalm) {
                if (!palmRejection.isStylusHovering && !palmRejection.isStylusDown && event.getTouchMajor(0) <= 44f) {
                    handleSingleFingerPan(event)
                }
                return true
            }
        } else {
            palmRejection.onStylusTouchState(action, event.eventTime)
        }

        val sideErase = isStylus && PalmRejectionController.isSideButtonErase(event.buttonState, primaryTool)
        val effectiveTool = if (sideErase || (isSideButtonErasing && action != MotionEvent.ACTION_DOWN)) ToolType.ERASER else activeTool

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

        predictor?.record(event)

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
                activeStroke = InkStroke(
                    tool = effectiveTool,
                    color = activeColor,
                    width = strokeWidth,
                    alpha = alpha,
                    nibStyle = penNibStyle,
                    dashed = effectiveTool.isGeometry && shapeDashed,
                    filled = effectiveTool.canFill && shapeFilled,
                    doubleArrow = effectiveTool == ToolType.ARROW && doubleArrow,
                    points = mutableListOf(wp)
                )
                activeStrokeSnapped = false
                preSnapStroke = null
                holdAnchorX = event.x
                holdAnchorY = event.y
                removeCallbacks(holdSnapRunnable)
                predictedPoint = null
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (effectiveTool == ToolType.ERASER || isSideButtonErasing) {
                    for (h in 0 until event.historySize) {
                        eraseAtScreenPoint(event.getHistoricalX(0, h), event.getHistoricalY(0, h))
                    }
                    eraseAtScreenPoint(event.x, event.y)
                    invalidate()
                    return true
                }
                val stroke = activeStroke ?: return true
                if (activeStrokeSnapped || strokeEndedAtEdge) return true
                val cur = recordSamples(stroke, event)
                if (strokeEndedAtEdge || stroke.tool.isGeometry ||
                    (stroke.tool == ToolType.HIGHLIGHTER && highlighterStraight)) {
                    invalidate()
                    return true
                }

                // Hold-to-Snap 360ms stationary detection for Circle/Ellipse/Triangle/Rectangle/Line
                if (stroke.tool != ToolType.HIGHLIGHTER && autoStraightenLine && stroke.points.size >= 8) {
                    if (hypot((event.x - holdAnchorX).toDouble(), (event.y - holdAnchorY).toDouble()) > 12.0) {
                        holdAnchorX = event.x
                        holdAnchorY = event.y
                        removeCallbacks(holdSnapRunnable)
                        postDelayed(holdSnapRunnable, 360L)
                    }
                }

                predictedPoint = null
                val predEvent = runCatching { predictor?.predict() }.getOrNull()
                if (predEvent != null) {
                    try {
                        if (predEvent.pointerCount > 0) {
                            val px = predEvent.getX(0)
                            val py = predEvent.getY(0)
                            if (hypot((px - event.x).toDouble(), (py - event.y).toDouble()) < 110.0) {
                                predictedPoint = cur.copy(x = (px - offsetX) / zoom, y = (py - offsetY) / zoom)
                            }
                        }
                    } finally {
                        predEvent.recycle()
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                removeCallbacks(holdSnapRunnable)
                if (effectiveTool == ToolType.ERASER || isSideButtonErasing) {
                    eraseAtScreenPoint(event.x, event.y)
                    isSideButtonErasing = false
                    erasingNow = false
                    if (eraserChanged) notifyHistoryAndSave() else invalidate()
                    eraserChanged = false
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
                    // Rust zero-GC stroke smoothing for Pen (keep raw tilt & micro-grain points for Pencil!)
                    if (!wasSnapped && stroke.tool == ToolType.PEN && stroke.points.size >= 3) {
                        val fitted = RustMathCore.smoothStroke(
                            stroke.points,
                            autoStraightenLine
                        )
                        if (fitted.all { onPaper(it.x, it.y) }) stroke = stroke.copy(points = fitted.toMutableList())
                    }
                    val page = viewPage()
                    pushUndoSnapshot(page)
                    if (wasSnapped && originalStroke != null) {
                        page.strokes.add(originalStroke)
                        pushUndoSnapshot(page)
                        page.strokes.removeAt(page.strokes.lastIndex)
                    }
                    page.strokes.add(stroke)
                    notifyHistoryAndSave()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(holdSnapRunnable)
                activeStroke = null
                activeStrokeSnapped = false
                preSnapStroke = null
                predictedPoint = null
                isSideButtonErasing = false
                erasingNow = false
                if (eraserChanged) notifyHistoryAndSave()
                eraserChanged = false
                invalidate()
                return true
            }
        }
        return true
    }

    private var resizeLeft = false
    private var resizeTop = false

    private fun resizeFactor(x: Float, y: Float, bounds: RectF): Float {
        val dx = (x-lastDragWorldX) * (if (resizeLeft) -1 else 1)
        val dy = (y-lastDragWorldY) * (if (resizeTop) -1 else 1)
        val w = bounds.width()
        val h = bounds.height()
        return (1f + (dx*w + dy*h) / max(1f,w*w+h*h)).coerceIn(.85f,1.18f)
    }

    private fun isNearResizeHandle(wx: Float, wy: Float): Boolean {
        val b = selectionBounds ?: return false
        val hitR = max(28f, 34f / zoom)
        resizeLeft = wx < b.centerX()
        resizeTop = wy < b.centerY()
        return hypot(wx - (if (resizeLeft) b.left else b.right), wy - (if (resizeTop) b.top else b.bottom)) <= hitR
    }

    private fun hitTestAndSelectCard(wx: Float, wy: Float): VideoCard? {
        val page = viewPage()
        val mathPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        page.formulas.lastOrNull { f ->
            mathPaint.textSize = f.fontSize
            val (mw, mh) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, mathPaint)
            wx in f.x..(f.x + mw + 44f) && wy in f.y..(f.y + mh + 30f)
        }?.let { f ->
            clearSelection()
            selectedFormulaIds.add(f.id)
            recomputeSelectionBounds()
            listener?.onSelectionChanged(true)
            return null
        }
        page.texts.lastOrNull { t ->
            val lines = t.text.split("\n")
            val tw = max(120f, (lines.maxOfOrNull { it.length } ?: 6) * t.fontSize * 0.65f)
            val th = max(44f, lines.size * t.fontSize * 1.35f)
            wx in (t.x - 10f)..(t.x + tw + 16f) && wy in (t.y - 8f)..(t.y + th + 12f)
        }?.let { t ->
            clearSelection()
            selectedTextIds.add(t.id)
            recomputeSelectionBounds()
            listener?.onSelectionChanged(true)
            return null
        }
        page.videos.lastOrNull { v ->
            wx in v.x..(v.x + v.width) && wy in v.y..(v.y + v.height)
        }?.let { v ->
            clearSelection()
            selectedVideoIds.add(v.id)
            recomputeSelectionBounds()
            listener?.onSelectionChanged(true)
            return v
        }
        page.graphs.lastOrNull { g ->
            wx in g.x..(g.x + g.width) && wy in g.y..(g.y + g.height)
        }?.let { g ->
            clearSelection()
            selectedGraphIds.add(g.id)
            recomputeSelectionBounds()
            listener?.onSelectionChanged(true)
            return null
        }
        page.geogebras.lastOrNull { wx in it.x..it.x+it.width && wy in it.y..it.y+it.height }?.let {
            clearSelection()
            selectedGgbIds.add(it.id)
            recomputeSelectionBounds()
            listener?.onSelectionChanged(true)
            return null
        }
        page.images.lastOrNull { im ->
            wx in im.x..(im.x + im.width) && wy in im.y..(im.y + im.height)
        }?.let { im ->
            clearSelection()
            selectedImageIds.add(im.id)
            recomputeSelectionBounds()
            listener?.onSelectionChanged(true)
            return null
        }
        return null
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
                    scaleSelection(resizeFactor(wp.x, wp.y, b))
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
                    scaleSelection(resizeFactor(wp.x, wp.y, b))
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
        // Selection decoration adds 10 world units on every side.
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
            paint.textSize = item.fontSize
            val lines = item.text.lines()
            if (misses(item.x,item.y,lines.maxOf { paint.measureText(it) },lines.size*item.fontSize*1.35f)) return 0f to 0f
        }
        for (stroke in content.strokes) if (stroke.id in selectedStrokeIds) {
            val shifted = stroke.points.mapTo(mutableListOf()) { it.copy(x=it.x+shiftX,y=it.y+shiftY) }
            if (!stroke.copy(points=shifted).isVisibleOnPage()) return 0f to 0f
        }
        return shiftX to shiftY
    }

    private fun moveSelectionBy(requestX: Float, requestY: Float) {
        val (dx, dy) = selectionDelta(requestX, requestY)
        if (dx == 0f && dy == 0f) return
        val page = viewPage()
        if (!transformSaved) {
            pushUndoSnapshot(page)
            transformSaved = true
        }
        page.strokes.filter { it.id in selectedStrokeIds }.forEach { s ->
            for (i in s.points.indices) {
                val p = s.points[i]
                s.points[i] = p.copy(x = p.x + dx, y = p.y + dy)
            }
        }
        page.formulas.filter { it.id in selectedFormulaIds }.forEach { it.x += dx; it.y += dy }
        page.texts.filter { it.id in selectedTextIds }.forEach { it.x += dx; it.y += dy }
        page.graphs.filter { it.id in selectedGraphIds }.forEach { it.x += dx; it.y += dy }
        page.videos.filter { it.id in selectedVideoIds }.forEach { it.x += dx; it.y += dy }
        page.images.filter { it.id in selectedImageIds }.forEach { it.x += dx; it.y += dy }
        page.geogebras.filter { it.id in selectedGgbIds }.forEach { it.x += dx; it.y += dy }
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
            mp.textSize = t.fontSize
            val lines = t.text.lines()
            val w = lines.maxOf { mp.measureText(it) }
            if (region.intersectsBox(t.x, t.y, t.x+w, t.y+lines.size*t.fontSize*1.35f)) selectedTextIds.add(t.id)
        }
        page.graphs.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedGraphIds.add(it.id) }
        page.videos.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedVideoIds.add(it.id) }
        page.images.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedImageIds.add(it.id) }
        page.geogebras.forEach { if (region.intersectsBox(it.x,it.y,it.x+it.width,it.y+it.height)) selectedGgbIds.add(it.id) }

        lassoPathPoints.clear()
        recomputeSelectionBounds()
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
            mp.textSize = t.fontSize
            val lines = t.text.lines()
            include(t.x, t.y, t.x + lines.maxOf { mp.measureText(it) }, t.y + lines.size * t.fontSize * 1.35f)
        }
        page.graphs.filter { it.id in selectedGraphIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }
        page.videos.filter { it.id in selectedVideoIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }
        page.images.filter { it.id in selectedImageIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }
        page.geogebras.filter { it.id in selectedGgbIds }.forEach { include(it.x, it.y, it.x + it.width, it.y + it.height) }

        selectionBounds = if (minX.isFinite()) RectF(minX - 10f, minY - 10f, maxX + 10f, maxY + 10f) else null
    }

    private var panOriginY = 0f
    private var pullStartX = 0f
    private var pullStartY = 0f
    private var pullLimit: Float? = null
    private var pullPercent = 0

    private fun stopPull() {
        pullLimit?.let { if (offsetY < it) offsetY = it }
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
                zoom = newZoom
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

    // Process batched samples in order, even on UP. After the first exit the visible
    // segment stays in preview until UP commits it once. CANCEL can still discard it.
    private fun recordSamples(stroke: InkStroke, event: MotionEvent): StrokePoint {
        val straight = stroke.tool.isGeometry || (stroke.tool == ToolType.HIGHLIGHTER && highlighterStraight)
        val boundary = pageBoundary
        for (i in 0..event.historySize) {
            val point = if (i == event.historySize)
                screenToWorld(event.x, event.y, event.pressure, event.getAxisValue(MotionEvent.AXIS_TILT))
            else screenToWorld(event.getHistoricalX(i), event.getHistoricalY(i),
                event.getHistoricalPressure(i), event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i))
            val end = if (boundary != null && !boundary.contains(point.x, point.y)) {
                strokeEndedAtEdge = true
                predictedPoint = null
                removeCallbacks(holdSnapRunnable)
                boundary.exit(if (straight) stroke.points.first() else stroke.points.last(), point)
            } else point
            if (straight) {
                if (stroke.points.size > 1) stroke.points[1] = end
                else if (end.x != stroke.points[0].x || end.y != stroke.points[0].y) stroke.points.add(end)
            } else appendIfMoved(stroke, end)
            if (strokeEndedAtEdge) break
        }
        return stroke.points.last()
    }

    private fun appendIfMoved(stroke: InkStroke, pt: StrokePoint) {
        val prev = stroke.points.lastOrNull()
        if (prev == null || hypot((pt.x - prev.x).toDouble(), (pt.y - prev.y).toDouble()) >= 0.7) {
            stroke.points.add(pt)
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
            val list = laserTrail.toList()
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
            val eraser = InkEraser(x, y, eraserRadius / zoom, pageBoundary)
            val iterator = page.strokes.listIterator()
            while (iterator.hasNext()) {
                val stroke = iterator.next()
                if (eraserHighlighterOnly && stroke.tool != ToolType.HIGHLIGHTER) continue
                val pieces = eraser.erase(stroke, eraserMode) ?: continue
                if (!eraserChanged) {
                    pushUndoSnapshot(page)
                    eraserChanged = true
                }
                iterator.remove()
                pieces.forEach(iterator::add)
            }
        }
        erasingNow = true
        hoverX = sx
        hoverY = sy
    }

    private fun snapshotPage(page: NotePage): NotePage = page.copy(
        strokes = cloneStrokes(page.strokes).toMutableList(),
        formulas = page.formulas.map { it.copy() }.toMutableList(),
        texts = page.texts.map { it.copy() }.toMutableList(),
        graphs = page.graphs.map { it.copy(expressions = it.expressions.toList(), markers = it.markers.toList(), colors = it.colors.toList(), hidden = it.hidden.toSet(), inputs = it.inputs.toList()) }.toMutableList(),
        videos = page.videos.map { it.copy() }.toMutableList(),
        images = page.images.map { it.copy() }.toMutableList(),
        geogebras = page.geogebras.map { it.copy() }.toMutableList()
    )

    private fun restorePage(page: NotePage, snapshot: NotePage) {
        page.strokes.clear(); page.strokes.addAll(snapshot.strokes)
        page.formulas.clear(); page.formulas.addAll(snapshot.formulas)
        page.texts.clear(); page.texts.addAll(snapshot.texts)
        page.graphs.clear(); page.graphs.addAll(snapshot.graphs)
        page.videos.clear(); page.videos.addAll(snapshot.videos)
        page.images.clear(); page.images.addAll(snapshot.images)
        page.geogebras.clear(); page.geogebras.addAll(snapshot.geogebras)
    }

    private fun pushUndoSnapshot(page: NotePage) {
        undoStack.addLast(snapshotPage(page))
        if (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun notifyHistoryAndSave() {
        listener?.onHistoryChanged(undoStack.isNotEmpty(), redoStack.isNotEmpty())
        listener?.onDocumentMutated()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        onAudienceFrame?.invoke()
        val theme = doc.paperTheme
        canvas.drawColor(theme.deskColor)

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(zoom, zoom)

        val page = viewPage()
        if (doc.mode == CanvasMode.A4_PAGED) {
            canvas.drawRoundRect(RectF(10f, 14f, A4_WIDTH + 10f, A4_HEIGHT + 14f), 8f, 8f, shadowPaint)
            renderPageToCanvas(canvas, page, theme, pdfBgBitmap, drawA4Bounds = true)
        } else {
            renderInfiniteGrid(canvas, theme)
            renderAllContent(canvas, page, theme)
        }

        if (page.geogebras.isNotEmpty()) {
            canvas.save()
            if (pageBoundary != null) canvas.clipRect(pageRect)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            for (card in page.geogebras) {
                val r = openRect(card)
                val scale = cardScale(card)
                p.color = 0xffe2ebff.toInt()
                canvas.drawRoundRect(r,22f*scale,22f*scale,p)
                p.color = 0xff2452a1.toInt()
                p.textSize = 19f * scale
                canvas.drawText("打开 GeoGebra ↗",r.left+14*scale,r.top+29*scale,p)
            }
            canvas.restore()
        }
        activeStroke?.let {
            val saved = canvas.save()
            if (pageBoundary != null) canvas.clipRect(pageRect)
            drawSingleStroke(canvas, it, predictedPoint)
            canvas.restoreToCount(saved)
        }

        // Draw active lasso loop
        if (lassoPathPoints.size >= 2) {
            val a = lassoPathPoints.first()
            val b = lassoPathPoints.last()
            val lp = Path().apply {
                if (lassoMode == LassoMode.RECTANGLE) {
                    addRect(min(a.x,b.x),min(a.y,b.y),max(a.x,b.x),max(a.y,b.y),Path.Direction.CW)
                } else {
                    fillType = Path.FillType.EVEN_ODD
                    moveTo(a.x,a.y)
                    for (i in 1 until lassoPathPoints.size) lineTo(lassoPathPoints[i].x, lassoPathPoints[i].y)
                    close()
                }
            }
            canvas.drawPath(lp, selBoxFill)
            canvas.drawPath(lp, lassoPaint)
        }

        // Draw active selection bounding box
        selectionBounds?.let { b ->
            canvas.drawRoundRect(b, 12f, 12f, selBoxFill)
            canvas.drawRoundRect(b, 12f, 12f, lassoPaint)
            val handleR = max(11f, 13f / zoom)
            val hFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B57D0"); style = Paint.Style.FILL }
            val hStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = max(2.5f, 3f / zoom) }
            if (!readOnlyReferenceMode) {
                fun corner(x: Float, y: Float) {
                    canvas.drawCircle(x, y, handleR, hFill)
                    canvas.drawCircle(x, y, handleR, hStroke)
                }
                corner(b.left,b.top)
                corner(b.left,b.bottom)
                corner(b.right,b.top)
                corner(b.right,b.bottom)
            }
        }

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
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.ruleColor; strokeWidth = 1f / zoom }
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

        private val bitmapCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }
        private fun decodeCachedBitmap(key: String, b64: String): Bitmap? {
            if (b64.isBlank()) return null
            bitmapCache.get(key)?.let { if (!it.isRecycled) return it }
            return runCatching {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) bitmapCache.put(key, bmp)
                bmp
            }.getOrNull()
        }

        private fun cloneStrokes(src: List<InkStroke>): List<InkStroke> =
            src.map { s -> s.copy(points = s.points.toMutableList()) }

        fun renderPageToCanvas(
            canvas: Canvas,
            page: NotePage,
            theme: PaperTheme,
            pdfBg: Bitmap?,
            drawA4Bounds: Boolean
        ) {
            if (!drawA4Bounds) {
                renderAllContent(canvas, page, theme)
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

        private fun cardScale(g: GeoGebraCard) = minOf(1f, g.width / 220f, g.height / 180f).coerceAtLeast(0f)

        private fun openRect(g: GeoGebraCard): RectF {
            val scale = cardScale(g)
            val right = g.x + g.width
            val bottom = g.y + g.height
            return RectF(right - 192 * scale, bottom - 56 * scale, right - 10 * scale, bottom - 10 * scale)
        }

        private fun renderAllContent(canvas: Canvas, page: NotePage, theme: PaperTheme) {
            // 1. Imported Images & Dynamic Geometry Snapshots
            val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#94A3B8")
            }
            for (im in page.images) {
                val bmp = decodeCachedBitmap("img_${im.id}", im.imageBase64)
                val rect = RectF(im.x, im.y, im.x + im.width, im.y + im.height)
                if (bmp != null) canvas.drawBitmap(bmp, null, rect, null)
                canvas.drawRect(rect, cardBorder)
            }

            for (g in page.geogebras) {
                val r = RectF(g.x,g.y,g.x+g.width,g.y+g.height)
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                p.color = Color.WHITE
                canvas.drawRoundRect(r,18f,18f,p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f
                p.color = 0xffbfc5ea.toInt()
                canvas.drawRoundRect(r,18f,18f,p)
                canvas.save()
                canvas.clipRect(r)
                p.style = Paint.Style.FILL
                val scale = cardScale(g)
                p.textSize = 18f * scale
                val label = android.text.TextUtils.ellipsize(g.title, android.text.TextPaint(p),
                    (r.width()-65*scale).coerceAtLeast(0f), android.text.TextUtils.TruncateAt.MIDDLE).toString()
                val badge = RectF(r.left+8*scale,r.top+6*scale,r.left+scale*49+p.measureText(label),r.top+34*scale)
                p.color = 0xffeef0ff.toInt()
                canvas.drawRoundRect(badge,14*scale,14*scale,p)
                p.color = 0xff464587.toInt()
                canvas.drawText("⬡",r.left+15*scale,r.top+26*scale,p)
                canvas.drawText(label,r.left+38*scale,r.top+26*scale,p)
                val bmp = decodeCachedBitmap("ggb_"+g.ggbFileName,g.previewBase64)
                if (bmp == null) canvas.drawText("GeoGebra",r.centerX()-50*scale,r.centerY(),p)
                else {
                    val m = android.graphics.Matrix()
                    m.setRectToRect(RectF(0f,0f,bmp.width.toFloat(),bmp.height.toFloat()),
                        RectF(r.left+8*scale,r.top+36*scale,r.right-8*scale,r.bottom-58*scale),android.graphics.Matrix.ScaleToFit.CENTER)
                    canvas.drawBitmap(bmp,m,p)
                }
                canvas.restore()
            }
            // 2. Native Vector Function Graph Cards
            for (g in page.graphs) {
                FunctionPlot.draw(canvas, g, theme.isDark)
            }

            // 3. Native Video Note Cards (Bilibili / YouTube)
            for (v in page.videos) {
                drawVideoCard(canvas, v, theme)
            }

            // 4. Native LaTeX Formula Cards (NativeMathRenderer, supports Transparent & Custom Backgrounds)
            if (page.formulas.isNotEmpty()) {
                val bg = Paint(Paint.ANTI_ALIAS_FLAG)
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 1.6f; color = Color.parseColor("#CBD5E1")
                }
                val mathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 34f }
                for (f in page.formulas) {
                    mathPaint.textSize = f.fontSize
                    val (mw, mh) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, mathPaint)
                    val rect = RectF(f.x, f.y, f.x + mw + 44f, f.y + mh + 30f)
                    if (f.bgColor != Color.TRANSPARENT) {
                        bg.color = f.bgColor
                        canvas.drawRoundRect(rect, 14f, 14f, bg)
                        canvas.drawRoundRect(rect, 14f, 14f, border)
                        val lum = (0.299 * Color.red(f.bgColor) + 0.587 * Color.green(f.bgColor) + 0.114 * Color.blue(f.bgColor)) / 255.0
                        mathPaint.color = if (lum < 0.45) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
                    } else {
                        mathPaint.color = if (theme.isDark) Color.parseColor("#F1F5F9") else Color.parseColor("#0F172A")
                    }
                    NativeMathRenderer.drawFormula(canvas, f.latex, f.x + 22f, f.y + 16f, f.fontSize, mathPaint)
                }
            }

            // 5. Native Text Cards
            for (t in page.texts) {
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (theme.isDark && t.color == Color.parseColor("#111827")) Color.WHITE else t.color
                    textSize = t.fontSize
                }
                var y = t.y + t.fontSize
                for (line in t.text.split("\n")) {
                    canvas.drawText(line, t.x, y, tp)
                    y += t.fontSize * 1.35f
                }
            }

            // 6. All S Pen Ink Strokes & Shapes (rendered on top so you can annotate over graphs/videos/images!)
            for (s in page.strokes) {
                drawSingleStroke(canvas, s, null)
            }
        }

        private fun drawVideoCard(canvas: Canvas, v: VideoCard, theme: PaperTheme) {
            val rect = RectF(v.x, v.y, v.x + v.width, v.y + v.height)
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (theme.isDark) Color.parseColor("#232935") else Color.WHITE
            }
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = 2.4f; color = Color.parseColor("#EC4899")
            }
            canvas.drawRoundRect(rect, 14f, 14f, bg)
            canvas.drawRoundRect(rect, 14f, 14f, border)

            val thumbRect = RectF(v.x + 12f, v.y + 12f, v.x + v.width - 12f, v.y + v.height - 76f)
            val bmp = decodeCachedBitmap("vid_${v.id}", v.coverBase64)
            if (bmp != null) {
                canvas.drawBitmap(bmp, null, thumbRect, null)
            } else {
                val ph = Paint().apply { color = Color.parseColor("#1E293B") }
                canvas.drawRect(thumbRect, ph)
            }

            // Timestamp pill
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(210, 15, 23, 42) }
            canvas.drawRoundRect(RectF(thumbRect.left + 8f, thumbRect.bottom - 34f, thumbRect.left + 120f, thumbRect.bottom - 6f), 8f, 8f, badgePaint)
            val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f }
            canvas.drawText("▶ ${v.timestampNote}", thumbRect.left + 16f, thumbRect.bottom - 14f, badgeText)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (theme.isDark) Color.WHITE else Color.parseColor("#0F172A")
                textSize = 22f
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 18f }
            val shortTitle = if (v.title.length > 22) v.title.take(22) + "…" else v.title
            canvas.drawText(shortTitle, v.x + 14f, v.y + v.height - 44f, titlePaint)
            canvas.drawText("${v.author.ifBlank { "视频笔记" }} · 抓手模式点击播放", v.x + 14f, v.y + v.height - 16f, subPaint)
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

        internal fun drawSingleStroke(canvas: Canvas, stroke: InkStroke, predicted: StrokePoint?) {
            val pts = stroke.points
            if (pts.isEmpty()) return

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
                    paint.pathEffect = DashPathEffect(floatArrayOf(unit * 4, unit * 3), 0f)
                }
                if (stroke.tool.canFill) {
                    val rect = RectF(min(a.x,b.x), min(a.y,b.y), max(a.x,b.x), max(a.y,b.y))
                    val path = Path().apply {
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
                        val fill = Paint(paint).apply {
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
                        val path = Path()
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
                    paint.colorFilter = PorterDuffColorFilter(stroke.color, PorterDuff.Mode.SRC_IN)
                }
                canvas.drawCircle(pts[0].x, pts[0].y, stroke.width * 0.5f, paint)
                return
            }

            if (stroke.tool == ToolType.HIGHLIGHTER) {
                paint.strokeCap = Paint.Cap.SQUARE
                val path = Path().apply { moveTo(pts[0].x, pts[0].y) }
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
                paint.colorFilter = PorterDuffColorFilter(stroke.color, PorterDuff.Mode.SRC_IN)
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
                val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

                paint.strokeWidth = when (stroke.nibStyle) {
                    PenNibStyle.BALLPOINT -> stroke.width * (0.86f + 0.24f * avgP)
                    PenNibStyle.CALLIGRAPHY -> {
                        val angle = atan2(dy.toDouble(), dx.toDouble())
                        val nibFactor = abs(sin(angle - 0.70)).toFloat()
                        stroke.width * (0.34f + 1.32f * nibFactor) * (0.72f + 0.45f * avgP)
                    }
                    PenNibStyle.FOUNTAIN -> {
                        val speedThin = (1f - (dist / 42f).coerceIn(0f, 0.28f))
                        val endTaper = when {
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

internal object Graphite {
    private fun slant(tilt: Float) = (tilt - 0.34f).coerceIn(0f, 1.06f)

    fun width(base: Float, pressure: Float, tilt: Float) =
        base * (0.62f + 0.58f * pressure) * (1f + slant(tilt) * 3.2f)

    fun opacity(alpha: Int, pressure: Float, tilt: Float) =
        (alpha * (0.48f + 0.52f * pressure) * (1f - slant(tilt) * 0.45f)).toInt().coerceIn(32, 245)
}
