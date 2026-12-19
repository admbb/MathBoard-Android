package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.math.LiveLatexPreviewView

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
internal fun OcrResultSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val inkColor = MaterialTheme.colorScheme.onSurface.toArgb()
    var editedValue by remember(state.ocrResultLatex, state.ocrResultIsText) { mutableStateOf(state.ocrResultLatex) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (state.ocrResultIsText) "手写文字识别完成" else "公式识别完成",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        if (!state.ocrResultIsText) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().height(92.dp)
            ) {
                AndroidView(
                    factory = { ctx -> LiveLatexPreviewView(ctx).apply { textColor = inkColor; latex = editedValue } },
                    update = { v -> v.textColor = inkColor; v.latex = editedValue },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        OutlinedTextField(
            value = editedValue,
            onValueChange = { editedValue = it; state.ocrResultLatex = it },
            label = { Text(if (state.ocrResultIsText) "识别结果（可直接微调）" else "LaTeX 公式（可直接微调）") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = editedValue.isNotBlank(),
                onClick = {
                    val v = editedValue.trim()
                    state.activeSheet = null
                    if (state.ocrResultIsText) actions.onReplaceStrokesWithText(v)
                    else actions.onReplaceStrokesWithFormula(v, state.formulaBgColor)
                },
                modifier = Modifier.weight(1f)
            ) { Text("替换原手写") }
            FilledTonalButton(
                enabled = editedValue.isNotBlank(),
                onClick = {
                    val v = editedValue.trim()
                    state.activeSheet = null
                    if (state.ocrResultIsText) actions.onInsertTextNearStrokes(v)
                    else actions.onInsertFormulaBlocks(v, state.formulaBgColor)
                },
                modifier = Modifier.weight(1f)
            ) { Text(if (state.ocrResultIsText) "插入文本" else "插入新卡片") }
        }
        if (!state.ocrResultIsText) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = {
                    state.formulaInitialLatex = editedValue
                    state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
                }) { Text("进一步编辑") }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = {
                    val l = editedValue
                    state.activeSheet = null
                    actions.onSendLatexToGeoGebra(l)
                }) { Text("发到 GeoGebra") }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}
