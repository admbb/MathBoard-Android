package com.mathboard.nativeapp.canvas

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_HEIGHT
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_WIDTH
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.FormulaCard
import com.mathboard.nativeapp.model.GeoGebraCard
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.model.ImageCard
import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.TextCard
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.VideoCard
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

internal fun CardInteractionController.getSelectedFormulaLatex(): String? {
    val id = selectedFormulaIds.firstOrNull() ?: return null
    return board.viewPage().formulas.firstOrNull { it.id == id }?.latex
}

internal fun CardInteractionController.getSelectedFormulaCard(): FormulaCard? {
    val id = selectedFormulaIds.firstOrNull() ?: return null
    return board.viewPage().formulas.firstOrNull { it.id == id }
}

internal fun CardInteractionController.getSelectedTextCard(): TextCard? {
    val id = selectedTextIds.firstOrNull() ?: return null
    return board.viewPage().texts.firstOrNull { it.id == id }
}

internal fun CardInteractionController.getSelectedVideoCard(): VideoCard? {
    val id = selectedVideoIds.firstOrNull() ?: return null
    return board.viewPage().videos.firstOrNull { it.id == id }
}

internal fun CardInteractionController.getSelectedCardType(): String? = when {
    selectedFormulaIds.isNotEmpty() -> "formula"
    selectedVideoIds.isNotEmpty() -> "video"
    selectedTextIds.isNotEmpty() -> "text"
    selectedImageIds.isNotEmpty() -> "image"
    selectedGgbIds.isNotEmpty() -> "ggb"
    selectedGraphIds.isNotEmpty() -> "graph"
    selectedStrokeIds.isNotEmpty() -> "stroke"
    else -> null
}

internal fun CardInteractionController.updateFormulaLatex(id: String, newLatex: String, bgColor: Int? = null) {
    if (board.readOnlyReferenceMode) return
    val card = board.viewPage().formulas.firstOrNull { it.id == id } ?: return
    board.pushUndoSnapshot(board.viewPage())
    card.latex = newLatex
    if (bgColor != null) card.bgColor = bgColor
    recomputeSelectionBounds()
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.updateTextContent(id: String, newText: String) {
    if (board.readOnlyReferenceMode) return
    val card = board.viewPage().texts.firstOrNull { it.id == id } ?: return
    board.pushUndoSnapshot(board.viewPage())
    card.text = newText
    if (pageBoundary!=null && (card.richMarkdown || card.width>0)) {
        val (w,h)=RichNoteCardRenderer.measureCard(card,richPaint)
        card.x=card.x.coerceIn(0f,max(0f,A4_WIDTH-w))
        card.y=card.y.coerceIn(0f,max(0f,A4_HEIGHT-h))
    }
    recomputeSelectionBounds()
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.getSelectedOrRecentStrokes(): List<InkStroke> {
    val page = board.viewPage()
    if (selectedStrokeIds.isNotEmpty()) {
        return page.strokes.filter { it.id in selectedStrokeIds }
    }
    return page.strokes.filter { (it.tool == ToolType.PEN || it.tool == ToolType.PENCIL) && visibleInk(it) }
}

internal fun CardInteractionController.computeStrokesBounds(strokes: List<InkStroke>): RectF? {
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

internal fun CardInteractionController.replaceSelectedStrokesWithText(text: String) {
    if (board.readOnlyReferenceMode) return
    val page = board.viewPage()
    val targets = getSelectedOrRecentStrokes()
    val targetBounds = if (selectedStrokeIds.isNotEmpty()) selectionBounds ?: computeStrokesBounds(targets) else computeStrokesBounds(targets)
    val targetX = insertX(targetBounds?.left ?: 100f)
    val targetY = insertY(targetBounds?.top ?: 140f)
    if (targets.isNotEmpty()) {
        val targetIds = targets.map { it.id }.toHashSet()
        board.pushUndoSnapshot(page)
        page.strokes.removeAll { it.id in targetIds }
        clearSelection()
    } else board.pushUndoSnapshot(page)
    page.texts.add(TextCard(x = targetX, y = targetY, text = text, color = board.activeColor))
    board.notifyHistoryAndSave()
}

// Leave room for at least the first glyph when placing OCR output near the paper edge.
private fun CardInteractionController.insertX(x: Float) = if (pageBoundary == null) x else x.coerceIn(0f, A4_WIDTH - 80f)
private fun CardInteractionController.insertY(y: Float) = if (pageBoundary == null) y else y.coerceIn(0f, A4_HEIGHT - 80f)

internal fun CardInteractionController.insertTextNearStrokes(text: String) {
    if (board.readOnlyReferenceMode) return
    val page = board.viewPage()
    val targets = getSelectedOrRecentStrokes()
    val b = if (selectedStrokeIds.isNotEmpty()) selectionBounds ?: computeStrokesBounds(targets) else computeStrokesBounds(targets)
    val targetX = insertX(b?.left ?: 100f)
    val targetY = insertY(if (b != null) b.bottom + 24f else 140f)
    board.pushUndoSnapshot(board.viewPage())
    page.texts.add(TextCard(x = targetX, y = targetY, text = text, color = board.activeColor))
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.replaceSelectedStrokesWithFormula(latex: String, bgColor: Int = Color.TRANSPARENT) {
    if (board.readOnlyReferenceMode) return
    val page = board.viewPage()
    val targets = getSelectedOrRecentStrokes()
    val targetBounds = if (selectedStrokeIds.isNotEmpty()) selectionBounds ?: computeStrokesBounds(targets) else computeStrokesBounds(targets)
    val targetX = insertX(targetBounds?.left ?: 120f)
    val targetY = insertY(targetBounds?.top ?: 160f)
    if (targets.isNotEmpty()) {
        val targetIds = targets.map { it.id }.toHashSet()
        board.pushUndoSnapshot(page)
        page.strokes.removeAll { it.id in targetIds }
        clearSelection()
    } else board.pushUndoSnapshot(page)
    page.formulas.add(FormulaCard(x = targetX, y = targetY, latex = latex, bgColor = bgColor))
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.updateVideoCover(id: String, coverBase64: String) {
    if (board.readOnlyReferenceMode) return
    val card = board.viewPage().videos.firstOrNull { it.id == id } ?: return
    board.pushUndoSnapshot(board.viewPage())
    card.coverBase64 = coverBase64
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.deleteSelection() {
    if (board.readOnlyReferenceMode) return
    if (!hasSelection()) return
    val page = board.viewPage()
    board.pushUndoSnapshot(page)
    page.strokes.removeAll { it.id in selectedStrokeIds }
    page.formulas.removeAll { it.id in selectedFormulaIds }
    page.texts.removeAll { it.id in selectedTextIds }
    page.graphs.removeAll { it.id in selectedGraphIds }
    page.videos.removeAll { it.id in selectedVideoIds }
    page.images.removeAll { it.id in selectedImageIds }
    page.geogebras.removeAll { it.id in selectedGgbIds }
    clearSelection()
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.duplicateSelection() {
    if (board.readOnlyReferenceMode) return
    if (!hasSelection()) return
    val page = board.viewPage()
    board.pushUndoSnapshot(page)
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
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.exportPagePayload() = SelectionPayload.fromPage(board.viewPage(),
    SelectionPayload.Bounds(0f,0f,A4_WIDTH,A4_HEIGHT))

internal fun CardInteractionController.putGgb(card: GeoGebraCard, update: Boolean = false) {
    if (board.readOnlyReferenceMode) return
    val page = board.viewPage()
    val index = page.geogebras.indexOfFirst { it.id == card.id }
    if (update && index < 0) return
    board.pushUndoSnapshot(page)
    if (update) page.geogebras[index] = card
    else {
        val pt = board.viewport.screenToWorld(width/2f,height/2f,.5f,0f)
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
    board.listener?.onSelectionChanged(true)
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.exportSelectionPayload(): SelectionPayload? {
    val b = selectionBounds ?: return null
    val page = board.viewPage()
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

internal fun CardInteractionController.importSelectionPayload(payload: SelectionPayload, whole: Boolean = false) {
    if (board.readOnlyReferenceMode) return
    val center = board.viewport.screenToWorld(width / 2f, height / 2f, .5f, 0f)
    val added = payload.place(if (whole) A4_WIDTH/2 else center.x, if (whole) A4_HEIGHT/2 else center.y,
        if (pageBoundary != null) A4_WIDTH else null,
        if (pageBoundary != null) A4_HEIGHT else null)
    val page = board.viewPage()
    board.pushUndoSnapshot(page)
    clearSelection()
    page.strokes.addAll(added.strokes); selectedStrokeIds.addAll(added.strokes.map { it.id })
    page.formulas.addAll(added.formulas); selectedFormulaIds.addAll(added.formulas.map { it.id })
    page.texts.addAll(added.texts); selectedTextIds.addAll(added.texts.map { it.id })
    page.graphs.addAll(added.graphs); selectedGraphIds.addAll(added.graphs.map { it.id })
    page.videos.addAll(added.videos); selectedVideoIds.addAll(added.videos.map { it.id })
    page.images.addAll(added.images); selectedImageIds.addAll(added.images.map { it.id })
    page.geogebras.addAll(added.geogebras); selectedGgbIds.addAll(added.geogebras.map { it.id })
    recomputeSelectionBounds()
    board.listener?.onSelectionChanged(selectionBounds != null)
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.addTeachingFormula(latex: String) {
    if (board.readOnlyReferenceMode || latex.isBlank()) return
    val page = board.viewPage()
    val center = board.viewport.screenToWorld((width + referenceInset) / 2f, height / 2f, .5f, 0f)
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
    board.pushUndoSnapshot(page)
    clearSelection()
    page.formulas.add(card)
    selectedFormulaIds.add(card.id)
    recomputeSelectionBounds()
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.addFormulaCard(latex: String, bgColor: Int = Color.TRANSPARENT) {
    if (board.readOnlyReferenceMode) return
    val page = board.viewPage()
    val y = 130f + (page.formulas.size % 7) * 120f
    board.pushUndoSnapshot(board.viewPage())
    page.formulas.add(FormulaCard(x = 90f, y = y, latex = latex, bgColor = bgColor))
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.addTextCard(worldX: Float, worldY: Float, text: String) {
    if (board.readOnlyReferenceMode) return
    if (!board.onPaper(worldX, worldY)) return
    val page = board.viewPage()
    board.pushUndoSnapshot(board.viewPage())
    page.texts.add(TextCard(x = insertX(worldX), y = insertY(worldY), text = text, color = board.activeColor))
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.selectedGraph() = board.viewPage().graphs.firstOrNull { it.id in selectedGraphIds }?.copy()

internal fun CardInteractionController.saveGraph(card: GraphCard) {
    if (board.readOnlyReferenceMode) return
    val graphs = board.viewPage().graphs
    val index = graphs.indexOfFirst { it.id == card.id }
    board.pushUndoSnapshot(board.viewPage())
    if (index >= 0) graphs[index] = card
    else if (board.onPaper(card.x, card.y)) graphs.add(card) else return
    recomputeSelectionBounds()
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.addVideoCard(card: VideoCard) {
    if (board.readOnlyReferenceMode) return
    if (!board.onPaper(card.x, card.y)) return
    board.pushUndoSnapshot(board.viewPage())
    board.viewPage().videos.add(card)
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.addImageCard(base64Png: String, width: Float = 460f, height: Float = 320f) {
    if (board.readOnlyReferenceMode) return
    val page = board.viewPage()
    val y = 150f + (page.images.size % 4) * 60f
    board.pushUndoSnapshot(board.viewPage())
    page.images.add(ImageCard(x = 120f, y = y, width = width, height = height, imageBase64 = base64Png))
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.insertReference(png:String, aspect:Float, panelLeft:Float, panelRight:Float) {
    if (board.readOnlyReferenceMode) return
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
    board.pushUndoSnapshot(board.viewPage())
    board.viewPage().images.add(card)
    selectedImageIds.add(card.id)
    recomputeSelectionBounds()
    board.notifyHistoryAndSave()
}

internal fun CardInteractionController.referenceTarget() = board.viewPage()
