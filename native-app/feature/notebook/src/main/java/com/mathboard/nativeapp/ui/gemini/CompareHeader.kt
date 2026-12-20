package com.mathboard.nativeapp.ui.gemini

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.model.CanvasMode

@Composable
fun CompareHeader(state: SplitCompareState, actions: NotebookActions, tick: Int, desk:ComparisonDesk) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(2) { i ->
            val p = if (i == 0) state.left else state.right
            var menu by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f), contentAlignment = if (i == 0) Alignment.CenterStart else Alignment.CenterEnd) {
            WorkspacePill {
                Row(Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment=Alignment.CenterVertically) {
                    if (state.active.ordinal == i) Box(Modifier.padding(start=7.dp).size(7.dp).background(MaterialTheme.colorScheme.primary,CircleShape))
                    Box {
                        Row(Modifier.clip(CircleShape).clickable {menu=true}.padding(9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){ Icon(Icons.Rounded.Book,"选本",Modifier.size(17.dp)); Text(p.doc.title,Modifier.widthIn(max=116.dp),fontSize=14.sp,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis);Icon(Icons.Rounded.ArrowDropDown,null,Modifier.size(16.dp)) }
                        DropdownMenu(menu,{ menu = false }) {
                            if (menu) {
                                val docs by produceState(emptyList<com.mathboard.nativeapp.storage.BookSummary>(),tick) {
                                    value = actions.bookSummaries().filter { it.mode == CanvasMode.A4_PAGED }
                                }
                                Text("仅支持 A4 讲义对照",Modifier.padding(12.dp),color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(i==0) {
                        HorizontalDivider()
                        listOf("PDF","图库").forEachIndexed { index,title ->
                            DropdownMenuItem({Text(title+" 预览")},{
                                menu=false
                                actions.changePane(1,0,null,false)
                                actions.toggleCompare()
                                desk.openReference(index == 1)
                            })
                        }
                    }
                                docs.forEach { book ->
                                    DropdownMenuItem({ Text(book.title) }, {
                                        menu = false
                                        actions.selectBook(book.id,i)
                                    })
                                }
                            }
                        }
                    }
                    IconButton({ actions.changePane(i,-1,null,false) },Modifier.size(36.dp),enabled=p.pageIndex>0) { Icon(Icons.Rounded.ChevronLeft,"上一页") }
                    Text("${p.pageIndex+1}/${p.doc.pages.size}", fontSize=13.sp, fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold)
                    IconButton({ actions.changePane(i,1,null,false) },Modifier.size(36.dp),enabled=p.pageIndex<p.doc.pages.lastIndex) { Icon(Icons.Rounded.ChevronRight,"下一页") }
                    Surface(onClick={actions.changePane(i,0,null,true)},shape=CircleShape,
                        color=if(state.active.ordinal==i) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.padding(horizontal=11.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            val tint = if(state.active.ordinal==i) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            Icon(if(p.readOnly) Icons.Rounded.Lock else Icons.Rounded.Edit,if(p.readOnly) "解锁编辑" else "锁定只读",Modifier.size(16.dp),tint=tint)
                            Text(if(p.readOnly) "只读" else "编辑",fontSize=12.sp,color=tint)
                        }
                    }
                }
            }
            }
            if (i == 0) WorkspacePill {
                val colors = MaterialTheme.colorScheme
                IconButton({ desk.toggleProjection() }, Modifier.size(38.dp)) {
                    Box(Modifier.size(34.dp).background(if (desk.panel) colors.primaryContainer else Color.Transparent, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Cast, "投屏", Modifier.size(20.dp),
                            if (desk.panel) colors.onPrimaryContainer else colors.onSurface)
                    }
                }
                IconButton(actions::swapPanes,Modifier.size(38.dp)){Icon(Icons.Rounded.SwapHoriz,"交换两栏")}
                IconButton({actions.copyAcross(true)},Modifier.size(38.dp)){Icon(Icons.Rounded.ContentCopy,"复制整页到另一侧",Modifier.size(19.dp))}
                VerticalDivider(Modifier.height(18.dp))
                IconButton(actions::toggleCompare,Modifier.size(38.dp)){Icon(Icons.Rounded.Close,"退出对照",Modifier.size(20.dp))}
            }
        }
    }
}

@Composable
fun CompareDivider(desk: ComparisonDesk) {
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
            Box(Modifier.size(6.dp,48.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
    }
}
