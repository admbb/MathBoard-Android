package com.mathboard.nativeapp.ui.gemini

import androidx.compose.runtime.*
import androidx.compose.material3.TextButton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.CanvasMode

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
internal fun MoreHubSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.canvasMode == CanvasMode.A4_PAGED && !state.insertWide) {
            GeminiActionCard(Icons.Rounded.AutoStories, "A4 笔记本设置", "翻页手势、默认模板和封面", Modifier.fillMaxWidth()) {
                state.activeSheet = WorkspaceSheet.NOTEBOOK
            }
        }
        HistoryButton(actions)
        val host=actions as? com.mathboard.nativeapp.MainActivity
        var pdfOptions by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
        if(host!=null) {
            if(host.currentDoc.pages.any { it.tapes.isNotEmpty() }) {
                GeminiSectionCard {
                    GeminiSectionTitle("本页答案胶带")
                    Row {
                        TextButton(onClick={host.canvasView.tape.all(false)}) {Text("全部盖上")}
                        TextButton(onClick={host.canvasView.tape.all(true)}) {Text("全部揭开")}
                        TextButton(onClick={host.canvasView.tape.all(null)}) {Text("清除本页",color=MaterialTheme.colorScheme.error)}
                    }
                }
            }
            if(pdfOptions) TapePdfChoice(host) { pdfOptions=false }
        }
        fun exportPdf() {
            if(host?.currentDoc?.pages?.any { it.tapes.isNotEmpty() }==true) pdfOptions=true
            else {state.activeSheet=null;actions.onExportPdf()}
        }
        Text("导出、同步与偏好", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (state.insertWide) {
            @Composable fun action(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, click: () -> Unit) {
                Surface(onClick = click, modifier = Modifier.fillMaxWidth(), shape = GeminiTokens.CardShape,
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (state.canvasMode == CanvasMode.A4_PAGED) action("A4 笔记本设置", Icons.Rounded.AutoStories) { state.activeSheet = WorkspaceSheet.NOTEBOOK }
            action("导出批注 PDF", Icons.Rounded.PictureAsPdf) { exportPdf() }
            action("导出当前页 PNG", Icons.Rounded.Image) { state.activeSheet = null; actions.onExportPng() }
            action("专注全屏书写", Icons.Rounded.Fullscreen) { state.activeSheet = null; actions.onToggleFocusMode() }
            action("备份 .mathnote", Icons.Rounded.Save) { state.activeSheet = null; actions.onExportMathNote() }
            action("恢复 .mathnote", Icons.Rounded.UploadFile) { state.activeSheet = null; actions.onImportMathNote() }
            action("局域网协作与同步", Icons.Rounded.CloudSync) { state.activeSheet = WorkspaceSheet.LAN_SYNC }
            action("编辑笔记本信息", Icons.Rounded.Description) { state.activeSheet = WorkspaceSheet.RENAME_DOC }
            action("在线 AI 与 Orca", Icons.Rounded.Settings) { state.activeSheet = WorkspaceSheet.SETTINGS }
        } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.PictureAsPdf, "导出批注 PDF", "矢量高清讲义", Modifier.weight(1f)) {
                exportPdf()
            }
            GeminiActionCard(Icons.Rounded.Image, "导出当前页 PNG", "高分图片保存", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onExportPng()
            }
            GeminiActionCard(Icons.Rounded.Fullscreen, "专注全屏书写", "隐藏全部工具栏", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onToggleFocusMode()
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.Save, "备份 .mathnote", "完整矢量存档", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onExportMathNote()
            }
            GeminiActionCard(Icons.Rounded.UploadFile, "恢复 .mathnote", "导入已有备份", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onImportMathNote()
            }
            GeminiActionCard(Icons.Rounded.CloudSync, "局域网协作与同步", "房间与笔记同步", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.LAN_SYNC
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.Description, "编辑笔记本信息", "修改标题与学科", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.RENAME_DOC
            }
            GeminiActionCard(Icons.Rounded.Settings, "在线 AI 与 Orca", "模型、密钥、工作区", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.SETTINGS
            }
        }

        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Pencil 模式（S Pen 专用书写）", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("开启后 S Pen 书写，手指滑动平移画布不误画", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.stylusOnly,
                onCheckedChange = { actions.onToggleStylusOnly(it) }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("隐藏顶部系统状态栏", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("隐藏时间、电量与通知图标（下滑顶部边缘可临时查看）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.hideStatusBar,
                onCheckedChange = { actions.onToggleHideStatusBar(it) }
            )
        }
        Spacer(Modifier.height(14.dp))
    }
}
