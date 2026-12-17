package com.mathboard.nativeapp.ui.gemini

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import com.mathboard.nativeapp.network.OnlineOcrClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.network.OrcaAiClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val bitmap: Bitmap
)

data class GeminiChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val isStreaming: Boolean = false,
    val provider: String = "",
    val complete: Boolean = false,
    val status: String = ""
)

internal fun historyFor(messages: List<GeminiChatMessage>, provider: String) =
    messages.chunked(2).filter { pair ->
        pair.size == 2 && pair[0].isUser && !pair[1].isUser && pair[1].complete && pair[1].provider == provider
    }.takeLast(3).flatMap { listOf("user" to it[0].text, "assistant" to it[1].text) }

// Owned by the window host so a mode change doesn't dispose a running request.
internal class AssistantConversation(val scope: CoroutineScope) {
    val messages = mutableStateListOf<GeminiChatMessage>()
    val pending = mutableStateListOf<ChatAttachment>()
    val scroll = LazyListState()
    val input = mutableStateOf("")
    val busy = mutableStateOf(false)
    val job = mutableStateOf<Job?>(null)
    var includedCanvas = false
    var detached by mutableStateOf(false)
}

/**
 * Full Android Gemini-style Jetpack Compose + Material 3 Assistant Experience:
 * - Stage 1: Edge-to-Edge, Dynamic Color, Scaffold + LazyColumn + imePadding floating pill composer
 * - Stage 2: Kotlin Flow throttled SSE streaming + Markdown Block Renderer + Smart Scroll Anchoring
 * - Stage 3: AGSL Iridescent Aurora Shader + Per-chunk Fade-in + Multimodal Attachment Strip
 * - Stage 4: AudioRecord Live Waveform Sheet + System VoiceInteractionService integration
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GeminiAssistantScreen(
    chat: AssistantConversation,
    darkTheme: Boolean,
    orcaClient: OrcaAiClient,
    initialIncludeCanvas: Boolean,
    windowMode: AiWindowMode = AiWindowMode.DOCKED_RIGHT,
    onChangeWindowMode: (AiWindowMode) -> Unit = {},
    dragHandleModifier: Modifier = Modifier,
    onCaptureCanvasSnapshot: () -> Bitmap?,
    onCaptureSelectionSnapshot: () -> Bitmap?,
    onInsertFormulaToCanvas: (String) -> Unit,
    onInsertTextToCanvas: (String) -> Unit,
    onSendFormulaToGeoGebra: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onClose: () -> Unit
) {
    GeminiComposeTheme(darkTheme = darkTheme) {
        val context = LocalContext.current
        val scope = chat.scope
        val listState = chat.scroll
        val messages = chat.messages
        val pendingAttachments = chat.pending
        var inputText by chat.input
        var isInputFocused by remember { mutableStateOf(false) }
        var isStreaming by chat.busy
        var streamJob by chat.job
        val selectedProvider = orcaClient.getActiveProvider()
        var showAttachSheet by remember { mutableStateOf(false) }
        var showModelSheet by remember { mutableStateOf(false) }
        var showVoiceSheet by remember { mutableStateOf(false) }

        val chooseImage = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.GetContent()
        ) { uri ->
            if (uri != null) scope.launch {
                try {
                    val bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                        android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                            val w = info.size.width
                            val h = info.size.height
                            val scale = 1920f / maxOf(w, h)
                            if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1),
                                (h * scale).toInt().coerceAtLeast(1))
                        }
                    }
                    pendingAttachments.add(ChatAttachment(label = "本机图片", bitmap = bitmap))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Toast.makeText(context, "无法读取所选图片", Toast.LENGTH_SHORT).show()
                }
            }
        }

        // Stage 2: Smart Scroll Anchoring

        val isAtBottom by remember {
            derivedStateOf {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                layout.totalItemsCount == 0 || lastVisible >= layout.totalItemsCount - 2
            }
        }

        LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
            if (listState.isScrollInProgress && !isAtBottom) {
                chat.detached = true
            } else if (isAtBottom) {
                chat.detached = false
            }
        }

        // Scrolling belongs to the visible view. Dragging or minimizing must never cancel the network job.
        LaunchedEffect(messages.lastOrNull()?.text, messages.size) {
            if (messages.isNotEmpty() && !chat.detached) listState.scrollToItem(messages.lastIndex)
        }

        // Auto-attach canvas snapshot if launched via "结合画布提问"
        LaunchedEffect(initialIncludeCanvas) {
            if (initialIncludeCanvas && !chat.includedCanvas && pendingAttachments.isEmpty()) {
                chat.includedCanvas = true
                onCaptureCanvasSnapshot()?.let { bmp ->
                    pendingAttachments.add(ChatAttachment(label = "当前画布", bitmap = bmp))
                }
                if (inputText.isBlank()) {
                    inputText = "请识别图中的数学题或手写过程，分步讲解并列出关键公式。"
                }
            }
        }

        fun sendPrompt(promptOverride: String? = null) {
            if (isStreaming) return
            val q = (promptOverride ?: inputText).trim()
            if (q.isEmpty() && pendingAttachments.isEmpty()) return
            if (!orcaClient.hasApiKey(selectedProvider)) {
                if (promptOverride != null) inputText = q
                Toast.makeText(context, "请先配置所选 AI 服务", Toast.LENGTH_SHORT).show()
                onOpenSettings()
                return
            }
            if (pendingAttachments.isNotEmpty() && !orcaClient.supportsImages(selectedProvider)) {
                if (promptOverride != null) inputText = q
                Toast.makeText(context, "当前模型仅支持文字，请切换到 Flash 或其他视觉模型", Toast.LENGTH_LONG).show()
                showModelSheet = true
                return
            }
            val history = historyFor(messages, selectedProvider)
            val finalQ = q.ifEmpty { "请分析我附加的数学图像内容。" }
            val attached = pendingAttachments.toList()
            // Keep the thumbnail in the transcript, release the full canvas after this turn.
            val previews = attached.map { item ->
                val bmp = item.bitmap
                val scale = 224f / maxOf(bmp.width, bmp.height)
                if (scale >= 1f) item else item.copy(bitmap = Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true
                ))
            }
            pendingAttachments.clear()
            if (promptOverride == null) inputText = ""

            messages.add(GeminiChatMessage(isUser = true, text = finalQ, attachments = previews))
            val aiMsgId = UUID.randomUUID().toString()
            messages.add(GeminiChatMessage(id = aiMsgId, isUser = false, text = "", isStreaming = true, provider = selectedProvider))

            chat.detached = false
            isStreaming = true
            streamJob = scope.launch {
                try {
                    orcaClient.streamMathTutor(
                        question = finalQ,
                        attachments = attached.map { it.bitmap },
                        providerOverride = selectedProvider,
                        history = history
                    ).collect { accumulated ->
                        val idx = messages.indexOfFirst { it.id == aiMsgId }
                        if (idx >= 0) {
                            messages[idx] = messages[idx].copy(text = accumulated.text, status = accumulated.status, isStreaming = true)
                        }
                    }
                    val idx = messages.indexOfFirst { it.id == aiMsgId }
                    if (idx >= 0) {
                        messages[idx] = messages[idx].copy(isStreaming = false, complete = true)
                    }
                } catch (e: CancellationException) {
                    val idx = messages.indexOfFirst { it.id == aiMsgId }
                    if (idx >= 0) messages[idx] = messages[idx].copy(
                        status = "已停止", isStreaming = false
                    )
                    throw e
                } catch (e: Exception) {
                    val idx = messages.indexOfFirst { it.id == aiMsgId }
                    if (idx >= 0) {
                        messages[idx] = messages[idx].copy(
                            status = "请求中断：${e.message ?: "请检查网络或密钥设置"}",
                            isStreaming = false
                        )
                    }
                } finally {
                    streamJob = null
                    isStreaming = false
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (windowMode == AiWindowMode.FULLSCREEN) Modifier.statusBarsPadding() else Modifier),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(dragHandleModifier)
                    ) {
                        // Samsung One UI Pop-up Drag Pill Handle (visible in Floating mode)
                        if (windowMode == AiWindowMode.FLOATING) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(42.dp)
                                        .height(4.5.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f))
                                )
                            }
                        }
                        // Android Gemini Clean Top Bar with Model Switcher Pill + Samsung Window Controls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable(enabled = !isStreaming) { showModelSheet = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            GeminiSparkleIcon(size = 22.dp, spinning = isStreaming)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "AI",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ExpandMore,
                                        contentDescription = "切换模型",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = when {
                                        selectedProvider == "orca_lan" && orcaClient.isLanConfigured() ->
                                            "局域网直连 · ${orcaClient.getLanEndpointLabel()}"
                                        selectedProvider == "orca_lan" -> "局域网 Orca 未配对（点设置配置）"
                                        !orcaClient.hasApiKey(selectedProvider) -> "${OnlineOcrClient.onlineProviders[selectedProvider]} · 待配置"
                                        selectedProvider == "deepseek" -> orcaClient.getModel(selectedProvider)
                                        selectedProvider == "gemini" -> "Gemini Vision · SSE"
                                        else -> "豆包 Vision · SSE"
                                    },
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (messages.isNotEmpty()) {
                                IconButton(modifier = Modifier.size(34.dp), enabled = !isStreaming, onClick = {
                                    orcaClient.resetSession()
                                    messages.clear()
                                    inputText = ""
                                    pendingAttachments.clear()
                                }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "新对话",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            // Minimize to Samsung-style draggable bubble
                            IconButton(onClick = { onChangeWindowMode(AiWindowMode.MINIMIZED) }, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    Icons.Rounded.Remove,
                                    contentDescription = "最小化为浮窗气泡",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            // Toggle Floating Pop-up Window <-> Right Docked Sidebar
                            IconButton(
                                onClick = {
                                    onChangeWindowMode(
                                        if (windowMode == AiWindowMode.FLOATING) AiWindowMode.DOCKED_RIGHT
                                        else AiWindowMode.FLOATING
                                    )
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (windowMode == AiWindowMode.FLOATING) Icons.Rounded.ViewSidebar else Icons.Rounded.PictureInPictureAlt,
                                    contentDescription = if (windowMode == AiWindowMode.FLOATING) "停靠右侧" else "切换自由浮窗",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            // Toggle Fullscreen <-> Docked Right
                            IconButton(
                                onClick = {
                                    onChangeWindowMode(
                                        if (windowMode == AiWindowMode.FULLSCREEN) AiWindowMode.DOCKED_RIGHT
                                        else AiWindowMode.FULLSCREEN
                                    )
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (windowMode == AiWindowMode.FULLSCREEN) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                    contentDescription = if (windowMode == AiWindowMode.FULLSCREEN) "还原右侧栏" else "全屏展开",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(enabled = !isStreaming, onClick = onOpenSettings, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    Icons.Rounded.Settings,
                                    contentDescription = "密钥设置",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "关闭",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    }
                },
                bottomBar = {
                    // Stage 1 + Stage 3: Keyboard-coupled Gemini Floating Pill Composer with AGSL Shader Border
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (windowMode == AiWindowMode.FULLSCREEN) Modifier.navigationBarsPadding().imePadding() else Modifier)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            tonalElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 780.dp)
                                .geminiAuroraBorder(
                                    active = isInputFocused || isStreaming,
                                    cornerRadius = 28.dp,
                                    strokeWidth = 2.dp
                                )
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                // Stage 3: Multimodal Attachment Preview Strip
                                AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(bottom = 8.dp, start = 4.dp, end = 4.dp)
                                    ) {
                                        items(pendingAttachments, key = { it.id }) { att ->
                                            Box(
                                                modifier = Modifier
                                                    .size(72.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                            ) {
                                                Image(
                                                    bitmap = att.bitmap.asImageBitmap(),
                                                    contentDescription = att.label,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(4.dp)
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.65f))
                                                        .clickable { pendingAttachments.remove(att) },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Close,
                                                        contentDescription = "移除附件",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    // '+' Multimodal Attachment Sheet trigger
                                    IconButton(onClick = {
                                        if (pendingAttachments.size < 4) showAttachSheet = true
                                        else Toast.makeText(context, "每次最多添加 4 张图片", Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(
                                            Icons.Rounded.Add,
                                            contentDescription = "添加附件",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    // Clean Borderless Gemini Text Input
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 4.dp, vertical = 6.dp)
                                    ) {
                                        if (inputText.isEmpty()) {
                                            Text(
                                                text = "向 AI 提问数学题、公式或教学思路…",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 15.sp
                                            )
                                        }
                                        BasicTextField(
                                            value = inputText,
                                            onValueChange = { inputText = it },
                                            textStyle = TextStyle(
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 15.sp,
                                                lineHeight = 22.sp
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            maxLines = 5,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .onFocusChanged { isInputFocused = it.isFocused }
                                        )
                                    }

                                    // Stage 4: AudioRecord Voice Waveform trigger
                                    IconButton(onClick = { showVoiceSheet = true }) {
                                        Icon(
                                            Icons.Rounded.Mic,
                                            contentDescription = "语音波形输入",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    // Send / Stop circular button
                                    val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
                                    Surface(
                                        shape = CircleShape,
                                        color = when {
                                            isStreaming -> MaterialTheme.colorScheme.errorContainer
                                            canSend -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clickable(enabled = isStreaming || canSend) {
                                                if (isStreaming) {
                                                    streamJob?.cancel()
                                                } else {
                                                    sendPrompt()
                                                }
                                            }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                                                contentDescription = if (isStreaming) "停止生成" else "发送",
                                                tint = when {
                                                    isStreaming -> MaterialTheme.colorScheme.onErrorContainer
                                                    canSend -> MaterialTheme.colorScheme.onPrimary
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    if (messages.isEmpty()) {
                        // Android Gemini Signature Welcome Hero Screen
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 760.dp)
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            GeminiSparkleIcon(size = 40.dp, spinning = false)
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "你好，今天想推导什么？",
                                fontSize = if (windowMode == AiWindowMode.FULLSCREEN) 30.sp else 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(
                                    brush = Brush.linearGradient(
                                        colors = listOf(Color(0xFF4285F4), Color(0xFF9B72CB), Color(0xFFD96570))
                                    )
                                )
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "支持结合当前手写画布提问、SSE 实时流式排版、KaTeX 印刷级公式卡片与 GeoGebra 联动。",
                                fontSize = 14.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 21.sp
                            )
                            Spacer(Modifier.height(24.dp))

                            val suggestions = listOf(
                                "解析当前画布手写题" to "请识别当前画布中的数学题，给出清晰的分步解答和易错点提醒。",
                                "求导与零点分析" to "请分析函数 x^3 - 3*x 的导数、极值点与单调区间，并给出标准 LaTeX 公式。",
                                "圆锥曲线教学思路" to "请整理椭圆焦点三角形面积公式的推导思路，适合高中数学板书讲解。",
                                "定积分几何意义" to "请用直观的方式讲解定积分计算曲边梯形面积，并给出可发往 GeoGebra 的示例。"
                            )
                            suggestions.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { (title, prompt) ->
                                        Surface(
                                            shape = RoundedCornerShape(18.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainer,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    if (title.contains("画布")) {
                                                        onCaptureCanvasSnapshot()?.let { bmp ->
                                                            pendingAttachments.add(ChatAttachment(label = "当前画布", bitmap = bmp))
                                                        }
                                                    }
                                                    sendPrompt(prompt)
                                                }
                                        ) {
                                            Column(modifier = Modifier.padding(14.dp)) {
                                                Text(
                                                    text = title,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = prompt,
                                                    fontSize = 12.sp,
                                                    maxLines = 2,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    lineHeight = 17.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Stage 1 & 2: Streaming Message LazyColumn
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 780.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                if (msg.isUser) {
                                    // User Bubble (right-aligned Gemini rounded pill)
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        if (msg.attachments.isNotEmpty()) {
                                            LazyRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(bottom = 6.dp)
                                            ) {
                                                items(msg.attachments, key = { it.id }) { att ->
                                                    Image(
                                                        bitmap = att.bitmap.asImageBitmap(),
                                                        contentDescription = att.label,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(86.dp)
                                                            .clip(RoundedCornerShape(14.dp))
                                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                                                    )
                                                }
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier.widthIn(max = 540.dp)
                                        ) {
                                            Text(
                                                text = msg.text,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 15.sp,
                                                lineHeight = 22.sp,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                                            )
                                        }
                                    }
                                } else {
                                    // Assistant Message (Gemini Sparkle + Block-Level Markdown + Action Row)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        GeminiSparkleIcon(
                                            size = 24.dp,
                                            spinning = msg.isStreaming,
                                            modifier = Modifier.padding(top = 2.dp, end = 12.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            if (msg.text.isNotEmpty()) {
                                                MarkdownBlocksView(
                                                    markdown = msg.text,
                                                    onInsertFormulaToCanvas = { latex ->
                                                        onInsertFormulaToCanvas(latex)
                                                        Toast.makeText(context, "已插入 KaTeX 公式卡片到画布", Toast.LENGTH_SHORT).show()
                                                    },
                                                    onSendFormulaToGeoGebra = { latex ->
                                                        onClose()
                                                        onSendFormulaToGeoGebra(latex)
                                                    }
                                                )
                                            }

                                            if (msg.status.isNotEmpty() || (msg.text.isEmpty() && msg.isStreaming)) {
                                                Text(msg.status.ifBlank { "正在思考与推导…" },
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                                            }
                                            if (!msg.isStreaming && msg.text.isNotBlank()) {
                                                Spacer(Modifier.height(6.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    TextButton(onClick = {
                                                        onInsertTextToCanvas(msg.text.take(900))
                                                        Toast.makeText(context, "已插入解答到笔记画布", Toast.LENGTH_SHORT).show()
                                                    }) {
                                                        Icon(Icons.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("插入笔记", fontSize = 12.5.sp)
                                                    }
                                                    TextButton(onClick = {
                                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                        cm.setPrimaryClip(ClipData.newPlainText("orca_ai", msg.text))
                                                        Toast.makeText(context, "已复制全文", Toast.LENGTH_SHORT).show()
                                                    }) {
                                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                                        Spacer(Modifier.width(4.dp))
                                                        Text("复制", fontSize = 12.5.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Stage 2: Smart Scroll Anchoring Floating "Back to Bottom" Pill
                        AnimatedVisibility(
                            visible = chat.detached && !isAtBottom,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                        ) {
                            SmallFloatingActionButton(
                                onClick = {
                                    chat.detached = false
                                    scope.launch { listState.animateScrollToItem(messages.lastIndex) }
                                },
                                shape = CircleShape,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "回到底部")
                            }
                        }
                    }
                }
            }
        }

        // Material 3 ModalBottomSheet: Multimodal Attachment Picker
        if (showAttachSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAttachSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("添加多模态上下文", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AttachOptionTile(
                            icon = Icons.Rounded.Draw,
                            title = "当前画布",
                            subtitle = "A4 整页或无限画布视区",
                            modifier = Modifier.weight(1f)
                        ) {
                            showAttachSheet = false
                            onCaptureCanvasSnapshot()?.let { bmp ->
                                pendingAttachments.add(ChatAttachment(label = "当前画布", bitmap = bmp))
                            }
                        }
                        AttachOptionTile(
                            icon = Icons.Rounded.CropFree,
                            title = "套索选区",
                            subtitle = "局部公式",
                            modifier = Modifier.weight(1f)
                        ) {
                            showAttachSheet = false
                            onCaptureSelectionSnapshot()?.let { bmp ->
                                pendingAttachments.add(ChatAttachment(label = "套索选区", bitmap = bmp))
                            } ?: Toast.makeText(context, "请先用套索选中要提问的区域", Toast.LENGTH_SHORT).show()
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AttachOptionTile(
                            icon = Icons.Rounded.Image,
                            title = "本机图片",
                            subtitle = "从相册或文件选择",
                            modifier = Modifier.weight(1f)
                        ) {
                            showAttachSheet = false
                            chooseImage.launch("image/*")
                        }
                        AttachOptionTile(
                            icon = Icons.Rounded.Mic,
                            title = "实时语音波形",
                            subtitle = "AudioRecord",
                            modifier = Modifier.weight(1f)
                        ) {
                            showAttachSheet = false
                            showVoiceSheet = true
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        // Material 3 ModalBottomSheet: Model Switcher
        if (showModelSheet) {
            ModalBottomSheet(
                onDismissRequest = { showModelSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("选择 AI 服务", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("各服务分别保留上下文。在线模型仅携带本服务最近三轮文字。", fontSize = 12.sp)
                    listOf(
                        Triple(
                            "orca_lan",
                            "局域网直连 Orca（NaCl E2EE）",
                            if (orcaClient.isLanConfigured()) "直连 ${orcaClient.getLanEndpointLabel()}（零中间件 WebSocket）"
                            else "未配对：请先在设置中粘贴配对码或填写局域网 IP"
                        ),
                        Triple("deepseek", "DeepSeek", orcaClient.getModel("deepseek") +
                            if (orcaClient.supportsImages("deepseek")) " · 图文解题" else " · 文字推理"),
                        Triple("doubao", "豆包 Vision（火山方舟）", "支持中文手写公式识别与 SSE 实时流式解题"),
                        Triple("gemini", "Gemini Vision", "Google 多模态视觉推理与 LaTeX 深度推导")
                    ).forEach { (key, title, desc) ->
                        val active = selectedProvider == key
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    orcaClient.setActiveProvider(key)
                                    showModelSheet = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                Spacer(Modifier.height(2.dp))
                                Text(desc + if (orcaClient.hasApiKey(key)) "" else " · 待配置", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }

        // Stage 4: Material 3 ModalBottomSheet with AudioRecord Live Waveform Visualizer
        if (showVoiceSheet) {
            ModalBottomSheet(
                onDismissRequest = { showVoiceSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                GeminiVoiceWaveformSheetContent(
                    onRequestMicPermission = onRequestMicPermission,
                    onSubmitQuickVoicePrompt = { prompt ->
                        showVoiceSheet = false
                        onCaptureCanvasSnapshot()?.let { bmp ->
                            pendingAttachments.add(ChatAttachment(label = "当前画布", bitmap = bmp))
                        }
                        sendPrompt(prompt)
                    },
                    onDismiss = { showVoiceSheet = false }
                )
            }
        }
    }
}

@Composable
private fun AttachOptionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
