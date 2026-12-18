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
    val signal = if (d.frozen || d.black) Color(0xffcc8218) else Color(0xff008765)
    if (d.live) {
        if (d.feed != Feed.SOURCE) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(if(state.compare!=null) 1f-d.fraction else 1f).border(2.dp,signal))
        Text(when { d.black -> "已黑屏"; d.frozen -> "画面已冻结"; else -> "投屏中 · "+d.feed.title },
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top=60.dp)
                .background(signal,RoundedCornerShape(18.dp)).padding(10.dp,4.dp),color=Color.White,fontSize=12.sp)
    }
    if (d.open) ReferencePane(d,signal,actions,state.compare!=null)
    if (d.panel) Surface(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top=62.dp,end=12.dp)
        .width(308.dp).heightIn(max=460.dp),shape=RoundedCornerShape(22.dp),shadowElevation=8.dp) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(if(d.live) "投屏中 · "+d.resolution else "演播投屏",Modifier.weight(1f))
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
                    if(d.feed!=Feed.SOURCE) Row {
                        ViewportPolicy.entries.forEachIndexed { i,p ->
                            TextButton({d.policy=p; d.refresh()},enabled=!d.frozen && d.policy!=p,modifier=Modifier.weight(1f)) {
                                Text(listOf("锁整页","铺页宽","跟随")[i],fontSize=12.sp)
                            }
                        }
                    }
                    Row {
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
    val fraction = d.externalFraction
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
    LaunchedEffect(page,comparing) { d.select(if(comparing) null else page); region=null }
    DisposableEffect(d) { onDispose { d.select(null); d.board.reserveReference(0f); scope.launch(NonCancellable) { d.pages.release() } } }
    fun go(i:Int) {
        if(i !in 0 until count) return
        if(folder) selected=images[i].uri else scope.launch { pdfList.scrollToItem(i) }
    }
    val density = LocalDensity.current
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
                    if(oldPage===d.board.referenceTarget()) d.board.insertReference(data,b.width.toFloat()/b.height,with(density){d.width.toPx()})
                    else hint("页面已切换，请重新插入")
                }
            } catch(e:Exception) { if(isActive) hint("摘录失败，请刷新或重新授权") }
            finally { busy=false }
        }
    }

    if (comparing) return
    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        val limit=if(maxWidth<620.dp) (maxWidth-48.dp).coerceAtLeast(1.dp) else maxWidth*.52f
        val w=if(maxWidth<620.dp) limit else (maxWidth*fraction).coerceIn(320.dp,limit)
        val occupied = if(d.expanded) with(density){(w+10.dp).toPx()} else 0f
        LaunchedEffect(w,occupied) {
            d.width=w+10.dp
            d.board.reserveReference(occupied)
        }
        val total=constraints.maxWidth.toFloat()
        AnimatedVisibility(d.expanded,enter=slideInHorizontally { -it },exit=slideOutHorizontally { -it }) {
            Row(Modifier.padding(start=10.dp,top=64.dp,bottom=12.dp).fillMaxHeight(),verticalAlignment=Alignment.CenterVertically) {
                Surface(Modifier.width(w).fillMaxHeight(),shape=RoundedCornerShape(20.dp),shadowElevation=8.dp,
                    border=if(d.live && d.feed!=Feed.BOARD) BorderStroke(2.dp,signal) else null) {
                    Column(Modifier.padding(horizontal=8.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            if(actions!=null) FilterChip(false,actions::toggleCompare,{Text("笔记")})
                            listOf("PDF",if(w<410.dp)"图库" else "图片文件夹").forEachIndexed { i,s ->
                                FilterChip(folder==(i==1),{
                                    d.folder=i==1
                                    crop=false
                                },{Text(s)})
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton({d.retract()}) {Icon(Icons.Rounded.FirstPage,"缩进")}
                            IconButton({d.open=false; d.retract()}) {Icon(Icons.Rounded.Close,"关闭资料")}
                        }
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
                                    OutlinedTextField(num,{num=it.filter(Char::isDigit)},Modifier.weight(1f),singleLine=true)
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
                                    Column(Modifier.padding(3.dp).border(1.dp,if(selected==item.uri) Color(0xff1976ff) else Color.LightGray,RoundedCornerShape(12.dp))
                                        .clickable {selected=item.uri;single=true}.padding(5.dp)) {
                                        Box {
                                            Preview(d.pages,src,true,false,null){}
                                            IconButton({insert(src)},Modifier.align(Alignment.TopEnd).background(Color.White, RoundedCornerShape(20.dp))) {
                                                Icon(Icons.Rounded.Add,"整图插入",tint=Color(0xff1455c6))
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
                    }
                }
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    IconButton({d.retract()},Modifier.width(26.dp).height(54.dp).background(Color(0xffdce7ff),RoundedCornerShape(topEnd=24.dp,bottomEnd=24.dp))) {
                        Icon(Icons.Rounded.ChevronLeft,"收起",tint=Color(0xff255ac1))
                    }
                    if(this@BoxWithConstraints.maxWidth>=620.dp) Box(Modifier.size(26.dp,80.dp).pointerInput(total) {
                        detectHorizontalDragGestures { change,dx ->
                            change.consume()
                            d.adjust((d.externalFraction+dx/total).coerceIn(320.dp.toPx()/total,.52f))
                        }
                    },contentAlignment=Alignment.Center) { Box(Modifier.size(5.dp,36.dp).background(Color.Gray,RoundedCornerShape(4.dp))) }
                }
            }
        }
        if(!d.expanded) Surface(onClick={d.expanded=true},modifier=Modifier.offset(y=maxHeight*.35f-44.dp)
            .size(32.dp,88.dp).systemGestureExclusion(),shadowElevation=4.dp,shape=RoundedCornerShape(topEnd=16.dp,bottomEnd=16.dp)) {
            Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.SpaceEvenly) {
                Icon(if(folder) Icons.Rounded.PhotoLibrary else Icons.Rounded.PictureAsPdf,null,Modifier.size(18.dp))
                Text(if(count==0)"—" else if(folder)"${index+1}/$count" else "P.${index+1}",fontSize=9.sp)
                Icon(Icons.Rounded.ChevronRight,"展开资料")
            }
        }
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
    var scale by remember(src){ mutableFloatStateOf(1f) }
    var pan by remember(src){ mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxWidth().aspectRatio(b.width.toFloat()/b.height).clipToBounds()
        .pointerInput(src,crop) {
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
            if(region!=null) Canvas(Modifier.fillMaxSize()) {
                drawRect(Color(0xff1875ee),Offset(region.left*size.width,region.top*size.height),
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
