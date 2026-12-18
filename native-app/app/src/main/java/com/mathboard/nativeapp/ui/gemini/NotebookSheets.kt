package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.mathboard.nativeapp.model.isHandwriting
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun BookshelfSheet(
    state: GeminiWorkspaceState,
    actions: GeminiWorkspaceActions,
    onDismissDrawer: (() -> Unit)? = null
) {
    val closeShelf = {
        onDismissDrawer?.invoke()
        state.activeSheet = null
    }
    var query by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }
    val shelfScope = androidx.compose.runtime.rememberCoroutineScope()
    val docs by androidx.compose.runtime.produceState(emptyList<com.mathboard.nativeapp.storage.BookSummary>(),refreshTick) { value = actions.bookSummaries() }
    val currentId = actions.onCurrentNotebook().id
    val filtered = docs.filter {
        query.isBlank() || it.title.contains(query, ignoreCase = true) || it.subject.contains(query, ignoreCase = true)
    }
    val accents = listOf(Color(0xFF0B57D0), Color(0xFF146C43), Color(0xFF7C3AED), Color(0xFFD97706), Color(0xFFC81E1E))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("共 ${docs.size} 本笔记本", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                actions.onCreateNotebook(docs.size)
                closeShelf()
            }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("新建笔记本")
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索笔记本标题或学科…") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        filtered.forEachIndexed { idx, doc ->
            val active = doc.id == currentId
            val accent = accents[idx % accents.size]
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        actions.selectBook(doc.id)
                        closeShelf()
                    }
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArtworkPreview(doc.cover, "笔记本封面", Modifier.size(58.dp, 82.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(doc.subject, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent, modifier = Modifier.weight(1f))
                            if (active) Text("当前", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(doc.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${doc.count} 页", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = { shelfScope.launch { actions.onDuplicateNotebook(doc.id); refreshTick++ } },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("复制", fontSize = 12.sp) }
                            if (docs.size > 1 && !active) {
                                TextButton(
                                    onClick = { actions.onDeleteNotebook(doc.id); refreshTick++ },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) { Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
internal fun PageNavSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val doc = actions.onCurrentNotebook()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("页面导览（共 ${doc.pages.size} 页）", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { state.activeSheet = null; actions.toggleCompare() }) { Text("左右对照") }
            Button(onClick = { actions.onAddPage(); if (!state.insertWide || !state.insertPinned) state.activeSheet = null }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("新增一页")
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(doc.pages) { idx, page ->
                val isCur = idx == state.pageIndex
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isCur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .width(132.dp)
                        .border(if (isCur) 2.dp else 1.dp, if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { actions.onJumpToPage(idx); if (!state.insertWide || !state.insertPinned) state.activeSheet = null }
                ) {
                    Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        PagePreview(page, state.paperTheme, idx)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("第 ${idx + 1} 页", fontSize = 12.sp, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            if (doc.pages.size > 1 && (!doc.design.coverPage || (idx > 0 && doc.pages.size > 2))) {
                                IconButton(onClick = { actions.onDeletePage(idx) }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删页", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        val page = doc.currentPage()
        var confirm by remember(page.id) { mutableStateOf(false) }
        if (confirm) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("仅清除本页钢笔、铅笔和荧光笔笔迹，保留图形与附件。", Modifier.weight(1f), fontSize = 14.sp)
                TextButton(onClick = { confirm = false }) { Text("取消") }
                TextButton(onClick = {
                    actions.onClearPageHandwriting()
                    state.activeSheet = null
                }) { Text("确认清除", color = MaterialTheme.colorScheme.error) }
            }
        } else {
            TextButton(enabled = page.strokes.any { it.tool.isHandwriting }, onClick = { confirm = true }) {
                Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("清除本页手写")
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}
