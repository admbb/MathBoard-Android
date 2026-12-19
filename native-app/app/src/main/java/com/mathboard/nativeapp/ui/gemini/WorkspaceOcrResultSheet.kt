package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.math.LiveLatexPreviewView
import com.mathboard.nativeapp.network.*
import kotlinx.coroutines.launch

@Composable
internal fun OcrResultSheet(
    state: GeminiWorkspaceState,
    actions: GeminiWorkspaceActions,
    router: OfflineOcrRouter,
) {
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val source = router.last
    var text by remember(state.ocrResultLatex) { mutableStateOf(state.ocrResultLatex) }
    var kind by
        remember(source) { mutableStateOf(router.lastKind ?: router.target(router.lastMode)) }
    var task by remember(source) { mutableStateOf(router.lastMode) }
    var outputMode by remember(source) { mutableStateOf(router.lastMode) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val formula = !state.ocrResultIsText && outputMode == OcrTaskMode.FORMULA
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GeminiSectionTitle(if (state.ocrResultIsText) "手写转文字" else "识别结果")
        if (source != null && !state.ocrResultIsText) {
            DisposableEffect(source) {
                onDispose { if (router.last === source) router.clearInput() }
            }
            val engine = router.engines.first { it.kind == kind }
            val status by engine.status.collectAsState()
            fun rerun(next: OfflineOcrKind, mode: OcrTaskMode) {
                if (busy) return
                task = mode
                kind = next
                message = ""
                if (!router.engines.first { it.kind == next }.status.value.ready) return
                busy = true
                scope.launch {
                    try {
                        val answer = router.retry(mode, next)
                        text = answer
                        state.ocrResultLatex = answer
                        outputMode = mode
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        message = e.message ?: "识别失败"
                    } finally {
                        busy = false
                    }
                }
            }
            LaunchedEffect(source) {
                if (router.autoStart) {
                    router.autoStart = false
                    rerun(kind, task)
                }
            }
            GeminiSegmentedTabs(
                OfflineOcrKind.entries.map { it.title },
                kind.ordinal,
                { i -> rerun(OfflineOcrKind.entries[i], if (i == 0) OcrTaskMode.FORMULA else task) },
            )
            GeminiSegmentedTabs(
                OcrTaskMode.entries.map { it.label },
                task.ordinal,
                { i ->
                    rerun(
                        if (i == 0) kind else OfflineOcrKind.PADDLE_VL_09B,
                        OcrTaskMode.entries[i],
                    )
                },
            )
            if (busy || status.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(if (busy) "正在本机识别 · " + kind.title else status.message)
            } else if (!status.ready) {
                Text(status.message.ifBlank { "此模式需要 " + kind.title + "，下载后可原图重识。" })
                Button({ router.manage(engine) }) { Text("下载 " + (status.total / 1000000) + " MB") }
            } else OutlinedButton({ rerun(kind, task) }) { Text("原图重新识别") }
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
            if (text.isNotBlank())
                Text(
                    "当前结果 · " + (router.lastKind?.title ?: "本机") + " · " + outputMode.label,
                    style = MaterialTheme.typography.bodySmall,
                )
        }
        if (formula && text.isNotBlank())
            Surface(
                shape = GeminiTokens.CardShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().height(92.dp),
            ) {
                AndroidView(
                    factory = { LiveLatexPreviewView(it) },
                    update = {
                        it.textColor = color
                        it.latex = text
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                state.ocrResultLatex = it
            },
            enabled = !busy,
            label = { Text(if (formula) "LaTeX 公式" else "识别内容（可编辑）") },
            minLines = 2,
            maxLines = 8,
            shape = GeminiTokens.FieldShape,
            modifier = Modifier.fillMaxWidth(),
        )
        val enabled = text.isNotBlank() && !busy
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                {
                    state.activeSheet = null
                    if (formula)
                        actions.onReplaceStrokesWithFormula(text.trim(), state.formulaBgColor)
                    else actions.onReplaceStrokesWithText(text.trim())
                },
                Modifier.weight(1f),
                enabled = enabled,
            ) {
                Text("替换原手写")
            }
            FilledTonalButton(
                {
                    state.activeSheet = null
                    if (formula) actions.onInsertFormulaBlocks(text.trim(), state.formulaBgColor)
                    else actions.onInsertTextNearStrokes(text.trim())
                },
                Modifier.weight(1f),
                enabled = enabled,
            ) {
                Text(if (formula) "插入公式卡片" else "插入文本")
            }
        }
        if (formula)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    {
                        state.formulaInitialLatex = text
                        state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
                    },
                    enabled = enabled,
                ) {
                    Text("进一步编辑")
                }
                OutlinedButton(
                    {
                        state.activeSheet = null
                        actions.onSendLatexToGeoGebra(text)
                    },
                    enabled = enabled,
                ) {
                    Text("发到 GeoGebra")
                }
            }
        OutlinedButton(
            {
                router.assistantDraft = text
                state.aiInitialIncludeCanvas = false
                state.activeSheet = null
                state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
                state.showGeminiAi = true
            },
            enabled = enabled,
        ) {
            Text("送到 AI 助手输入框")
        }
    }
}
