package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.ui.TeachingPalette

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
@Composable
internal fun BrushPaperSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.canvasMode == CanvasMode.A4_PAGED) {
            TextButton(onClick = { state.activeSheet = WorkspaceSheet.NOTEBOOK }) { Text("A4 笔记本设置") }
        }
        Text("纸张与常用色", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

        // Curated swatches with Notability-style white checkmark + quick-slot management
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(TeachingPalette.curatedSwatches) { _, c ->
                val sel = c == state.activeColor
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(if (sel) 2.5.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .padding(3.dp)
                        .clickable { actions.onSelectColor(c) }
                ) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(c)))
                    if (sel) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "已选中",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val inQuick = state.quickColors.contains(state.activeColor)
            FilledTonalButton(
                enabled = !inQuick && state.quickColors.size < 10,
                onClick = { actions.onAddQuickColor(state.activeColor) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(if (inQuick) "已在快捷笔色" else "+ 加入快捷笔色 (${state.quickColors.size}/10)", fontSize = 12.sp)
            }
            if (inQuick && state.quickColors.size > 1) {
                TextButton(
                    onClick = { actions.onRemoveQuickColor(state.activeColor) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("移出快捷栏", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        }

        // Material 3 Switches
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("钢笔与铅笔停笔自动规整", fontSize = 14.5.sp)
            Switch(checked = state.autoStraighten, onCheckedChange = { actions.onToggleAutoStraighten(it) })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("S Pen 专用防误触（手指仅拖动画布）", fontSize = 14.5.sp)
            Switch(checked = state.stylusOnly, onCheckedChange = { actions.onToggleStylusOnly(it) })
        }

        HorizontalDivider()

        Text("纸张模板", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperStyle.values().forEach { ps ->
                FilterChip(
                    selected = !state.pageHasArt && !state.pageIsPdf && state.paperStyle == ps,
                    enabled = !state.pageIsPdf && !(state.design.coverPage && state.pageIndex == 0),
                    onClick = { actions.onSelectPaperStyle(ps) },
                    label = { Text(ps.label, fontSize = 12.sp) }
                )
            }
        }

        Text("IPS 护眼主题（自动同步明暗界面）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperTheme.values().forEach { pt ->
                val active = state.paperTheme == pt
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(pt.pageColor),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(if (active) 2.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { actions.onSelectPaperTheme(pt) }
                ) {
                    Text(
                        text = pt.label.substringBefore("（"),
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isDark) Color.White else Color(0xFF1C1C1E),
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}
