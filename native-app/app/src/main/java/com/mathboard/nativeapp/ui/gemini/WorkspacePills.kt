package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.CanvasMode
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun GeminiTopBar(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val colors = MaterialTheme.colorScheme
    var tools by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val inline = maxWidth >= 620.dp
        val compact = maxWidth < 530.dp
        val button = Modifier.size(if (compact) 32.dp else 38.dp)
        WorkspacePill(Modifier.align(Alignment.CenterStart).widthIn(max = (maxWidth - if (compact) 180.dp else if (tools && maxWidth >= 620.dp) 414.dp else if(state.room?.running==true) 288.dp else 250.dp).coerceAtLeast(80.dp))
            .onGloballyPositioned { state.topLeftBounds = it.boundsInRoot() }) {
            IconButton({ state.showBookshelfDrawer = true }, button) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, "书架", Modifier.size(21.dp))
            }
            Text(state.docTitle, Modifier.weight(1f, fill = false).widthIn(max = 192.dp)
                .clip(CircleShape).clickable { state.activeSheet = WorkspaceSheet.RENAME_DOC }
                .padding(horizontal = 6.dp, vertical = 7.dp),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                Row(Modifier.heightIn(min = 32.dp).clip(CircleShape).background(colors.primaryContainer).clickable { expanded = true }
                    .padding(start = 10.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (state.canvasMode == CanvasMode.A4_PAGED) "A4" else "无限",
                        color = colors.onPrimaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Rounded.ExpandMore, "切换模式", Modifier.size(16.dp), colors.onPrimaryContainer)
                }
                DropdownMenu(expanded, { expanded = false }) {
                    CanvasMode.entries.forEach { mode ->
                        DropdownMenuItem(text = { Text(mode.label) }, onClick = {
                            expanded = false
                            actions.onSelectCanvasMode(mode)
                        }, trailingIcon = {
                            if (mode == state.canvasMode) Icon(Icons.Rounded.Check, null)
                        })
                    }
                    if (state.canvasMode == CanvasMode.A4_PAGED) {
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("A4 笔记本设置") }, onClick = {
                            expanded = false
                            state.activeSheet = WorkspaceSheet.NOTEBOOK
                        })
                    }
                }
            }
        }
        WorkspacePill(Modifier.align(Alignment.CenterEnd).onGloballyPositioned { state.topRightBounds = it.boundsInRoot() }) {
            @Composable
            fun action(title: String, selected: Boolean, click: () -> Unit, icon: @Composable () -> Unit) {
                IconButton(click, button.semantics { contentDescription = title; this.selected = selected }) {
                    Box(Modifier.size(if (compact) 30.dp else 34.dp).clip(CircleShape)
                        .background(if (selected) colors.primaryContainer else Color.Transparent),
                        contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides
                            if (selected) colors.onPrimaryContainer else colors.onSurface) { icon() }
                    }
                }
            }
            val d = state.desk

            fun preview() {
                d.open = true
                d.expanded = !d.expanded
                d.panel = false
                state.insertOpen = false
                state.activeToolSettingsTarget = null
            }
            val castTint = when {
                d.frozen || d.black -> Color(0xffd78110)
                d.live -> Color(0xff009768)
                else -> null
            }
            Box {
                action(if (tools) "收起预览、投屏、对照" else "展开预览、投屏、对照",
                    tools || d.expanded || d.panel, { tools = !tools }) {
                    Icon(if(tools) Icons.Rounded.KeyboardDoubleArrowRight else Icons.Rounded.KeyboardDoubleArrowLeft,
                        null, Modifier.size(20.dp), castTint ?: LocalContentColor.current)
                }
                if(!inline) DropdownMenu(tools,{tools=false}) {
                    DropdownMenuItem({Text("局域网协作")},{tools=false;state.activeSheet=WorkspaceSheet.LAN_SYNC})
                    DropdownMenuItem({Text("资料预览")},{tools=false;preview()},leadingIcon={Icon(Icons.Rounded.FolderOpen,null)})
                    DropdownMenuItem({Text("演播投屏")},{tools=false;d.panel=!d.panel},leadingIcon={Icon(Icons.Rounded.Cast,null,tint=castTint ?: LocalContentColor.current)})
                    DropdownMenuItem({Text("左右对照")},{tools=false;actions.toggleCompare()},leadingIcon={Icon(Icons.Rounded.ViewWeek,null)})
                }
            }
            if (inline && tools) {
                action("资料预览",d.expanded,::preview) { Icon(Icons.Rounded.FolderOpen,null,Modifier.size(21.dp)) }
                action("演播投屏",d.panel,{d.panel=!d.panel}) { Icon(Icons.Rounded.Cast,null,Modifier.size(20.dp),castTint ?: LocalContentColor.current) }
                action("左右对照",false,actions::toggleCompare) { Icon(Icons.Rounded.ViewWeek,null,Modifier.size(21.dp)) }
                VerticalDivider(Modifier.height(18.dp).padding(horizontal=3.dp))
            }
            state.room?.let { room ->
                if (room.running) {
                    val online = room.status == "已连接"
                    val dark = colors.surface.luminance() < .5f
                    val bg = if (!online) colors.errorContainer else if (dark) Color(0xFF133A22) else Color(0xFFE6F4EA)
                    val fg = if (!online) colors.error else if (dark) Color(0xFF81C995) else Color(0xFF137333)
                    Row(Modifier.height(34.dp).clip(CircleShape).background(bg)
                        .clickable { state.activeSheet = WorkspaceSheet.LAN_SYNC }
                        .semantics { contentDescription = "局域网协作，${room.status}，${room.members.size} 人" }
                        .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(7.dp).background(fg, CircleShape))
                        Text(room.members.size.toString(), color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else if (inline && tools) action("局域网协作", false, { state.activeSheet = WorkspaceSheet.LAN_SYNC }) {
                    Icon(Icons.Rounded.GroupAdd, null, Modifier.size(21.dp))
                }
            }
            action("AI", state.showGeminiAi, {
                if (state.showGeminiAi) {
                    if (state.aiWindowMode == AiWindowMode.MINIMIZED) state.aiWindowMode = AiWindowMode.FLOATING
                    else state.showGeminiAi = false
                } else {
                    state.aiInitialIncludeCanvas = false
                    if (state.aiWindowMode == AiWindowMode.MINIMIZED) state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
                    state.showGeminiAi = true
                }
            }) { GeminiSparkleIcon(size = 21.dp) }
            action("GeoGebra", state.geoGebraOpen, actions::onToggleGeoGebra) {
                Canvas(Modifier.size(23.dp)) {
                    rotate(-32f) {
                        val rx = size.width * .405f
                        val ry = size.height * .285f
                        drawOval(colors.onSurface, center - Offset(rx, ry), androidx.compose.ui.geometry.Size(2*rx, 2*ry),
                            style = Stroke(1.7.dp.toPx()))
                        repeat(5) {
                            val a = 2 * Math.PI * it / 5
                            val point = center + Offset(rx * cos(a).toFloat(), ry * sin(a).toFloat())
                            drawCircle(colors.onSurface, 2.65.dp.toPx(), point)
                            drawCircle(Color(0xffaaa3ff), 1.8.dp.toPx(), point)
                        }
                    }
                }
            }
            action("书签", state.isBookmarked, actions::onToggleBookmark) {
                Icon(if (state.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    null, Modifier.size(21.dp))
            }
            if (!compact) action("页面导览", false, { state.activeSheet = WorkspaceSheet.PAGE_NAV }) {
                Icon(Icons.Rounded.ViewAgenda, null, Modifier.size(19.dp))
            }
            action("更多", false, { state.activeSheet = WorkspaceSheet.MORE_HUB }) {
                Icon(Icons.Rounded.MoreVert, null, Modifier.size(21.dp))
            }
        }
    }
}

@Composable
internal fun PagePill(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions, modifier: Modifier) {
    WorkspacePill(modifier) {
        IconButton({ actions.onNavigatePage(-1) }, Modifier.size(32.dp), enabled = state.pageIndex > 0) {
            Icon(Icons.Rounded.ChevronLeft, "上一页", Modifier.size(19.dp))
        }
        Text("${state.pageIndex + 1}/${state.pageCount}", Modifier.clip(CircleShape)
            .clickable { state.activeSheet = WorkspaceSheet.PAGE_NAV }.padding(4.dp),
            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        IconButton({ actions.onNavigatePage(1) }, Modifier.size(32.dp), enabled = state.pageIndex + 1 < state.pageCount) {
            Icon(Icons.Rounded.ChevronRight, "下一页", Modifier.size(19.dp))
        }
        VerticalDivider(Modifier.height(16.dp))
        Text("${state.zoomPercent}%", Modifier.clip(CircleShape).clickable { actions.onResetZoom() }
            .padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
    }
}
