package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.graphics.Bitmap
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
import kotlinx.coroutines.launch

internal fun MainActivity.runOcr() {
    val targeted = canvasView.hasSelection()
    val useLocal = uiState.useLocalFormulaOcr
    Toast.makeText(
        this,
        if (useLocal) "正在通过本地小模型离线识别公式…"
        else if (targeted) "正在识别选区公式…" else "正在识别当前页手写公式…",
        Toast.LENGTH_SHORT
    ).show()
    recognizeBitmap(canvasView.exportInkOnlyForOcrBitmap(),useLocal)
}

internal fun MainActivity.recognizeBitmap(bmp:Bitmap,useLocal:Boolean) {
    lifecycleScope.launch {
        try {
            val latex = if (useLocal) {
                localOcrEngine.recognizeBitmap(bmp)
            } else {
                ocrClient.recognizeBitmap(bmp)
            }
            uiState.ocrResultIsText = false
            uiState.ocrResultLatex = latex
            uiState.activeSheet = WorkspaceSheet.OCR_RESULT
        } catch (e: Throwable) {
            Toast.makeText(this@recognizeBitmap, e.message ?: "识别失败", Toast.LENGTH_LONG).show()
        } finally {
            bmp.recycle()
        }
    }
}

internal fun MainActivity.toggleUseLocalFormulaOcr(useLocal: Boolean) {
    uiState.useLocalFormulaOcr = useLocal
    settings.general
        .edit()
        .putBoolean("use_local_formula_ocr", useLocal)
        .apply()
}

internal fun MainActivity.downloadLocalFormulaModel() {
    lifecycleScope.launch { localOcrEngine.downloadModel() }
}

internal fun MainActivity.cancelLocalFormulaModel() {
    localOcrEngine.cancelDownload()
}

internal fun MainActivity.deleteLocalFormulaModel() {
    localOcrEngine.deleteModel()
    if (uiState.useLocalFormulaOcr) onToggleUseLocalFormulaOcr(false)
}

internal fun MainActivity.downloadHandwritingModel() {
    uiState.handwritingModelBusy = true
    lifecycleScope.launch {
        try {
            handwritingEngine.downloadModel()
            uiState.handwritingModelDownloaded = true
            Toast.makeText(this@downloadHandwritingModel, "离线中文手写识别模型已就绪", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            Toast.makeText(this@downloadHandwritingModel, "手写模型下载失败：${e.message}", Toast.LENGTH_LONG).show()
        } finally {
            uiState.handwritingModelBusy = false
        }
    }
}

internal fun MainActivity.deleteHandwritingModel() {
    uiState.handwritingModelBusy = true
    lifecycleScope.launch {
        try {
            handwritingEngine.deleteModel()
            uiState.handwritingModelDownloaded = false
            Toast.makeText(this@deleteHandwritingModel, "已删除离线手写识别模型", Toast.LENGTH_SHORT).show()
        } finally {
            uiState.handwritingModelBusy = false
        }
    }
}

internal fun MainActivity.convertHandwritingToText() {
    val strokes = canvasView.getSelectedOrRecentStrokes()
    if (strokes.isEmpty()) {
        Toast.makeText(this, "当前没有可转换的手写笔迹", Toast.LENGTH_SHORT).show()
        return
    }
    Toast.makeText(this, "正在离线识别手写文字…", Toast.LENGTH_SHORT).show()
    lifecycleScope.launch {
        try {
            val text = handwritingEngine.recognizeStrokes(strokes)
            if (text.isBlank()) {
                Toast.makeText(this@convertHandwritingToText, "未识别到清晰文字，请写工整后重试", Toast.LENGTH_SHORT).show()
            } else {
                uiState.handwritingModelDownloaded = true
                uiState.ocrResultIsText = true
                uiState.ocrResultLatex = text
                uiState.activeSheet = WorkspaceSheet.OCR_RESULT
            }
        } catch (e: Throwable) {
            Toast.makeText(this@convertHandwritingToText, "手写转文字失败：${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}

internal fun MainActivity.replaceStrokesWithFormula(latex: String, bgColor: Int) {
    canvasView.replaceSelectedStrokesWithFormula(latex, bgColor)
    writes.request(currentDoc)
    Toast.makeText(this, "已替换原手写为公式卡片", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.replaceStrokesWithText(text: String) {
    canvasView.replaceSelectedStrokesWithText(text)
    writes.request(currentDoc)
    Toast.makeText(this, "已替换原手写为文本", Toast.LENGTH_SHORT).show()
}

internal fun MainActivity.insertTextNearStrokes(text: String) {
    canvasView.insertTextNearStrokes(text)
    writes.request(currentDoc)
    Toast.makeText(this, "已插入识别文本", Toast.LENGTH_SHORT).show()
}
