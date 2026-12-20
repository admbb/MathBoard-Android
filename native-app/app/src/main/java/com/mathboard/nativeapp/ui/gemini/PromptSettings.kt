package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.mathboard.nativeapp.model.CustomQuickPrompt
import com.mathboard.nativeapp.model.TeachingStage
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.storage.SettingsRepository
import java.util.UUID

// Open the same settings section without disposing the conversation or changing the AI window mode.
@Composable
internal fun PromptSettingsDialog(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = GeminiTokens.SheetShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GeminiSectionTitle("AI 提示词与快捷模板", Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "关闭") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
                    PromptSettings()
                }
            }
        }
    }
}

// The caller owns scrolling. Updates from another settings surface are reflected immediately.
@Composable
internal fun PromptSettings() {
    val context = LocalContext.current
    val repo = remember(context) { SettingsRepository(context) }
    val preferences by repo.state.collectAsState()
    val stage = remember(preferences) { TeachingStage.restore(repo.stage) }
    val extra = repo.extraSystemPrompt
    val custom = repo.customStagePrompt(stage.name)
    val ocr = repo.customOcrPrompt
    var resetCount by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)) {
        GeminiSectionCard {
            GeminiSectionTitle("教学要求")
            Text("自动保存，下次提问生效。补充要求适用于所有学段，学段提示词留空时使用内置内容。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PromptField("全局附加教学要求", extra, { repo.extraSystemPrompt = it },
                "按中考压轴题体例分步讲解，优先给一题多解，不输出客套话")
            PromptField(stage.label + "系统提示词", custom,
                { repo.setCustomStagePrompt(stage.name, it) }, stage.systemPrompt)
            TextButton(onClick = { repo.setCustomStagePrompt(stage.name, "") },
                enabled = custom.isNotEmpty()) {
                Text("恢复当前学段默认")
            }
        }
        GeminiSectionCard {
            GeminiSectionTitle("在线公式 OCR")
            PromptField("识别提示词", ocr, { repo.customOcrPrompt = it },
                OnlineOcrClient.DEFAULT_SYSTEM_PROMPT)
            TextButton(onClick = { repo.customOcrPrompt = "" }, enabled = ocr.isNotEmpty()) {
                Text("恢复默认")
            }
        }
        key(resetCount) { TemplateSettings(repo) }
        OutlinedButton(onClick = { repo.resetAllPrompts(); resetCount++ }, modifier = Modifier.fillMaxWidth()) {
            Text("恢复全部默认提示词并清空模板")
        }
    }
}

@Composable
private fun PromptField(label: String, value: String, onChange: (String) -> Unit, hint: String) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), shape = GeminiTokens.FieldShape,
        label = { Text(label) }, placeholder = { Text(hint, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        minLines = 3, maxLines = 7
    )
}

@Composable
private fun TemplateSettings(repo: SettingsRepository) {
    val items by repo.quickPrompts.collectAsState(initial = remember(repo) { repo.loadCustomQuickPrompts() })
    var editing by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var capture by remember { mutableStateOf(false) }
    fun fill(item: CustomQuickPrompt?) {
        editing = item?.id
        title = item?.title.orEmpty()
        prompt = item?.prompt.orEmpty()
        capture = item?.captureCanvas == true
    }
    GeminiSectionCard {
        GeminiSectionTitle("快捷提问模板  ${items.size} / ${SettingsRepository.MAX_QUICK_PROMPTS}")
        Text("点击助教中的模板会直接发送。开启截图后，当前画布将一同发送给所选模型。",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (item in items) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (item.captureCanvas) "附带画布截图" else "仅提示词",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { fill(item) }) { Icon(Icons.Rounded.Edit, "编辑 " + item.title) }
                IconButton(onClick = {
                    repo.saveCustomQuickPrompts(items.filterNot { it.id == item.id })
                    if (editing == item.id) fill(null)
                }) { Icon(Icons.Rounded.Delete, "删除 " + item.title, tint = MaterialTheme.colorScheme.error) }
            }
        }
        if (items.size < SettingsRepository.MAX_QUICK_PROMPTS || editing != null) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true,
                shape = GeminiTokens.FieldShape, label = { Text("模板标题") })
            PromptField("提示词内容", prompt, { prompt = it }, "例如，找出解题过程中的第一处错误并给出提示")
            GeminiSwitchRow("附带画布截图", capture, { capture = it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (editing != null) TextButton(onClick = { fill(null) }) { Text("取消编辑") }
                Button(enabled = title.isNotBlank() && prompt.isNotBlank(), onClick = {
                    val entry = CustomQuickPrompt(editing ?: UUID.randomUUID().toString(), title.trim(), prompt.trim(), capture)
                    repo.saveCustomQuickPrompts(if (editing == null) items + entry else
                        items.map { if (it.id == editing) entry else it })
                    fill(null)
                }) { Text(if (editing == null) "添加模板" else "保存修改") }
            }
        }
    }
}
