package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
internal fun VideoInsertSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var url by remember { mutableStateOf("") }
    var ts by remember { mutableStateOf("00:00") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)
    ) {
        if (!state.insertWide) Text("插入视频笔记卡片", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("可直接粘贴抖音分享文案、B 站或 YouTube 链接。视频受限时可从卡片外部打开。", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(
            onClick = {
                state.activeSheet = null
                actions.onPickLocalVideo()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("选择本地视频", fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider()
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("视频链接、抖音分享文案或 BV 号") },
            maxLines = 4,
            shape = GeminiTokens.FieldShape,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = ts,
            onValueChange = { ts = it },
            label = { Text("时间戳备注（例如 05:20）") },
            singleLine = true,
            shape = GeminiTokens.FieldShape,
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { state.activeSheet = null }) { Text("取消") }
            Spacer(Modifier.width(8.dp))
            Button(enabled = url.isNotBlank(), onClick = {
                val u = url.trim(); val t = ts.trim()
                state.activeSheet = null
                actions.onInsertVideoUrl(u, t)
            }) { Text("解析并插入") }
        }
        Spacer(Modifier.height(14.dp))
    }
}
