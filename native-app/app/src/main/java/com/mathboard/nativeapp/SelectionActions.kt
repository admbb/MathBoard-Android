package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.widget.Toast
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
import kotlinx.coroutines.launch

internal fun MainActivity.scaleSelection(factor: Float) {
    canvasView.scaleSelection(factor)
}

internal fun MainActivity.duplicateSelection() {
    canvasView.duplicateSelection()
    Toast.makeText(this, "已复制选中对象", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.deleteSelection() {
    canvasView.deleteSelection()
}

internal fun MainActivity.editSelectedCard() {
    canvasView.getSelectedFormulaCard()?.let { onFormulaDoubleTapped(it); return }
    canvasView.getSelectedTextCard()?.let { onTextDoubleTapped(it); return }
}

internal fun MainActivity.playSelectedVideo() {
    val vid = canvasView.getSelectedVideoCard() ?: return
    onVideoCardTapped(vid)
}

internal fun MainActivity.replaceSelectedVideoCover() {
    if (canvasView.getSelectedVideoCard() == null) return
    replaceVideoCoverLauncher.launch(arrayOf("image/*"))
}

internal fun MainActivity.sendSelectionToGeoGebra() {
    val latex = canvasView.getSelectedFormulaLatex()
    if (!latex.isNullOrBlank()) {
        geoGebraSidebar.sendLatexToGeoGebra(latex)
    } else {
        Toast.makeText(this, "请先选中一个 LaTeX 公式卡片再发送到 GeoGebra", Toast.LENGTH_SHORT).show()
    }
}

internal fun MainActivity.insertFormulaBlocks(rawLatex: String, bgColor: Int) {
    val blocks = splitMultiBlockLatex(rawLatex)
    var insertedFormulas = 0
    var textY = 120f
    blocks.forEach { (isMath, content) ->
        if (isMath) {
            canvasView.addFormulaCard(content, bgColor)
            insertedFormulas++
        } else {
            canvasView.addTextCard(90f, textY, content)
            textY += 72f
        }
    }
    writes.request(currentDoc)
    if (blocks.size > 1) Toast.makeText(this, "已自动识别并插入 $insertedFormulas 个公式与 ${blocks.size - insertedFormulas} 段文字", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.updateFormulaCard(id: String, newLatex: String, bgColor: Int) {
    canvasView.updateFormulaLatex(id, newLatex, bgColor)
    Toast.makeText(this, "公式已更新", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.sendLatexToGeoGebra(latex: String) {
    geoGebraSidebar.sendLatexToGeoGebra(latex)
}

internal fun MainActivity.saveGraph(card: GraphCard) {
    canvasView.saveGraph(card)
}

internal fun MainActivity.editGraph() {
    uiState.graphToEdit = canvasView.selectedGraph() ?: return
    uiState.activeSheet = WorkspaceSheet.RUST_CALC
}

internal fun MainActivity.insertTextAt(worldX: Float, worldY: Float, text: String) {
    canvasView.addTextCard(worldX, worldY, text)
    writes.request(currentDoc)
}

internal fun MainActivity.insertTextCenter(text: String) {
    canvasView.addTextCard(100f, 150f, text)
    writes.request(currentDoc)
}

internal fun MainActivity.updateTextCard(id: String, newText: String) {
    canvasView.updateTextContent(id, newText)
    Toast.makeText(this, "文本已更新", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.looksLikeLatex(raw: String): Boolean {
    return raw.contains("\\[") || raw.contains("$$") || raw.contains("\\frac") ||
        raw.contains("\\sqrt") || raw.contains("\\boxed") || raw.contains("\\int") ||
        raw.contains("\\sum") || raw.contains("\\pm")
}

/**
 * Splits mixed Chinese derivation text + \[...\] / $$...$$ multi-block LaTeX into ordered (isMath, content) pairs.
 */
internal fun MainActivity.splitMultiBlockLatex(raw: String): List<Pair<Boolean, String>> {
    val blockRegex = Regex("""\\\[([\s\S]+?)\\\]|\$\$([\s\S]+?)\$\$""")
    val matches = blockRegex.findAll(raw).toList()
    if (matches.isNotEmpty()) {
        val out = mutableListOf<Pair<Boolean, String>>()
        var cursor = 0
        for (m in matches) {
            val before = raw.substring(cursor, m.range.first).trim()
            if (before.isNotEmpty()) out.add(false to before)
            val expr = (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
            if (expr.isNotEmpty()) out.add(true to expr)
            cursor = m.range.last + 1
        }
        val tail = raw.substring(cursor).trim()
        if (tail.isNotEmpty()) out.add(false to tail)
        if (out.isNotEmpty()) return out
    }
    val paragraphs = raw.split(Regex("\\n\\s*\\n")).map { it.trim().trim('$') }.filter { it.isNotEmpty() }
    return if (paragraphs.size > 1) paragraphs.map { true to it } else listOf(true to raw.trim().trim('$'))
}
