package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.graphics.Bitmap
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
import kotlinx.coroutines.launch

internal fun MainActivity.calculateInk() {
    val ink=canvasView.getSelectedOrRecentStrokes().toList()
    if (!canvasView.hasSelectedHandwriting() || ink.isEmpty()) return
    lifecycleScope.launch {
        try {
            val image=com.mathboard.nativeapp.ink.InkRasterizer.render(ink,1280)
            try { localOcrEngine.rememberInput(image,true) } finally { image.recycle() }
            val text=localOcrEngine.retry(com.mathboard.nativeapp.network.OcrTaskMode.FORMULA)
            val expression=if(text.contains("begin{cases}")) text else com.mathboard.nativeapp.math.CalcLatexFormatter.clean(text)
            uiState.calculatorSeed=expression
            uiState.calculatorWindowMode=com.mathboard.nativeapp.ui.gemini.AiWindowMode.FLOATING
            uiState.activeSheet=WorkspaceSheet.CALCULATOR
        } catch(e:Exception) {
            if(e is kotlinx.coroutines.CancellationException) throw e
            Toast.makeText(this@calculateInk,e.message?:"请检查离线公式模型",Toast.LENGTH_LONG).show()
        }
    }
}

internal fun MainActivity.runOcr() {
    val targeted = canvasView.hasSelection()
    val useLocal = uiState.useLocalFormulaOcr
    Toast.makeText(
        this,
        if (useLocal) "正在离线识别…"
        else if (targeted) "正在识别选区公式…" else "正在识别当前页手写公式…",
        Toast.LENGTH_SHORT
    ).show()
    val strokes = if (useLocal && (!targeted || canvasView.hasSelectedHandwriting())) canvasView.getSelectedOrRecentStrokes().toList() else emptyList()
    if (useLocal && strokes.isNotEmpty()) {
        try {
            recognizeBitmap(com.mathboard.nativeapp.ink.InkRasterizer.render(strokes,1280), true, ink=true)
        } catch (e: IllegalArgumentException) {
            Toast.makeText(this, e.message, Toast.LENGTH_SHORT).show()
        }
    } else recognizeBitmap(canvasView.exportInkOnlyForOcrBitmap(),useLocal)
}

internal fun MainActivity.recognizeBitmap(bmp:Bitmap,useLocal:Boolean,ink:Boolean=false) {
    lifecycleScope.launch {
        try {
            uiState.ocrResultIsText = false
            if (useLocal) {
                localOcrEngine.rememberInput(bmp,ink)
                localOcrEngine.autoStart=true
                uiState.ocrResultLatex=""
            } else {
                localOcrEngine.clearInput()
                uiState.ocrResultLatex=ocrClient.recognizeBitmap(bmp)
            }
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
    localOcrEngine.manage(localOcrEngine.engines.first())
}

internal fun MainActivity.cancelLocalFormulaModel() {
    localOcrEngine.engines.first().cancelDownload()
}

internal fun MainActivity.deleteLocalFormulaModel() {
    localOcrEngine.manage(localOcrEngine.engines.first(), delete = true)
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
                localOcrEngine.clearInput()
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
