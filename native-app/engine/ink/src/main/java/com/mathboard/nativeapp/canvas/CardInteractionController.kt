package com.mathboard.nativeapp.canvas

import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_HEIGHT
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_WIDTH
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.model.TextCard
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.model.isGeometry
import com.mathboard.nativeapp.model.isHandwriting
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

internal class CardInteractionController(val board: MathBoardCanvasView) {
    val width get() = board.width
    val height get() = board.height
    val pageBoundary get() = board.pageBoundary
    val zoom get() = board.zoom
    val offsetX get() = board.offsetX
    val offsetY get() = board.offsetY
    val referenceInset get() = board.referenceInset

    // Lasso selection state
    val lassoPathPoints = mutableListOf<StrokePoint>()
    val freeHandles = FreeLassoHandles()
    private val selection = SelectionController()
    val selectedLassoPoints get() = selection.selectedLassoPoints
    val selectedStrokeIds get() = selection.selectedStrokeIds
    val selectedFormulaIds get() = selection.selectedFormulaIds
    val selectedTextIds get() = selection.selectedTextIds
    val selectedGraphIds get() = selection.selectedGraphIds
    val selectedVideoIds get() = selection.selectedVideoIds
    val selectedImageIds get() = selection.selectedImageIds
    val selectedGgbIds get() = selection.selectedGgbIds
    var selectionBounds: RectF? = null
    private var transformSaved = false
    var isDraggingSelection: Boolean = false
    var isResizingSelection: Boolean = false
    private var dragDownScreenX = 0f
    private var dragDownScreenY = 0f
    var pendingTapVideo: VideoCard? = null
    private var lastTapCardId: String? = null
    private var lastTapTimeMs: Long = 0L
    private var lastDragWorldX: Float = 0f
    private var lastDragWorldY: Float = 0f
    fun hasSelection(): Boolean = selectionBounds != null
    fun hasSelectedHandwriting(): Boolean = board.viewPage().strokes.any {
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
        board.listener?.onSelectionChanged(false)
        board.invalidate()
    }

    val richPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private var richDrag: RichResize? = null
    private fun singleFrame(): TextCard? {
        if (selectedTextIds.size != 1 || selectedStrokeIds.isNotEmpty() || selectedFormulaIds.isNotEmpty() ||
            selectedGraphIds.isNotEmpty() || selectedVideoIds.isNotEmpty() || selectedImageIds.isNotEmpty() ||
            selectedGgbIds.isNotEmpty()) return null
        return board.viewPage().texts.firstOrNull { it.id in selectedTextIds && (it.richMarkdown || it.width>0) }
    }

    fun insertRichNoteCard(markdown:String) {
        if(board.readOnlyReferenceMode || markdown.isBlank()) return
        val page=board.viewPage()
        val center=board.viewport.screenToWorld(width/2f,height/2f,.5f,0f)
        val t=TextCard(x=0f,y=0f,text=markdown,fontSize=26f,width=680f,richMarkdown=true,bgColor=0xf5f8fafc.toInt())
        val (w,h)=RichNoteCardRenderer.measureCard(t,richPaint)
        t.x=center.x-w/2
        t.y=selectionBounds?.bottom?.plus(24f) ?: (center.y-h/2)
        if(pageBoundary!=null) {
            t.x=t.x.coerceIn(24f,A4_WIDTH-w-24f)
            t.y=t.y.coerceIn(24f,max(24f,A4_HEIGHT-h-24f))
        }
        board.pushUndoSnapshot(page)
        clearSelection()
        page.texts.add(t)
        selectedTextIds.add(t.id)
        recomputeSelectionBounds()
        board.listener?.onSelectionChanged(true)
        board.notifyHistoryAndSave()
    }

    private fun frameDrag(x:Float,y:Float,left:Boolean,top:Boolean):RichResize? {
        val t=singleFrame() ?: return null
        val b=selectionBounds ?: return null
        return RichResize(b.left,b.top,b.width(),b.height(),t.fontSize,left,top,x,y)
    }

    private fun resizeFrame(drag:RichResize,x:Float,y:Float) {
        val t=singleFrame() ?: return
        if(!isResizingSelection || !transformSaved) board.pushUndoSnapshot(board.viewPage())
        transformSaved=true
        drag.apply(t,x,y,pageBoundary!=null) { RichNoteCardRenderer.measureCard(it,richPaint).second }
        board.staticPage.dirty(board.viewPage().id)
        recomputeSelectionBounds()
        if(!isResizingSelection) board.notifyHistoryAndSave() else board.invalidate()
    }

    fun scaleSelection(factor: Float) {
        board.staticPage.dirty(board.viewPage().id)
        if (board.readOnlyReferenceMode) return
        if (!hasSelection() || !factor.isFinite() || factor <= 0f) return
        val page = board.viewPage()
        val bounds = selectionBounds ?: return
        frameDrag(0f,0f,false,false)?.let {
            resizeFrame(it,bounds.width()*(factor-1),bounds.height()*(factor-1))
            return
        }
        val (pivotX, pivotY) = scalePivot(bounds)
        applyScale(page, bounds, factor, pivotX, pivotY)
    }

    private fun scalePivot(bounds: RectF): Pair<Float, Float> {
        val free = isResizingSelection && selectedLassoPoints.size >= 3
        if (free) freeHandles.update(selectedLassoPoints)
        val opposite = 3 - resizeIndex
        val pivotX = if (free) freeHandles.x[opposite] else if (isResizingSelection && resizeLeft) bounds.right else bounds.left
        val pivotY = if (free) freeHandles.y[opposite] else if (isResizingSelection && resizeTop) bounds.bottom else bounds.top
        return pivotX to pivotY
    }

    private fun applyScale(page: NotePage, bounds: RectF, factor: Float, pivotX: Float, pivotY: Float) {
        val ratio = boundedRatio(bounds, factor, pivotX, pivotY)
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
        if (!isResizingSelection || !transformSaved) board.pushUndoSnapshot(page)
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
                    board.ownedMeshes?.evict(stroke.id)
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
        if (!isResizingSelection) board.notifyHistoryAndSave() else board.invalidate()
    }

    fun visibleInk(stroke: InkStroke) = visiblePath(stroke.points)

    fun InkStroke.isVisibleOnPage(): Boolean =
        if (tool.isGeometry) outlines().any { visiblePath(it) } else visiblePath(points)

    private fun visiblePath(points: List<StrokePoint>): Boolean {
        val bounds = pageBoundary ?: return true
        if (points.any { bounds.contains(it.x, it.y) }) return true
        return (1 until points.size).any { bounds.intersect(points[it-1], points[it], 0f, 1f) != null }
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

    fun fingerResizesCard(event: MotionEvent): Boolean {
        if (board.readOnlyReferenceMode || board.activeTool != ToolType.LASSO || event.pointerCount != 1 ||
            event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER ||
            board.palmRejection.isStylusDown || board.palmRejection.isStylusHovering) return false
        if (isResizingSelection) return true
        return event.actionMasked == MotionEvent.ACTION_DOWN && event.getTouchMajor(0) <= 44f &&
            singleFrame() != null && isNearResizeHandle((event.x - offsetX) / zoom, (event.y - offsetY) / zoom)
    }

    fun isNearResizeHandle(wx: Float, wy: Float): Boolean {
        val b = selectionBounds ?: return false
        if (board.readOnlyReferenceMode) return false
        if (selectedLassoPoints.size >= 3) {
            freeHandles.update(selectedLassoPoints)
            val index = freeHandles.hit(wx, wy, board.resources.displayMetrics.density/zoom)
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
        val hit = CardHitTester.hit(board.viewPage(), wx, wy, Paint(Paint.ANTI_ALIAS_FLAG)) ?: return null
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
        board.listener?.onSelectionChanged(true)
        return hit.video
    }
    fun handleHandOrCardTouch(event: MotionEvent) {
        val wp = board.viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> beginCardGesture(event, wp)
            MotionEvent.ACTION_MOVE -> moveCardGesture(event, wp)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finishCardGesture(event)
        }
    }

    private fun beginCardGesture(event: MotionEvent, wp: StrokePoint) {
        dragDownScreenX = event.x
        dragDownScreenY = event.y
        pendingTapVideo = null
        if (hasSelection() && isNearResizeHandle(wp.x, wp.y)) {
            transformSaved = false
            isResizingSelection = true
            richDrag=frameDrag(wp.x,wp.y,resizeLeft,resizeTop)
            lastDragWorldX = wp.x
            lastDragWorldY = wp.y
            board.invalidate()
            return
        }
        if (!board.onPaper(wp.x, wp.y)) {
            clearSelection()
            board.viewport.handleSingleFingerPan(event)
            return
        }
        val b = selectionBounds
        if (b != null && b.contains(wp.x, wp.y)) {
            transformSaved = false
            isDraggingSelection = true
            lastDragWorldX = wp.x
            lastDragWorldY = wp.y
            pendingTapVideo = board.viewPage().videos.firstOrNull { it.id in selectedVideoIds }
            board.invalidate()
            return
        }
        val tappedVideo = hitTestAndSelectCard(wp.x, wp.y)
        if (hasSelection()) {
            transformSaved = false
            isDraggingSelection = true
            lastDragWorldX = wp.x
            lastDragWorldY = wp.y
            pendingTapVideo = tappedVideo
            board.invalidate()
            return
        }
        clearSelection()
        board.viewport.handleSingleFingerPan(event)
    }

    private fun moveCardGesture(event: MotionEvent, wp: StrokePoint) {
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
            board.invalidate()
            return
        }
        board.viewport.handleSingleFingerPan(event)
    }

    private fun finishCardGesture(event: MotionEvent) {
        if (isResizingSelection) {
            isResizingSelection = false
            board.notifyHistoryAndSave()
            board.invalidate()
            return
        }
        if (isDraggingSelection) {
            isDraggingSelection = false
            val moved = hypot((event.x - dragDownScreenX).toDouble(), (event.y - dragDownScreenY).toDouble())
            val vid = pendingTapVideo
            pendingTapVideo = null
            if (vid != null && moved < 14.0) {
                board.listener?.onVideoCardTapped(vid)
            } else if (moved < 14.0) {
                val now = android.os.SystemClock.uptimeMillis()
                val tappedFormula = getSelectedFormulaCard()
                val tappedText = getSelectedTextCard()
                val tappedId = tappedFormula?.id ?: tappedText?.id
                if (tappedId != null && tappedId == lastTapCardId && now - lastTapTimeMs < 360L) {
                    lastTapCardId = null
                    if (tappedFormula != null) board.listener?.onFormulaDoubleTapped(tappedFormula)
                    else if (tappedText != null) board.listener?.onTextDoubleTapped(tappedText)
                } else {
                    lastTapCardId = tappedId
                    lastTapTimeMs = now
                }
            } else {
                board.listener?.onDocumentMutated()
            }
            board.invalidate()
            return
        }
        board.viewport.handleSingleFingerPan(event)
    }

    fun handleLassoTouch(event: MotionEvent) {
        val wp = board.viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (hasSelection() && isNearResizeHandle(wp.x, wp.y)) {
                    transformSaved = false
                    isResizingSelection = true
                    richDrag=frameDrag(wp.x,wp.y,resizeLeft,resizeTop)
                    lastDragWorldX = wp.x
                    lastDragWorldY = wp.y
                    board.invalidate()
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
                board.invalidate()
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
                        addLassoPoint(board.viewport.screenToWorld(event.getHistoricalX(h), event.getHistoricalY(h), 0.5f, 0f))
                    }
                    addLassoPoint(wp)
                }
                board.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isResizingSelection) {
                    isResizingSelection = false
                    board.notifyHistoryAndSave()
                } else if (isDraggingSelection) {
                    isDraggingSelection = false
                    board.notifyHistoryAndSave()
                } else {
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL) lassoPathPoints.clear()
                    else {
                        addLassoPoint(wp)
                        finalizeLassoSelection()
                    }
                }
                board.invalidate()
            }
        }
    }

    fun selectionDelta(dx: Float, dy: Float): Pair<Float, Float> {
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
        return if (losesContent(page, shiftX, shiftY)) 0f to 0f else shiftX to shiftY
    }

    private fun losesContent(page: PageBoundary, shiftX: Float, shiftY: Float): Boolean {
        val content = board.viewPage()
        fun misses(x: Float, y: Float, w: Float, h: Float) =
            x + shiftX >= page.width || y + shiftY >= page.height || x + shiftX + w <= 0 || y + shiftY + h <= 0
        if (content.geogebras.any { it.id in selectedGgbIds && misses(it.x,it.y,it.width,it.height) } ||
            content.images.any { it.id in selectedImageIds && misses(it.x,it.y,it.width,it.height) } ||
            content.videos.any { it.id in selectedVideoIds && misses(it.x,it.y,it.width,it.height) } ||
            content.graphs.any { it.id in selectedGraphIds && misses(it.x,it.y,it.width,it.height) }) return true
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (item in content.formulas) if (item.id in selectedFormulaIds) {
            val (w,h) = NativeMathRenderer.measureFormula(item.latex, item.fontSize, paint)
            if (misses(item.x,item.y,w+44f,h+30f)) return true
        }
        for (item in content.texts) if (item.id in selectedTextIds) {
            val (w,h)=RichNoteCardRenderer.measureCard(item,paint)
            if (misses(item.x,item.y,w,h)) return true
        }
        for (stroke in content.strokes) if (stroke.id in selectedStrokeIds) {
            val shifted = stroke.points.mapTo(mutableListOf()) { it.copy(x=it.x+shiftX,y=it.y+shiftY) }
            if (!stroke.copy(points=shifted).isVisibleOnPage()) return true
        }
        return false
    }

    private fun moveSelectionBy(requestX: Float, requestY: Float) {
        board.staticPage.dirty(board.viewPage().id)
        val (dx, dy) = selectionDelta(requestX, requestY)
        if (dx == 0f && dy == 0f) return
        val page = board.viewPage()
        if (!transformSaved) {
            board.pushUndoSnapshot(page)
            transformSaved = true
        }
        freeHandles.invalidate()
        selection.translate(page, dx, dy, board.ownedMeshes)
        selectionBounds?.offset(dx, dy)
    }

    private fun addLassoPoint(sample: StrokePoint) {
        val last = lassoPathPoints.lastOrNull() ?: return
        val p = pageBoundary?.exit(lassoPathPoints.first(), sample) ?: sample
        if (board.lassoMode == LassoMode.RECTANGLE) {
            if (lassoPathPoints.size == 1) lassoPathPoints.add(p) else lassoPathPoints[1] = p
        } else if (hypot(last.x - p.x, last.y - p.y) * zoom >= 2f) lassoPathPoints.add(p)
    }

    private fun finalizeLassoSelection() {
        val first = lassoPathPoints.firstOrNull() ?: return
        val rectangle = board.lassoMode == LassoMode.RECTANGLE
        if (lassoPathPoints.size < (if (rectangle) 2 else 3) ||
            lassoPathPoints.all { hypot(it.x - first.x, it.y - first.y) * zoom < 7f }) {
            lassoPathPoints.clear()
            hitTestAndSelectCard(first.x, first.y)
            return
        }
        val region = LassoRegion(lassoPathPoints, rectangle)
        val page = board.viewPage()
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
        board.listener?.onSelectionChanged(selectionBounds != null)
    }

    fun recomputeSelectionBounds() {
        val page = board.viewPage()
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

    private fun boundedRatio(bounds: RectF, factor: Float, pivotX: Float, pivotY: Float): Float {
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
        return ratio
    }
}
