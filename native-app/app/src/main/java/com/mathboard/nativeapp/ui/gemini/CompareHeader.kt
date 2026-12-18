package com.mathboard.nativeapp.ui.gemini

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.mathboard.nativeapp.feature.presentation.Studio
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
internal fun CompareHeader(state: SplitCompareState, actions: GeminiWorkspaceActions, tick: Int, desk:Studio) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(2) { i ->
            val p = if (i == 0) state.left else state.right
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f), contentAlignment = if (i == 0) Alignment.CenterStart else Alignment.CenterEnd) {
            val lift by animateDpAsState(if (state.active.ordinal == i) 5.dp else 2.dp, spring(stiffness = 500f))
            Surface(shape = CircleShape,shadowElevation = lift) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    if(i==0) {
                        Text("笔记",color=Color(0xff1a73e8))
                        listOf("PDF","图库").forEachIndexed { index,title ->
                            TextButton({
                                actions.changePane(1,0,null,false)
                                actions.toggleCompare()
                                desk.showNotes=false
                                desk.folder=index==1
                                desk.open=true
                                desk.expanded=true
                            }) { Text(title) }
                        }
                    }
                    if (state.active.ordinal == i) Text("●",color=Color(0xff1a73e8))
                    Box {
                        TextButton({ menu = true }) { Text(p.doc.title.take(8)+" ▾") }
                        DropdownMenu(menu,{ menu = false }) {
                            if (menu) {
                                val docs by produceState(emptyList<com.mathboard.nativeapp.storage.BookSummary>(),tick) {
                                    value = actions.bookSummaries().filter { it.mode == CanvasMode.A4_PAGED }
                                }
                                Text("仅支持 A4 讲义对照",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
                                docs.forEach { book ->
                                    DropdownMenuItem({ Text(book.title) }, {
                                        menu = false
                                        actions.selectBook(book.id,i)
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
                    TextButton({desk.panel=!desk.panel}) { Text("投屏") }
                    TextButton(actions::swapPanes) { Text("⇄ 交换") }
                    TextButton({ actions.copyAcross(true) }) { Text(if (state.active.ordinal==0) "整页 →" else "← 整页") }
                    TextButton(actions::toggleCompare) { Text("退出对照") }
                }
            }
        }
    }
}

@Composable
internal fun CompareDivider(desk: Studio) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val total=constraints.maxWidth.toFloat()
        val minFraction = minOf(.5f,320f/maxWidth.value)
        Box(Modifier.align(Alignment.CenterStart).offset(x=maxWidth*desk.fraction-14.dp)
            .size(28.dp,88.dp).pointerInput(total) {
                detectHorizontalDragGestures { change, dx ->
                    change.consume()
                    desk.adjust((desk.fraction+dx/total).coerceIn(minFraction,1f-minFraction))
                }
            },contentAlignment=Alignment.Center) {
            Box(Modifier.size(6.dp,48.dp).background(Color(0xff8294ad), CircleShape))
        }
    }
}
