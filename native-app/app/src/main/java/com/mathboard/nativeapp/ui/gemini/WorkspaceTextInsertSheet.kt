package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
internal fun TextInsertSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var text by remember(state.editingTextId, state.editingTextInitial) { mutableStateOf(state.editingTextInitial) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)) {
        if (!state.insertWide) Text(if (state.editingTextId != null) "编辑文本注释" else "插入文本注释", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("输入文字内容（支持多行）") },
            minLines = 3,
            shape = GeminiTokens.FieldShape,
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { state.editingTextId = null; state.activeSheet = null }) { Text("取消") }
            Button(enabled = text.isNotBlank(), onClick = {
                val editId = state.editingTextId
                val pt = state.textInsertWorldPoint
                state.editingTextId = null
                state.editingTextInitial = ""
                if (editId != null) actions.onUpdateTextCard(editId, text.trim())
                else if (pt != null) actions.onInsertTextAt(pt.first, pt.second, text.trim())
                else actions.onInsertTextCenter(text.trim())
                state.activeSheet = null
            }) { Text(if (state.editingTextId != null) "保存修改" else "插入画布") }
        }
        Spacer(Modifier.height(14.dp))
    }
}
