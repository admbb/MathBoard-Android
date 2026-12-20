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
internal fun RenameDocSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var title by remember { mutableStateOf(state.docTitle) }
    var subject by remember { mutableStateOf(state.docSubject) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)) {
        if (!state.insertWide) Text("编辑笔记本信息", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("笔记本标题") }, singleLine = true, shape = GeminiTokens.FieldShape, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("学科标签") }, singleLine = true, shape = GeminiTokens.FieldShape, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { state.activeSheet = null }) { Text("取消") }
            Button(onClick = { actions.onRenameNotebook(title.trim(), subject.trim()); state.activeSheet = null }) { Text("保存") }
        }
        Spacer(Modifier.height(14.dp))
    }
}
