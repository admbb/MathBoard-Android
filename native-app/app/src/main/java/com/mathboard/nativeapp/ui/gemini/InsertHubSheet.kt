package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.ToolType

@Composable
internal fun InsertHubSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions, side: Boolean) {
    fun closeIfNeeded() {
        if (!side || !state.insertPinned) {
            state.insertOpen = false
            state.activeSheet = null
        }
    }
    fun route(sheet: WorkspaceSheet) {
        if (!side || !state.insertPinned) state.insertOpen = false
        state.activeSheet = sheet
    }
    Surface(shape = GeminiTokens.SheetShape, border = if(side) GeminiTokens.FrameBorder else null, color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = if (side) 8.dp else 0.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("插入到画布", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                if (side) {
                    GeminiPinButton(state.insertPinned, { state.insertPinned = it })
                }
                IconButton(onClick = { state.insertOpen = false; state.activeSheet = null }) {
                    Icon(Icons.Rounded.Close, "关闭")
                }
            }
            @Composable fun section(name: String) {
                Text(name, Modifier.padding(top = 10.dp, bottom = 2.dp), color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            @Composable fun entry(icon: ImageVector, name: String, subtitle: String? = null, click: () -> Unit) {
                Row(Modifier.fillMaxWidth().clip(GeminiTokens.CardShape).clickable(onClick = click).padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GeminiActionIcon(icon)
                    Spacer(Modifier.width(14.dp))
                    Column { Text(name, fontSize = 15.sp); if (subtitle != null)
                        Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            section("常用快捷")
            entry(Icons.Rounded.Brush,"答案胶带","拖画遮盖 · 轻触揭开 · 长按管理") {
                val board=(actions as? com.mathboard.nativeapp.MainActivity)?.canvasView
                if(board!=null && !board.readOnlyReferenceMode) {
                    board.clearSelection()
                    board.tape.drawing.value=true
                    state.insertOpen=false;state.activeSheet=null
                }
            }
            entry(Icons.Rounded.ContentCopy, "剪贴板粘贴") { closeIfNeeded(); actions.onSmartClipboardPaste() }
            entry(Icons.Rounded.Image, "插入图片") { closeIfNeeded(); actions.onPickGalleryImage() }
            entry(Icons.Rounded.TextFields, "文本注释") {
                state.editingTextId = null; state.editingTextInitial = ""
                closeIfNeeded(); actions.onSelectTool(ToolType.TEXT)
            }
            section("数学与科学")
            LibraryEntry(state,actions,false) { launch ->
                entry(Icons.Rounded.Brush,"Excalidraw 元件库") { launch() }
            }
            entry(Icons.Rounded.Functions, "LaTeX 公式") {
                state.editingFormulaId = null; state.formulaInitialLatex = ""; route(WorkspaceSheet.FORMULA_EDITOR)
            }
            entry(Icons.Rounded.Calculate, "Rust 计算绘图") {
                state.graphToEdit = null; route(WorkspaceSheet.RUST_CALC)
            }
            entry(Icons.Rounded.ShowChart, "离线 GeoGebra") { closeIfNeeded(); actions.onToggleGeoGebra() }
            entry(Icons.Rounded.UploadFile, "导入 .ggb 卡片") { closeIfNeeded(); actions.onImportGgbCard() }
            entry(Icons.Rounded.Brush, "原生动态几何") { closeIfNeeded(); actions.onOpenDynamicGeo() }
            section("多媒体与文档")
            entry(Icons.Rounded.Slideshow, "教学课件 · Slidev") {
                state.insertOpen = false
                state.activeSheet = null
                state.courseOpen = true
            }
            entry(Icons.Rounded.PictureAsPdf, "导入 PDF 讲义") { closeIfNeeded(); actions.onImportPdf() }
            entry(Icons.Rounded.PlayCircleOutline, "视频笔记卡片") { route(WorkspaceSheet.VIDEO_INSERT) }
            section("AI 智能转换")
            entry(Icons.Rounded.AutoStories, "手写转公式", "使用套索选中手写内容") { closeIfNeeded(); actions.onRunOcr() }
            entry(Icons.Rounded.TextFields, "手写转文字", "使用套索选中手写内容") { closeIfNeeded(); actions.onConvertHandwritingToText() }
        }
    }
}
