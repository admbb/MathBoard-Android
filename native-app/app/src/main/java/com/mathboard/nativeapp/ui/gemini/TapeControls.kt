package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.MainActivity

@Composable internal fun BoxScope.TapeControls(host:MainActivity) {
    val tape=host.canvasView.tape
    DisposableEffect(tape) { onDispose { tape.stop() } }
    if(tape.drawing.value) Button(onClick={tape.stop()},modifier=Modifier.align(Alignment.TopCenter).padding(top=84.dp)) {
        Text("拖画遮罩  ·  退出贴胶带")
    }
    tape.editing.value?.let { m->
        var draft by remember(m){mutableStateOf(m)}
        AlertDialog(
            shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
            onDismissRequest={tape.editing.value=null},title={Text("答案胶带")},text={
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(draft.label,{draft=draft.copy(label=it.take(60))},label={Text("提示文字")},shape=GeminiTokens.FieldShape)
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    listOf(0xff6366f1,0xff458dcc,0xffd59528,0xff778392).forEach { c->
                        IconToggleButton(checked = draft.color == c.toInt(), onCheckedChange = { draft=draft.copy(color=c.toInt()) },
                            modifier = Modifier.size(42.dp).semantics { contentDescription = "胶带颜色 " + c.toString(16) }) {
                            GeminiSwatch(Color(c), draft.color == c.toInt())
                        }
                    }
                }
                GeminiSwitchRow("斜纹",draft.striped,{draft=draft.copy(striped=it)})
                Text("拖动胶带移动，拖动右下角缩放。")
                TextButton(onClick={tape.update(m,null)}) { Text("删除胶带",color=MaterialTheme.colorScheme.error) }
            }
        },confirmButton={Button(onClick={tape.update(m,draft)}) {Text("完成")}})
    }
}

@Composable internal fun TapePdfChoice(host:MainActivity,dismiss:()->Unit) {
    fun export(keep:Boolean) {
        host.keepPdfTapes=keep
        dismiss()
        host.uiState.activeSheet=null
        host.onExportPdf()
    }
    AlertDialog(
        shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
        onDismissRequest=dismiss,title={Text("导出批注 PDF")},text={
        Text("自测卷会盖上所有胶带并将带胶带的页面合成为图片。解析版会忽略全部胶带。")
    },confirmButton={ Button(onClick={export(true)}) {Text("自测卷")} },
        dismissButton={ TextButton(onClick={export(false)}) {Text("完整解析版")} })
}
