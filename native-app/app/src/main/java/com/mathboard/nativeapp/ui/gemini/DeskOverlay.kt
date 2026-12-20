package com.mathboard.nativeapp.ui.gemini

import android.content.Intent
import android.graphics.Bitmap

import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.mathboard.nativeapp.feature.presentation.*
import com.mathboard.nativeapp.feature.reference.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

@Composable
internal fun BoxScope.DeskOverlay(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions? = null) {
    val d = state.desk
    val signal = if (d.frozen || d.black) GeminiTokens.StatusAmber else GeminiTokens.StatusGreen
    if (d.live) {
        if (d.feed != Feed.SOURCE) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(if(state.compare!=null) 1f-d.fraction else 1f).border(2.dp,signal))
        Text(when { d.black -> "已黑屏"; d.frozen -> "画面已冻结"; else -> "投屏中 · "+d.feed.title },
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top=60.dp)
                .background(signal,RoundedCornerShape(18.dp)).padding(10.dp,4.dp),color=Color.White,fontSize=12.sp)
    }
    if (d.open) ReferencePane(d,signal,actions,state.compare!=null)
    if (d.panel) Surface(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top=62.dp,end=12.dp)
        .width(308.dp).heightIn(max=460.dp),shape=GeminiTokens.SheetShape,color=MaterialTheme.colorScheme.surfaceContainerLow,shadowElevation=8.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    GeminiSectionTitle("演播投屏")
                    GeminiStatusDot(if(d.live) "投屏中 · "+d.resolution else "未连接",if(d.live) signal else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({d.panel=false}) { Icon(Icons.Rounded.Close,"关闭控制台") }
            }
            if (d.displays.isEmpty()) Text("未检测到独立副屏。请连接 HDMI 或无线显示器，并检查系统显示模式。",fontSize=14.sp)
            else {
                Text(d.displays.first().name,fontSize=12.sp)
                Feed.entries.forEach { f ->
                    FilterChip(selected=d.live && d.feed==f,onClick={d.show(f)},label={Text(if(state.compare!=null && f==Feed.BOARD) "仅投右侧板书" else f.title)},
                        enabled=!d.frozen && (f==Feed.BOARD || d.source!=null),modifier=Modifier.fillMaxWidth())
                }
                if (d.source==null) Text("打开左侧资料并选择文件后可投资料。",fontSize=12.sp)
                if(d.live) {
                    if(d.feed!=Feed.SOURCE) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        ViewportPolicy.entries.forEachIndexed { i,p ->
                            TextButton({d.policy=p; d.refresh()},enabled=!d.frozen && d.policy!=p,modifier=Modifier.weight(1f)) {
                                Text(listOf("锁整页","铺页宽","跟随")[i],fontSize=12.sp)
                            }
                        }
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Button({d.frozen=!d.frozen; d.refresh()}) {Text(if(d.frozen)"解冻" else "冻结")}
                        OutlinedButton({d.black=!d.black; d.refresh()}) {Text(if(d.black)"亮屏" else "黑屏")}
                    }
                    TextButton({d.disconnect(); d.panel=false}) { Text("退出独立投屏 · 恢复系统显示") }
                }
            }
        }
    }
}

@Composable
private fun ReferencePane(d:Studio,signal:Color, actions:GeminiWorkspaceActions?, comparing:Boolean) {
    val ctx = LocalContext.current
    val resolver = ctx.contentResolver
    val prefs = d.settings
    val scope = rememberCoroutineScope()
    val pdfList = rememberLazyListState()
    val grid = rememberLazyGridState()
    val folder = d.folder
    var pdf by remember { mutableStateOf(prefs.recent(false)) }
    var tree by remember { mutableStateOf(prefs.recent(true)) }
    var pages by remember { mutableIntStateOf(0) }
    var images by remember { mutableStateOf(emptyList<ReferenceImage>()) }
    var selected by remember { mutableStateOf<Uri?>(null) }
    var single by remember { mutableStateOf(false) }
    var recent by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var crop by remember { mutableStateOf(false) }
    var clean by remember { mutableStateOf(prefs.clean) }
    var region by remember { mutableStateOf<NormalizedRegion?>(null) }
    var jump by remember { mutableStateOf(false) }
    val index = if(folder) images.indexOfFirst { it.uri==selected }.coerceAtLeast(0) else pdfList.firstVisibleItemIndex
    val count = if(folder) images.size else pages
    val page = if(folder) images.getOrNull(index)?.let { SourcePage(it.uri,revision=it.modified+refresh) }
        else pdf?.takeIf {index<pages}?.let { SourcePage(it,index) }
    val uri = if(folder) tree else pdf
    fun hint(msg:String) = Toast.makeText(ctx,msg,Toast.LENGTH_SHORT).show()
    fun pick(u:Uri?,isFolder:Boolean) {
        d.choosing=false
        if(u==null) return
        runCatching { resolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onSuccess { prefs.rememberSource(isFolder,u) }
            .onFailure { hint("本次可读，重启后可能需要重新授权") }
        if(isFolder){ tree=u; images=emptyList(); selected=null; single=false }
        else { pdf=u; pages=0; scope.launch { pdfList.scrollToItem(0) } }
        refresh++
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){pick(it,false)}
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){pick(it,true)}
    fun choose(){
        d.choosing=true
        try {
            if(folder) treePicker.launch(tree) else pdfPicker.launch(arrayOf("application/pdf"))
        } catch(e:android.content.ActivityNotFoundException) {
            d.choosing=false
            hint("系统没有可用的文件选择器")
        }
    }
    LaunchedEffect(folder,uri,refresh,recent) {
        error=""
        if(uri==null) return@LaunchedEffect
        try {
            if(folder) {
                val rows=scanReferenceFolder(resolver,uri)
                images=if(recent) rows.sortedByDescending { it.modified } else rows
                if(selected!=null && rows.none { it.uri==selected }) { single=false; hint("图片已移除") }
                if(rows.none { it.uri==selected }) selected=images.firstOrNull()?.uri
                if(rows.isEmpty()) error="文件夹内没有 PNG、JPEG 或 WebP 图片"
            } else pages=withContext(Dispatchers.IO) {
                d.pages.access(resolver,uri) { it.pageCount }
            }
        } catch(e:Exception) {
            if(isActive) { error="无法读取资料，请重新选择并授权"; if(folder) images=emptyList() else pages=0 }
        }
    }
    LaunchedEffect(page,comparing,d.showNotes) { d.select(if(comparing || d.showNotes) null else page); region=null }
    DisposableEffect(d) { onDispose { d.select(null); d.board.reserveReference(0f); scope.launch(NonCancellable) { d.pages.release() } } }
    fun go(i:Int) {
        if(i !in 0 until count) return
        if(folder) selected=images[i].uri else scope.launch { pdfList.scrollToItem(i) }
    }
    fun insert(src:SourcePage,area:NormalizedRegion=fullPage,ocr:Boolean=false) {
        if(busy) return
        busy=true
        val oldPage=d.board.referenceTarget()
        scope.launch {
            try {
                val b=src.render(resolver,if(ocr)2048 else 1600,area,true,clean && !ocr,d.pages)
                if (ocr) { d.recognize(b); d.retract() }
                else {
                    val data=withContext(Dispatchers.Default) {
                        val buf=ByteArrayOutputStream()
                        check(b.compress(b.referenceFormat(),88,buf))
                        Base64.encodeToString(buf.toByteArray(),Base64.NO_WRAP)
                    }
                    if(oldPage===d.board.referenceTarget()) d.board.insertReference(data,b.width.toFloat()/b.height,d.previewLeft,d.previewRight)
                    else hint("页面已切换，请重新插入")
                }
            } catch(e:Exception) { if(isActive) hint("摘录失败，请刷新或重新授权") }
            finally { busy=false }
        }
    }

    if (comparing) return
    var bookId by remember { mutableStateOf<String?>(null) }
    var bookIndex by remember { mutableIntStateOf(0) }
    val tab=when { d.showNotes -> 0;folder -> 2;else -> 1 }
    val progress=when { d.showNotes -> "P."+(bookIndex+1); count==0 -> "—";folder -> (index+1).toString()+"/"+count;else -> "P."+(index+1) }
    ReferenceWindow(d,signal,tab,progress,{ next ->
        d.showNotes = next==0
        if(next!=0) d.folder=next==2
        crop=false
        region=null
        jump=false
    }) {
        if (d.showNotes && actions!=null) {
            NotePreview(d,actions,bookId,bookIndex) { id,n -> bookId=id; bookIndex=n }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton({choose()},Modifier.weight(1f)) {
                    Text(uri?.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
                        ?: if(folder)"选择图片文件夹" else "选择 PDF",maxLines=1,overflow=TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.ArrowDropDown,null)
                }
                if(folder){
                    IconButton({recent=!recent}) {Icon(if(recent) Icons.Rounded.Schedule else Icons.Rounded.SortByAlpha,"切换名称或时间排序")}
                    IconButton({refresh++}) {Icon(Icons.Rounded.Refresh,"刷新")}
                    IconButton({single=!single}) {Icon(if(single) Icons.Rounded.GridView else Icons.Rounded.Image,"网格或单图")}
                }
            }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotEmpty()) Text(error)
            if(page!=null) {
                Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
                    IconButton({go(index-1)},enabled=index>0){Icon(Icons.Rounded.ChevronLeft,"上一页")}
                    TextButton({jump=true}) { Text("${index+1}/$count") }
                    IconButton({go(index+1)},enabled=index+1<count){Icon(Icons.Rounded.ChevronRight,"下一页")}
                    FilterChip(crop,{crop=!crop; single=true; region=null},{Text("框选")})
                    FilterChip(clean,{ clean=!clean; prefs.clean=clean },{Text("去白底")})
                }
                if(jump) {
                    var num by remember { mutableStateOf("") }
                    Row {
                        OutlinedTextField(num,{num=it.filter(Char::isDigit)},Modifier.weight(1f),singleLine=true,shape=GeminiTokens.FieldShape)
                        TextButton({go((num.toIntOrNull()?:0)-1);jump=false}) {Text("跳转")}
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton({insert(page,region?:fullPage)},enabled=!busy) {Text(if(region!=null)"插入选区" else if(folder)"整图插入" else "整页插入")}
                    TextButton({insert(page,region?:fullPage,true)},enabled=!busy) {Text("Σ 转公式")}
                    if(crop) Text("单指或笔框选 · 双指缩放",fontSize=11.sp)
                }
                if(folder && !single) LazyVerticalGrid(GridCells.Fixed(2),state=grid) {
                    items(images,key={it.uri.toString()}) { item ->
                        val src=SourcePage(item.uri,revision=item.modified+refresh)
                        Column(Modifier.padding(3.dp).border(1.dp,if(selected==item.uri) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,RoundedCornerShape(12.dp))
                            .clickable {selected=item.uri;single=true}.padding(5.dp)) {
                            Box {
                                Preview(d.pages,src,true,false,null){}
                                IconButton({insert(src)},Modifier.align(Alignment.TopEnd)) {
                                    Box(Modifier.size(30.dp).shadow(2.dp, CircleShape).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .94f)),
                                        contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Add, "整图插入", Modifier.size(18.dp),
                                            MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                }
                            }
                            Text(item.name,maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=12.sp)
                        }
                    }
                } else if(folder) Box(Modifier.verticalScroll(rememberScrollState())) {
                    Preview(d.pages,page,false,crop,region){region=it}
                } else LazyColumn(state=pdfList,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    items(pages) { n ->
                        Preview(d.pages,SourcePage(page.uri,n),false,crop && n==index,if(n==index)region else null){ region=it }
                    }
                }
            }
            if(page==null && error.isEmpty() && uri==null) {
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                    FilledTonalButton({choose()}) {
                        Icon(if(folder) Icons.Rounded.PhotoLibrary else Icons.Rounded.PictureAsPdf,null,Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if(folder)"打开图片文件夹" else "打开 PDF 讲义")
                    }
                }
            }
        }
    }
}

@Composable
private fun NotePreview(d:Studio,actions:GeminiWorkspaceActions,selected:String?,index:Int,
    select:(String,Int)->Unit) {
    val current=actions.onCurrentNotebook()
    var menu by remember { mutableStateOf(false) }
    val books by produceState(emptyList<com.mathboard.nativeapp.storage.BookSummary>(),menu) {
        value=actions.bookSummaries()
    }
    val book=books.firstOrNull { it.id==(selected ?: current.id) }
    val id=book?.id ?: selected ?: current.id
    val count=if(id==current.id) current.pages.size else book?.count ?: (index+1)
    val n=(if(selected==null) current.activePageIndex else index).coerceIn(0,(count-1).coerceAtLeast(0))
    LaunchedEffect(id,n) { select(id,n) }
    Row(verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            TextButton({menu=true}) {
                Text(book?.title ?: current.title,Modifier.weight(1f,false),maxLines=1,overflow=TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ArrowDropDown,null)
            }
            DropdownMenu(menu,{menu=false}) {
                books.forEach { entry ->
                    DropdownMenuItem({Text(entry.title,maxLines=1,overflow=TextOverflow.Ellipsis)},
                        { menu=false;select(entry.id,0) })
                }
            }
        }
        IconButton({select(id,n-1)},enabled=n>0,modifier=Modifier.size(34.dp)){Icon(Icons.Rounded.ChevronLeft,"上一页")}
        Text((n+1).toString()+"/"+count,fontSize=12.sp)
        IconButton({select(id,n+1)},enabled=n+1<count,modifier=Modifier.size(34.dp)){Icon(Icons.Rounded.ChevronRight,"下一页")}
    }
    key(id,n) {
        var image by remember { mutableStateOf<Bitmap?>(null) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            try { image=d.previewNote(id,n) }
            catch(e:Exception){ if(isActive) failed=true }
        }
        val b=image
        if(b==null) Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
            if(failed) Text("无法读取此页，请重新选择笔记") else CircularProgressIndicator()
        } else Box(Modifier.verticalScroll(rememberScrollState())) { ZoomImage(b,false,null){} }
    }
}

@Composable
private fun Preview(pages:PdfPages,src:SourcePage,thumb:Boolean,crop:Boolean,region:NormalizedRegion?,onCrop:(NormalizedRegion)->Unit) {
    val resolver=LocalContext.current.contentResolver
    var bmp by remember(src,thumb){ mutableStateOf<Bitmap?>(null) }
    var failed by remember(src){mutableStateOf(false)}
    LaunchedEffect(src,thumb) {
        try { bmp=src.render(resolver,if(thumb)400 else 1600,pages=pages) }
        catch(e:Exception) { if(isActive) failed=true }
    }
    val b=bmp
    if(b==null) {
        Box(Modifier.fillMaxWidth().height(if(thumb)110.dp else 320.dp),contentAlignment=Alignment.Center) {
            if(failed) Text("读取失败，请刷新") else CircularProgressIndicator()
        }
        return
    }
    if(thumb) {
        Image(b.asImageBitmap(),null,Modifier.fillMaxWidth().height(110.dp))
        return
    }
    ZoomImage(b,crop,region,onCrop)
}

@Composable
private fun ZoomImage(b:Bitmap,crop:Boolean,region:NormalizedRegion?,onCrop:(NormalizedRegion)->Unit) {
    var scale by remember(b){ mutableFloatStateOf(1f) }
    var pan by remember(b){ mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().aspectRatio(b.width.toFloat()/b.height).clipToBounds()
        .pointerInput(b,crop) {
            awaitEachGesture {
                val down=awaitFirstDown(false,PointerEventPass.Initial)
                fun norm(p:Offset):Offset {
                    val q=(p-size.toOffset()/2f-pan)/scale+size.toOffset()/2f
                    return Offset((q.x/size.width).coerceIn(0f,1f),(q.y/size.height).coerceIn(0f,1f))
                }
                val first=norm(down.position)
                var multi=false
                do {
                    val ev=awaitPointerEvent(PointerEventPass.Initial)
                    val pointers=ev.changes.filter {it.pressed}
                    if(pointers.size>=2) multi=true
                    if(pointers.size>=2 || (!multi && !crop && scale>1f)) {
                        scale=(scale*ev.calculateZoom()).coerceIn(1f,4f)
                        val delta=pan+ev.calculatePan()
                        val limit=size.toOffset()*((scale-1)/2)
                        pan=Offset(delta.x.coerceIn(-limit.x,limit.x),delta.y.coerceIn(-limit.y,limit.y))
                        pointers.forEach {it.consume()}
                    } else if(crop && !multi && pointers.size==1) {
                        val p=norm(pointers.first().position)
                        if(kotlin.math.abs(p.x-first.x)>.005f && kotlin.math.abs(p.y-first.y)>.005f)
                            onCrop(NormalizedRegion.fromPoints(first.x,first.y,p.x,p.y))
                        pointers.first().consume()
                    }
                } while(ev.changes.any {it.pressed})
            }
        }) {
        Box(Modifier.fillMaxSize().graphicsLayer {scaleX=scale;scaleY=scale;translationX=pan.x;translationY=pan.y}) {
            Image(b.asImageBitmap(),null,Modifier.fillMaxSize())
            val selectionColor=MaterialTheme.colorScheme.primary
            if(region!=null) Canvas(Modifier.fillMaxSize()) {
                drawRect(selectionColor,Offset(region.left*size.width,region.top*size.height),
                    androidx.compose.ui.geometry.Size((region.right-region.left)*size.width,(region.bottom-region.top)*size.height),
                    style=Stroke(2.dp.toPx()/scale,pathEffect=PathEffect.dashPathEffect(floatArrayOf(10f,6f))))
            }
        }
    }
}
private fun IntSize.toOffset() = Offset(width.toFloat(),height.toFloat())

internal fun Bitmap.referenceFormat(): Bitmap.CompressFormat {
    // Keep mostly white worksheets, thin strokes and transparent cutouts lossless.
    var paper = 0
    var samples = 0
    for (y in 0 until height step maxOf(1,height/40)) {
        for (x in 0 until width step maxOf(1,width/40)) {
            val c = getPixel(x,y)
            if (c ushr 24 < 255) return Bitmap.CompressFormat.PNG
            if (minOf(c shr 16 and 255,c shr 8 and 255,c and 255) >= 235) paper++
            samples++
        }
    }
    return when {
        paper >= samples*.68f -> Bitmap.CompressFormat.PNG
        android.os.Build.VERSION.SDK_INT >= 30 -> Bitmap.CompressFormat.WEBP_LOSSY
        else -> Bitmap.CompressFormat.WEBP
    }
}
