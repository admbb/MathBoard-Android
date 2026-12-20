package com.mathboard.nativeapp.ui.gemini

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mathboard.nativeapp.MainActivity
import com.mathboard.nativeapp.canvas.*
import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.model.ToolType
import kotlinx.coroutines.*
import org.json.JSONArray

@Composable internal fun LibraryEntry(state:GeminiWorkspaceState,actions:GeminiWorkspaceActions,selection:Boolean,
    button:@Composable (()->Unit)->Unit) {
    val host=actions as? MainActivity ?: return
    var open by remember { mutableStateOf(false) }
    button { open=true }
    if(!open) return
    val store=remember { ExcalidrawLibStore(host.applicationContext) }
    val scope=rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(if(selection) 1 else 0) }
    var editing by remember { mutableStateOf<LibraryItem?>(null) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var mirror by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf(emptyList<LibraryItem>()) }
    var mine by remember { mutableStateOf(emptyList<LibraryItem>()) }
    var catalog by remember { mutableStateOf(emptyList<Pair<String,String>>()) }
    fun task(block:suspend ()->Unit) {
        if(busy) return
        busy=true;msg=""
        scope.launch {
            try { block() } catch(e:Exception) { msg="操作失败，请检查文件格式或网络" }
            finally { busy=false }
        }
    }
    suspend fun refresh() {
        local=withContext(Dispatchers.IO){store.local()}
        mine=withContext(Dispatchers.IO){store.personal()}
    }
    LaunchedEffect(Unit) {
        task {
            refresh()
            if(selection) {
                val data=requireNotNull(host.canvasView.exportSelectionPayload())
                val items=withContext(Dispatchers.Default){ExcalidrawCanvasConverter.encode(data)}
                editing=LibraryItem("我的元件 ${mine.size+1}",items)
            }
        }
    }
    val load=rememberLauncherForActivityResult(OpenDocument()) { uri->if(uri!=null) task {
        withContext(Dispatchers.IO) {
            val bytes=requireNotNull(host.contentResolver.openInputStream(uri)).use { input->
                val out=java.io.ByteArrayOutputStream()
                val buf=ByteArray(8192)
                while(true) {
                    val n=input.read(buf)
                    if(n<0) break
                    require(out.size()+n<=16777216)
                    out.write(buf,0,n)
                }
                out.toByteArray()
            }
            store.install(bytes)
        }
        refresh();tab=0;search="";msg="已导入"
    }}
    val export=rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri->if(uri!=null) task {
        withContext(Dispatchers.IO){requireNotNull(host.contentResolver.openOutputStream(uri)).use { it.write(store.export()) }}
        msg="已导出"
    }}
    fun close() { open=false }
    Dialog(onDismissRequest={close()}) {
        Surface(shape=GeminiTokens.SheetShape,border=GeminiTokens.FrameBorder,color=MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().heightIn(max=630.dp).padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Row {
                    GeminiSectionTitle("矢量元件库",Modifier.weight(1f))
                    TextButton(onClick={load.launch(arrayOf("*/*"))}) { Text("导入") }
                    TextButton(enabled=mine.isNotEmpty(),onClick={export.launch("我的元件.excalidrawlib")}) { Text("导出我的") }
                    TextButton(onClick={close()}) { Text("关闭") }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("本地","我的元件","官方市场").forEachIndexed { i,t->
                        FilterChip(tab==i,{tab=i;search=""},{Text(t)})
                    }
                }
                OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),singleLine=true,label={Text("搜索名称、分类或英文关键词")},shape=GeminiTokens.FieldShape)
                if(busy || msg.isNotBlank()) Text(if(busy)"正在处理…" else msg)
                if(tab==2) {
                    GeminiSwitchRow("使用镜像加速",mirror,{mirror=it})
                    Button(enabled=!busy,onClick={task { catalog=withContext(Dispatchers.IO){store.catalog(mirror)} }}) {Text("获取官方目录")}
                }
                LazyVerticalGrid(GridCells.Fixed(if(tab==2)1 else 2),Modifier.weight(1f,false),
                    horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    if(tab==2) items(catalog.filter { it.first.contains(search,true) }) { item->
                        TextButton(enabled=!busy,onClick={task {
                            withContext(Dispatchers.IO){store.download(item.second,mirror)}
                            refresh();msg="已安装到本地"
                        }}) {Text("＋ 安装  "+item.first, maxLines=3)}
                    } else items((if(tab==0)local else mine).filter { (it.name+it.tag).contains(search,true) }) { item->
                        val payload by produceState<SelectionPayload?>(null,item) {
                            value=withContext(Dispatchers.Default){runCatching { ExcalidrawCanvasConverter.convert(item.elements) }.getOrNull()}
                        }
                        Surface(shape=GeminiTokens.CardShape,color=MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.padding(10.dp)) {
                                val ready=payload
                                Column(Modifier.clickable(enabled=ready!=null) {
                                    if(host.canvasView.readOnlyReferenceMode) msg="请先解锁当前页"
                                    else if(ready!=null) {
                                        actions.onSelectTool(ToolType.LASSO)
                                        host.canvasView.importSelectionPayload(ready)
                                        state.activeSheet=null;state.insertOpen=false;close()
                                    }
                                }) {
                                    Canvas(Modifier.fillMaxWidth().height(90.dp).background(Color.White)) {
                                        val c=drawContext.canvas.nativeCanvas
                                        val save=c.save()
                                        c.translate(size.width/2,size.height/2)
                                        val factor=size.minDimension/390f
                                        c.scale(factor,factor)
                                        val paint=android.graphics.Paint(1)
                                        ready?.strokes?.forEach { s->
                                            paint.color=s.color;paint.strokeWidth=s.width
                                            s.points.zipWithNext { p,q-> c.drawLine(p.x,p.y,q.x,q.y,paint) }
                                        }
                                        ready?.texts?.forEach { paint.color=it.color;paint.textSize=it.fontSize;c.drawText(it.text,it.x,it.y+it.fontSize,paint) }
                                        c.restoreToCount(save)
                                    }
                                    Text(item.name+" "+item.tag,maxLines=1)
                                }
                                if(tab==1) TextButton(onClick={editing=item}) {Text("管理")}
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { item->
        var name by remember(item){mutableStateOf(item.name)}
        var tag by remember(item){mutableStateOf(item.tag)}
        fun update(remove:Boolean) = task {
            val rest=mine.filterNot { it.id==item.id }
            withContext(Dispatchers.IO) { store.write(if(remove) rest else listOf(item.copy(name=name.trim(),tag=tag))+rest) }
            refresh();editing=null;search=""
        }
        AlertDialog(
            shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
            onDismissRequest={editing=null},title={Text("我的元件")},text={
            Column {
                OutlinedTextField(name,{name=it},label={Text("名称")},shape=GeminiTokens.FieldShape)
                OutlinedTextField(tag,{tag=it},label={Text("分类标签")},shape=GeminiTokens.FieldShape)
                if(item in mine) TextButton(onClick={update(true)}) {Text("删除元件",color=MaterialTheme.colorScheme.error)}
            }
        },confirmButton={Button(enabled=!busy&&name.isNotBlank(),onClick={update(false)}) {Text("保存")}},
        dismissButton={TextButton(onClick={editing=null}) {Text("取消")}})
    }
}
