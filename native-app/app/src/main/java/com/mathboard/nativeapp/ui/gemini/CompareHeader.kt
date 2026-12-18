package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.model.CanvasMode

@Composable
internal fun CompareHeader(state: SplitCompareState, actions: GeminiWorkspaceActions, tick: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(2) { i ->
            val p = if (i == 0) state.left else state.right
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f), contentAlignment = if (i == 0) Alignment.CenterStart else Alignment.CenterEnd) {
            Surface(shape = CircleShape,shadowElevation = 3.dp) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    if (state.active.ordinal == i) Text("●",color=Color(0xff1a73e8))
                    Box {
                        TextButton({ menu = true }) { Text(p.doc.title.take(8)+" ▾") }
                        DropdownMenu(menu,{ menu = false }) {
                            if (menu) {
                                val docs by produceState(emptyList<com.mathboard.nativeapp.model.NotebookDoc>(),tick) {
                                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        actions.onListNotebooks().filter { it.mode == CanvasMode.A4_PAGED }
                                    }
                                }
                                docs.forEach { book ->
                                    DropdownMenuItem({ Text(book.title) }, {
                                        menu = false
                                        actions.changePane(i,0,book,false)
                                    })
                                }
                            }
                        }
                    }
                    IconButton({ actions.changePane(i,-1,null,false) },Modifier.size(36.dp),enabled=p.pageIndex>0) { Text("◀") }
                    Text("${p.pageIndex+1}/${p.doc.pages.size}")
                    IconButton({ actions.changePane(i,1,null,false) },Modifier.size(36.dp),enabled=p.pageIndex<p.doc.pages.lastIndex) { Text("▶") }
                    TextButton({ actions.changePane(i,0,null,true) }) { Text(if (p.readOnly) "只读 · 解锁" else "编辑 · 锁定") }
                }
            }
            }
            if (i == 0) Surface(shape=CircleShape,shadowElevation=3.dp) {
                Row {
                    TextButton(actions::swapPanes) { Text("⇄ 交换") }
                    TextButton({ actions.copyAcross(true) }) { Text(if (state.active.ordinal==0) "整页 →" else "← 整页") }
                    TextButton(actions::toggleCompare) { Text("退出对照") }
                }
            }
        }
    }
}
