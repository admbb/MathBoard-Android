package com.mathboard.nativeapp.ui.gemini

import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.*
import com.mathboard.nativeapp.storage.*
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

private suspend fun MainActivity.awaitSaved(id:String) {
    if(!java.io.File(filesDir,"mathboard_notebooks/$id/meta.json").exists()) writes.request(currentDoc)
    withTimeout(15000) { while(writes.pending(id)!=null) delay(60) }
    check(currentDoc.id==id)
}
private fun Throwable.hint() = if(this is IllegalStateException || this is IllegalArgumentException)
    message?.takeIf { !it.contains("://") } ?: "请核对配置与版本" else "操作失败，请检查网络、证书与存储空间"

@Composable internal fun DavCard(actions:GeminiWorkspaceActions) {
    val host=actions as? MainActivity ?: return
    val manager=host.repository.backups
    var s by remember { mutableStateOf(DavSettings()) }
    var msg by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    LaunchedEffect(manager) {
        runCatching { withContext(Dispatchers.IO){ manager.settings() } }
            .onSuccess { s=it;ready=true }.onFailure { msg="加密凭证暂不可用" }
    }
    fun runTask(op:suspend ()->String) {
        busy=true
        scope.launch {
            msg=runCatching { op() }.getOrElse { it.hint() }
            busy=false
        }
    }
    GeminiSectionCard {
        GeminiSectionTitle("WebDAV 增量备份")
        Text("自动备份更改过的笔记。请使用已创建的 HTTPS 目录。",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(s.url,{s=s.copy(url=it)},Modifier.fillMaxWidth(),label={Text("服务器目录")},singleLine=true,shape=GeminiTokens.FieldShape)
        OutlinedTextField(s.user,{s=s.copy(user=it)},Modifier.fillMaxWidth(),label={Text("账号")},singleLine=true,shape=GeminiTokens.FieldShape)
        OutlinedTextField(s.password,{s=s.copy(password=it)},Modifier.fillMaxWidth(),label={Text("应用密码")},singleLine=true,
            visualTransformation=PasswordVisualTransformation(),shape=GeminiTokens.FieldShape)
        GeminiSwitchRow("自动备份",s.auto,{s=s.copy(auto=it)})
        GeminiSwitchRow("仅 Wi-Fi 自动备份",s.wifi,{s=s.copy(wifi=it)})
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton(enabled=ready&&!busy,onClick={runTask { withContext(Dispatchers.IO){manager.testConnection(s);"连接成功"} }}) {Text("测试连接")}
            FilledTonalButton(enabled=ready&&!busy,onClick={runTask { manager.configure(s);"配置已保存" }}) { Text("保存") }
        }
        Button(enabled=ready&&!busy,onClick={runTask {
            val id=host.currentDoc.id
            manager.configure(s)
            host.awaitSaved(id)
            withContext(Dispatchers.IO){ manager.backup(id) }
        }}) { Text("保存并立即备份当前笔记") }
        if(busy || msg.isNotEmpty()) Text(if(busy) "处理中…" else msg,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable internal fun HistoryButton(actions:GeminiWorkspaceActions) {
    val host=actions as? MainActivity ?: return
    var show by remember { mutableStateOf(false) }
    GeminiActionRow("历史版本与回滚", Icons.Rounded.History) { show=true }
    if(!show) return
    val id=host.currentDoc.id
    val manager=host.repository.backups
    var cloud by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf(emptyList<String>()) }
    var chosen by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    LaunchedEffect(cloud,id) {
        rows=emptyList();msg="正在读取…";chosen=null
        val remote=cloud
        try {
            rows=withContext(Dispatchers.IO){ if(remote) manager.remote(id) else manager.local(id) }
            msg=if(rows.isEmpty()) "还没有历史版本" else "恢复前会自动保留当前版本"
        } catch(e:Exception) { if(isActive) msg=e.hint() }
    }
    AlertDialog(
        shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
        onDismissRequest={if(!busy) show=false},title={Text("历史版本")},text={
        Column {
            Row {
                listOf("本机","WebDAV").forEachIndexed { i,t ->
                    FilterChip(selected=cloud==(i==1),onClick={cloud=i==1},enabled=!busy,label={Text(t)})
                }
            }
            Text(msg)
            LazyColumn(Modifier.heightIn(max=320.dp)) {
                items(rows) { key ->
                    val time=SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA).format(Date(key.substringBefore('_').toLong()))
                    val label=when { "_before_" in key->"回滚前自动备份";"_conflict_" in key->"冲突副本";else->"" }
                    TextButton(enabled=!busy,onClick={chosen=key}) { Text((if(chosen==key) "✓ " else "")+time+" "+label) }
                }
            }
        }
    },dismissButton={TextButton(enabled=!busy,onClick={show=false}) {Text("关闭")}},confirmButton={
        Button(enabled=chosen!=null&&!busy,onClick={
            busy=true;msg="正在校验…"
            scope.launch {
                runCatching {
                    check(host.uiState.compare==null && host.uiState.room?.running!=true) { "请先退出对照及协作" }
                    val doc=withContext(Dispatchers.IO){ manager.load(id,chosen!!,cloud) }
                    host.awaitSaved(id)
                    val rev=host.writes.version()
                    withContext(Dispatchers.IO){manager.beforeRollback(id)}
                    check(host.writes.version()==rev && host.currentDoc.id==id) { "笔记已变化，请重试" }
                    host.selectNotebook(doc)
                    host.writes.request(doc)
                    host.awaitSaved(id)
                    show=false
                    host.uiState.activeSheet=null
                }.onFailure { msg=it.hint() }
                busy=false
            }
        }) {Text("恢复所选版本")}
    })
}
