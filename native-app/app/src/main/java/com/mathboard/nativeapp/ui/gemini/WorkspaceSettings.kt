package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.network.*
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import kotlinx.coroutines.launch

@Composable
internal fun SettingsSheet(
    state: GeminiWorkspaceState,
    ocrClient: OnlineOcrClient,
    localOcrEngine: OfflineOcrRouter,
    orcaLanClient: OrcaLanRpcClient,
    actions: GeminiWorkspaceActions
) {
    var provider by remember { mutableStateOf(ocrClient.getProvider()) }
    var apiKey by remember(provider) { mutableStateOf("") }


    val initialLan = remember { orcaLanClient.getConfig() }
    var pairCodeInput by remember { mutableStateOf("") }
    var lanHost by remember { mutableStateOf(initialLan.host) }
    var lanPort by remember { mutableStateOf(initialLan.port.toString()) }
    var lanToken by remember { mutableStateOf(initialLan.deviceToken) }
    var lanPubKey by remember { mutableStateOf(initialLan.serverPublicKeyB64) }
    var lanAgent by remember { mutableStateOf(initialLan.preferredAgent) }
    var lanWorktree by remember { mutableStateOf(initialLan.preferredWorktree) }
    var catalog by remember(lanHost, lanPort, lanToken, lanPubKey) { mutableStateOf<OrcaLanRpcClient.HostCatalog?>(null) }
    val cfg = OrcaLanRpcClient.LanConfig(lanHost.trim(), lanPort.toIntOrNull() ?: 0,
        lanToken.trim(), lanPubKey.trim(), lanAgent.trim(), lanWorktree.trim())
    var lanStatusMsg by remember(lanHost, lanPort, lanToken, lanPubKey) { mutableStateOf(if (initialLan.isConfigured && cfg == initialLan) "已配置：${initialLan.wsUrl}" else "支持粘贴桌面端 orca://pair?code=... 一键配对，或手动填写局域网 IP。") }
    var lanTesting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)
    ) {
        AppUpdateCard()
        DavCard(actions)
        GeminiSectionCard {
            GeminiSectionTitle("显示与书写偏好")
            GeminiSwitchRow("Pencil 模式（S Pen 专用书写）", state.stylusOnly, actions::onToggleStylusOnly,
                "开启后 S Pen 书写，手指滑动平移画布不误画")
            GeminiSwitchRow("手绘图形停顿规整（Hold-to-Snap）", state.autoStraighten, actions::onToggleAutoStraighten,
                "画完直线/圆/椭圆/三角形/矩形后停顿 0.35 秒自动规整")
            GeminiSwitchRow("隐藏顶部系统状态栏", state.hideStatusBar, actions::onToggleHideStatusBar,
                "隐藏时间、电量与状态图标（下滑顶部可临时查看）")
        }


        GeminiSectionTitle("离线识别 · 按需下载")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = !state.useLocalFormulaOcr,
                onClick = { actions.onToggleUseLocalFormulaOcr(false) },
                label = { Text("在线公式 OCR（默认）") }
            )
            FilterChip(
                selected = state.useLocalFormulaOcr,
                onClick = { actions.onToggleUseLocalFormulaOcr(true) },
                label = { Text("离线视觉识别") }
            )
        }

        if (!state.useLocalFormulaOcr) {
            val vision = ocrClient.visionProvider()
            Text("在线识别服务 · " + (OnlineOcrClient.onlineProviders[vision] ?: "待配置视觉模型"), fontSize = 12.sp)
        }

        OfflineModels(localOcrEngine)

        // Local ML Kit Chinese Handwriting-to-Text Model Card
        GeminiSectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("离线手写转文字 (ML Kit 中文)", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            if (state.handwritingModelBusy) "处理中…"
                            else if (state.handwritingModelDownloaded) "已下载 (~18 MB)"
                            else "未下载 (~18 MB)",
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text("直接识别 S Pen 笔迹点阵，离线 < 100ms 转为印刷文本卡片。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.handwritingModelDownloaded) {
                    OutlinedButton(enabled = !state.handwritingModelBusy, onClick = { actions.onDeleteHandwritingModel() }) {
                        Text("删除手写模型", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Button(enabled = !state.handwritingModelBusy, onClick = { actions.onDownloadHandwritingModel() }) {
                        Text(if (state.handwritingModelBusy) "正在下载…" else "下载离线手写模型")
                    }
                }
            }
        }

        HorizontalDivider()

        GeminiSectionTitle("在线 AI 与局域网 Orca")
        var showPrompts by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { showPrompts = !showPrompts }, modifier = Modifier.fillMaxWidth()) {
            Text(if (showPrompts) "收起 AI 提示词与快捷模板" else "AI 提示词与快捷模板")
        }
        if (showPrompts) PromptSettings()
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (OnlineOcrClient.onlineProviders + ("orca_lan" to "Orca 直连")).forEach { (key, name) ->
                FilterChip(selected = provider == key, onClick = { provider = key }, label = { Text(name) })
            }
        }
        if (provider != "orca_lan") {
            if (!ocrClient.secureStorageAvailable) {
                Text("系统加密存储不可用，请解锁设备后重启应用。原有配置已保留。", color = MaterialTheme.colorScheme.error)
            }
            val savedKey = ocrClient.getApiKey(provider).isNotBlank()
            Text(ocrClient.getBaseUrl(provider), fontSize = 12.sp)
            OutlinedTextField(
                shape = GeminiTokens.FieldShape,
                value = apiKey, onValueChange = { apiKey = it },
                label = { Text(if (savedKey) "API Key 已保存，留空保留" else "输入 API Key") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            androidx.compose.runtime.key(provider) { ModelPicker(ocrClient, provider) }
            Button(enabled = ocrClient.secureStorageAvailable && (savedKey || apiKey.isNotBlank()), onClick = {
                ocrClient.saveSettings(provider, apiKey, ocrClient.getModel(provider))
                state.activeSheet = null
            }) { Text("保存并设为默认 AI") }
        } else {
            Text("局域网直连 · 端到端加密", style = MaterialTheme.typography.titleMedium)
            GeminiSectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(lanStatusMsg, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        shape = GeminiTokens.FieldShape,
                        value = pairCodeInput,
                        visualTransformation = PasswordVisualTransformation(),
                        onValueChange = { pairCodeInput = it },
                        label = { Text("粘贴 Orca 配对码（orca://pair?code=...）") },
                        singleLine = true,

                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = pairCodeInput.isNotBlank(),
                            onClick = {
                                runCatching { OrcaLanRpcClient.parsePairingOffer(pairCodeInput) ?: error("无效的 Orca 配对码") }
                                    .onSuccess { offer ->
                                        lanHost = offer.host
                                        lanPort = offer.port.toString()
                                        lanToken = offer.deviceToken
                                        lanPubKey = offer.publicKeyB64
                                        lanAgent = ""
                                        lanWorktree = ""
                                        pairCodeInput = ""
                                        lanStatusMsg = "配对码解析成功：ws://${offer.host}:${offer.port}（若电脑返回 127.0.0.1 请改填局域网 IP）"
                                    }
                                    .onFailure { err ->
                                        lanStatusMsg = err.message ?: "配对码解析失败"
                                    }
                            }
                        ) { Text("解析配对码") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            shape = GeminiTokens.FieldShape,
                            value = lanHost,
                            onValueChange = { lanHost = it },
                            label = { Text("局域网 IP") },
                            placeholder = { Text("192.168.x.x") },
                            singleLine = true,

                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            shape = GeminiTokens.FieldShape,
                            value = lanPort,
                            onValueChange = { lanPort = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("端口") },
                            singleLine = true,

                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        shape = GeminiTokens.FieldShape,
                        value = lanToken,
                        onValueChange = { lanToken = it },
                        label = { Text("设备 Token (deviceToken)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,

                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        shape = GeminiTokens.FieldShape,
                        value = lanPubKey,
                        onValueChange = { lanPubKey = it },
                        label = { Text("服务端 Curve25519 公钥 (Base64)") },
                        singleLine = true,

                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        shape = GeminiTokens.FieldShape,
                        value = lanAgent,
                        onValueChange = { lanAgent = it },
                        label = { Text("目标 Agent（留空自动发现，如 claude / codex）") },
                        singleLine = true,

                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        shape = GeminiTokens.FieldShape,
                        value = lanWorktree, onValueChange = { lanWorktree = it },
                        label = { Text("目标工作区 ID（留空自动选择）") },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    catalog?.let { host ->
                        Text("点选 Agent 和工作区，再次点击取消选择", fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            host.agents.forEach { id ->
                                FilterChip(selected = id == lanAgent, onClick = { lanAgent = if (lanAgent == id) "" else id },
                                    label = { Text(id) })
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            host.worktrees.forEach { id ->
                                FilterChip(selected = id == lanWorktree, onClick = { lanWorktree = if (lanWorktree == id) "" else id },
                                    label = { Text(id) })
                            }
                        }
                    }
                    if (!orcaLanClient.secureStorageAvailable) {
                        Text("无法打开安全存储。请解锁设备并重启应用，配对信息不会以明文保存。", color = MaterialTheme.colorScheme.error)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = cfg.isConfigured && !lanTesting, onClick = {
                            lanTesting = true
                            catalog = null
                            lanStatusMsg = "正在连接 ${cfg.wsUrl}…"
                            scope.launch {
                                try {
                                    val host = orcaLanClient.fetchHostCatalog(cfg)
                                    catalog = host
                                    lanStatusMsg = host.summary
                                } catch (e: Exception) {
                                    lanStatusMsg = "连接失败：${e.message}"
                                } finally {
                                    lanTesting = false
                                }
                            }
                        }) { Text(if (lanTesting) "连接中…" else "测试并获取列表") }
                        Button(enabled = orcaLanClient.secureStorageAvailable && cfg.isConfigured && !lanTesting, onClick = {
                            try {
                                orcaLanClient.saveConfig(cfg)
                                ocrClient.setActiveProvider("orca_lan")
                                state.activeSheet = null
                            } catch (_: Exception) {
                                lanStatusMsg = "安全存储不可用，请解锁设备后重试"
                            }
                        }) { Text("保存并启用 Orca") }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun ModelPicker(client: OnlineOcrClient, provider: String) {
    val ids = client.modelIds(provider)
    val current = client.getModel(provider)
    val builtIn = OnlineOcrClient.builtInModels(provider)
    var expanded by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<String?>(null) }
    GeminiSectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("当前模型", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                TextButton(enabled = client.secureStorageAvailable, onClick = { adding = !adding }) {
                    if (!adding) Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Text(if (adding) "取消" else "添加模型")
                }
            }
            Box(Modifier.fillMaxWidth()) {
                Surface(onClick = { expanded = true }, enabled = client.secureStorageAvailable,
                    shape = GeminiTokens.FieldShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(current, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.ExpandMore, "切换模型")
                    }
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false },
                    modifier = Modifier.widthIn(min = 230.dp, max = 360.dp).heightIn(max = 330.dp),
                    shape = GeminiTokens.CardShape) {
                    ids.forEach { id ->
                        DropdownMenuItem(text = {
                            Column {
                                Text(id, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (provider == "deepseek") Text(
                                    if (OnlineOcrClient.supportsImages(provider,id)) "支持图文" else "仅文字",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }, leadingIcon = {
                            if (id == current) Icon(Icons.Rounded.Check, "已选", tint = MaterialTheme.colorScheme.primary)
                            else Spacer(Modifier.size(24.dp))
                        }, trailingIcon = {
                            if (id !in builtIn) IconButton(onClick = { expanded = false; removing = id }) {
                                Icon(Icons.Rounded.DeleteOutline, "删除 " + id, Modifier.size(20.dp))
                            }
                        }, onClick = { client.selectModel(provider, ids, id); expanded = false })
                    }
                }
            }
            if (adding) {
                val input = OnlineOcrClient.mergeIds(emptyList(), draft)
                val invalid = input.any { id -> id.any { it.isWhitespace() || it.isISOControl() || it in "?#&" } }
                OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.fillMaxWidth(),
                    shape = GeminiTokens.FieldShape, label = { Text("模型 ID") },
                    placeholder = { Text("每行一个，或用逗号分隔") }, minLines = 2, maxLines = 5, isError = invalid)
                if (invalid) Text("请检查模型 ID，多个 ID 请用换行或逗号分隔。",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                FilledTonalButton(onClick = {
                    client.selectModel(provider, ids + input, input.first())
                    draft = ""
                    adding = false
                }, enabled = !invalid && input.isNotEmpty(), modifier = Modifier.align(Alignment.End)) {
                    Text(if (input.size > 1) "添加并选用首项" else "添加并选用")
                }
            }
            Text("共 " + ids.size + " 个模型 · 切换后下次请求生效",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    removing?.let { id ->
        androidx.compose.material3.AlertDialog(
            shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
            onDismissRequest = { removing = null },
            title = { Text("移除模型？") }, text = {
                Text(id + if (id == current) "\n将切回 " + builtIn.first() else "")
            }, confirmButton = {
                TextButton(onClick = { client.selectModel(provider, ids - id, current); removing = null }) {
                    Text("移除", color = MaterialTheme.colorScheme.error)
                }
            }, dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } })
    }
}

@Composable
private fun OfflineModels(router:OfflineOcrRouter) {
    val preferred by router.preferred.collectAsState()
    val mode by router.task.collectAsState()
    val q8 by router.highQuality.collectAsState()
    val old by router.legacyExists.collectAsState()
    GeminiSegmentedTabs(OcrTaskMode.entries.map { it.label },mode.ordinal,{router.selectTask(OcrTaskMode.entries[it])})
    if(mode!=OcrTaskMode.FORMULA) Text("整题和表格自动使用 PaddleOCR-VL",style=MaterialTheme.typography.bodySmall)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cards:@Composable (OfflineOcrEngine,Modifier)->Unit={ engine,modifier ->
            val model by engine.status.collectAsState()
            val heavy=engine.kind==OfflineOcrKind.PADDLE_VL_09B
            GeminiSectionCard(modifier) {
                GeminiSectionTitle(engine.kind.title)
                Text(if(heavy)"0.9B · 公式、混排与表格" else "MFR · 单个公式 · KV 缓存",style=MaterialTheme.typography.bodySmall)
                if(heavy && !model.busy) GeminiSegmentedTabs(listOf("Q4","Q8"),if(q8)1 else 0,{router.quality(it==1)})
                Text((if(model.ready)"已安装" else "需下载")+" · "+(model.total/1000000)+" MB",style=MaterialTheme.typography.bodyMedium)
                if(model.message.isNotBlank())Text(model.message,style=MaterialTheme.typography.bodySmall)
                if(model.busy) {
                    LinearProgressIndicator(progress={model.percent/100f},modifier=Modifier.fillMaxWidth())
                    OutlinedButton(onClick=engine::cancelDownload){Text("暂停下载")}
                } else {
                    if(!model.ready)Button(onClick={router.manage(engine)}) {Text(if(model.bytes>0)"继续下载" else "下载模型")}
                    else FilterChip(selected=preferred==engine.kind,onClick={router.choose(engine.kind)},label={Text(if(preferred==engine.kind)"默认引擎" else "设为默认")})
                    if(model.bytes>0) {
                        var confirm by remember { mutableStateOf(false) }
                        OutlinedButton(onClick={confirm=true}){Text("删除 "+(model.bytes/1000000)+" MB")}
                        if(confirm) androidx.compose.material3.AlertDialog(
                            shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
                            onDismissRequest={confirm=false},
                            title={Text("删除 "+engine.kind.title+"？")},
                            text={Text(if(heavy)"将清除 Q4、Q8、视觉投影和未完成下载。笔记与其他模型不受影响。" else "清除模型和未完成下载，不会删除笔记。")},
                            confirmButton={Button({confirm=false;router.manage(engine,true)}){Text("删除")}},
                            dismissButton={OutlinedButton({confirm=false}){Text("取消")}})
                    }
                }
                if (!heavy) FormulaMirrorEditor(model.busy)
            }
        }
        if(maxWidth>=440.dp) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            router.engines.forEach { cards(it,Modifier.weight(1f)) }
        } else Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            router.engines.forEach { cards(it,Modifier.fillMaxWidth()) }
        }
    }
    if(old) OutlinedButton(onClick=router::removeLegacy){Text("清理旧版 Pix2Text 1.0 权重")}
}

@Composable
private fun FormulaMirrorEditor(busy: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val settings = remember(ctx) { FormulaMirrorSettings(ctx) }
    var saved by remember { mutableStateOf(settings.getCustomMirrorUrl()) }
    var input by remember { mutableStateOf(saved) }
    var expanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val host = remember(saved) { android.net.Uri.parse(saved).host }
    TextButton({ expanded = !expanded }) { Text(if (expanded) "收起镜像源设置" else "镜像源设置") }
    Text(if (host.isNullOrBlank()) "默认镜像：hf-mirror.com（自动回退 huggingface.co）" else "优先自定义镜像：$host",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (!expanded) return
    OutlinedTextField(
        value = input, onValueChange = { input = it; error = null },
        label = { Text("自定义镜像地址（可选，仅支持 HTTPS）") },
        placeholder = { Text("https://hf-mirror.com") },
        enabled = !busy, singleLine = true, isError = error != null,
        shape = GeminiTokens.FieldShape, modifier = Modifier.fillMaxWidth()
    )
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Text("填写镜像站根地址，或直接填写包含 1.5 版 ONNX 文件的目录。", style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth()) {
        TextButton(enabled = !busy, onClick = {
            settings.setCustomMirrorUrl(input)
                .onSuccess { saved = it; input = it; error = null; expanded = false }
                .onFailure { error = it.message ?: "镜像地址无效" }
        }) { Text("保存镜像") }
        TextButton(enabled = !busy, onClick = {
            settings.resetCustomMirrorUrl()
            input = ""
            saved = ""
            error = null
        }) { Text("恢复默认") }
    }
}
