package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.collab.CollabSessionController
import kotlinx.coroutines.launch

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
fun LanSyncSheet(
    room: CollabSessionController?,
    serverUrl: () -> String,
    save: (String) -> Unit,
    push: suspend (String) -> String,
    pull: suspend (String) -> String,
    showTitle: Boolean = true
) {
    var url by remember { mutableStateOf(serverUrl()) }
    var status by remember { mutableStateOf("可与桌面端 / Homelab Sync 服务双向同步当前笔记本。") }
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)) {
        if (showTitle) GeminiSectionTitle("局域网协作与同步")
        room?.let { CollabRoomSheet(it) }
        GeminiSectionCard {
        GeminiSectionTitle("多设备同步")
        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("MathBoard Sync HTTPS 地址") }, singleLine = true, shape = GeminiTokens.FieldShape, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = {
                status = "正在上传…"
                scope.launch { status = push(url) }
            }) { Text("上传当前笔记") }
            FilledTonalButton(onClick = {
                status = "正在拉取…"
                scope.launch { status = pull(url) }
            }) { Text("拉取云端版本") }
        }
        Text(status, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = { save(url) }) { Text("保存并关闭") }
        }
        }
        Spacer(Modifier.height(14.dp))
    }
}
