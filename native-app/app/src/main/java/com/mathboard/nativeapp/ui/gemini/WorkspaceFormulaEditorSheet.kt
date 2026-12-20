package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.math.LiveLatexPreviewView
import com.mathboard.nativeapp.math.NativeMathRenderer

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
internal fun FormulaEditorSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var latex by remember(state.formulaInitialLatex) {
        mutableStateOf(state.formulaInitialLatex.ifBlank { "f(x) = \\frac{1}{2}x^2 - 2x + 1" })
    }
    var selectedBg by remember(state.editingFormulaId, state.formulaBgColor) {
        mutableStateOf(state.formulaBgColor)
    }
    val bgChoices = remember {
        listOf(
            android.graphics.Color.TRANSPARENT to "透明",
            android.graphics.Color.parseColor("#FFFFFF") to "纯白",
            android.graphics.Color.parseColor("#FFFBEB") to "米黄",
            android.graphics.Color.parseColor("#EFF6FF") to "淡蓝",
            android.graphics.Color.parseColor("#ECFDF5") to "浅绿",
            android.graphics.Color.parseColor("#1E293B") to "深灰"
        )
    }
    val isDarkBg = selectedBg == android.graphics.Color.parseColor("#1E293B")
    val inkColor = when {
        selectedBg == android.graphics.Color.TRANSPARENT -> MaterialTheme.colorScheme.onSurface.toArgb()
        isDarkBg -> android.graphics.Color.parseColor("#F8FAFC")
        else -> android.graphics.Color.parseColor("#0F172A")
    }
    val previewSurfaceColor = if (selectedBg == android.graphics.Color.TRANSPARENT) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        Color(selectedBg)
    }
    val symbols = listOf("\\frac{}{}", "\\sqrt{}", "^{}", "_{}", "\\int", "\\sum", "\\pi", "\\theta", "\\Delta", "\\mathbb{R}", "\\le", "\\ge", "\\neq", "\\pm", "\\infty", "\\\\")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)
    ) {
        if (!state.insertWide) Text("LaTeX 公式编辑器", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            if (NativeMathRenderer.isPublicationFontReady) "KaTeX 专业数学印刷字体实时排版" else "实时原生公式排版",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = GeminiTokens.CardShape,
            color = previewSurfaceColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, GeminiTokens.CardShape)
        ) {
            AndroidView(
                factory = { ctx -> LiveLatexPreviewView(ctx).apply { textColor = inkColor; this.latex = latex } },
                update = { v -> v.textColor = inkColor; v.latex = latex },
                modifier = Modifier.fillMaxSize()
            )
        }
        // Formula Card Background Picker (Transparent default + curated tints)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("卡片背景", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            bgChoices.forEach { (bgInt, label) ->
                val sel = selectedBg == bgInt
                FilterChip(
                    selected = sel,
                    onClick = {
                        selectedBg = bgInt
                        state.formulaBgColor = bgInt
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }
        OutlinedTextField(
            value = latex,
            onValueChange = { latex = it },
            label = { Text("输入 LaTeX（支持 $...$ / $$...$$ 多块拆分）") },
            minLines = 2,
            shape = GeminiTokens.FieldShape,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            symbols.forEach { sym ->
                FilledTonalButton(
                    onClick = { latex += sym },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(sym, fontSize = 12.5.sp)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = {
                if (latex.isNotBlank()) { state.activeSheet = null; state.editingFormulaId = null; actions.onSendLatexToGeoGebra(latex) }
            }) { Text("发到 GeoGebra") }
            Spacer(Modifier.width(10.dp))
            Button(onClick = {
                if (latex.isNotBlank()) {
                    val editId = state.editingFormulaId
                    state.activeSheet = null
                    state.editingFormulaId = null
                    if (editId != null) actions.onUpdateFormulaCard(editId, latex.trim(), selectedBg)
                    else actions.onInsertFormulaBlocks(latex, selectedBg)
                }
            }) { Text(if (state.editingFormulaId != null) "保存修改" else "插入公式卡片") }
        }
        Spacer(Modifier.height(14.dp))
    }
}
