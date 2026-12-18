package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.horizontalScroll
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
import com.mathboard.nativeapp.network.LocalFormulaOcrEngine
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import kotlinx.coroutines.launch

@Composable
internal fun SettingsSheet(
    state: GeminiWorkspaceState,
    ocrClient: OnlineOcrClient,
    localOcrEngine: LocalFormulaOcrEngine,
    orcaLanClient: OrcaLanRpcClient,
    actions: GeminiWorkspaceActions
) {
    var provider by remember { mutableStateOf(ocrClient.getProvider()) }
    var apiKey by remember(provider) { mutableStateOf("") }
    var model by remember(provider) { mutableStateOf(ocrClient.getModel(provider)) }
    val localOcrStatus by localOcrEngine.status.collectAsState()
    LaunchedEffect(Unit) { localOcrEngine.refreshStatus() }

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
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppUpdateCard()
        Text("显示与书写偏好", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Pencil 模式（S Pen 专用书写）", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("开启后 S Pen 书写，手指滑动平移画布不误画", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.stylusOnly,
                onCheckedChange = { actions.onToggleStylusOnly(it) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("手绘图形停顿规整（Hold-to-Snap）", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("画完直线/圆/椭圆/三角形/矩形后停顿 0.35 秒自动规整", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.autoStraighten,
                onCheckedChange = { actions.onToggleAutoStraighten(it) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("隐藏顶部系统状态栏", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("隐藏时间、电量与状态图标（下滑顶部可临时查看）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.hideStatusBar,
                onCheckedChange = { actions.onToggleHideStatusBar(it) }
            )
        }

        HorizontalDivider()

        Text("离线小模型管理（按需下载，不占安装包）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = !state.useLocalFormulaOcr,
                onClick = { actions.onToggleUseLocalFormulaOcr(false) },
                label = { Text("在线公式 OCR（默认）") }
            )
            FilterChip(
                selected = state.useLocalFormulaOcr,
                onClick = { actions.onToggleUseLocalFormulaOcr(true) },
                label = { Text("本地公式小模型（离线）") }
            )
        }

        if (!state.useLocalFormulaOcr) {
            val vision = ocrClient.visionProvider()
            Text("在线识别服务 · " + (OnlineOcrClient.onlineProviders[vision] ?: "待配置视觉模型"), fontSize = 12.sp)
        }

        // Local ONNX Formula OCR Model Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("离线公式小模型 (Pix2Text-MFR)", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    val badgeText = when (localOcrStatus.state) {
                        LocalFormulaOcrEngine.ModelState.INSTALLED -> "已下载 · ${"%.1f".format(localOcrStatus.sizeBytes / 1048576f)} MB"
                        LocalFormulaOcrEngine.ModelState.DOWNLOADING -> "下载中 ${localOcrStatus.progressPercent}%"
                        LocalFormulaOcrEngine.ModelState.ERROR -> "下载失败"
                        LocalFormulaOcrEngine.ModelState.NOT_INSTALLED -> "未下载 (~112 MB)"
                    }
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(badgeText, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
                if (localOcrStatus.message.isNotBlank()) {
                    Text(localOcrStatus.message, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (localOcrStatus.state == LocalFormulaOcrEngine.ModelState.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { localOcrStatus.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = { actions.onCancelLocalFormulaModel() }) { Text("取消下载") }
                } else if (localOcrStatus.state == LocalFormulaOcrEngine.ModelState.INSTALLED) {
                    OutlinedButton(onClick = { actions.onDeleteLocalFormulaModel() }) {
                        Text("删除模型释放空间", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Button(onClick = { actions.onDownloadLocalFormulaModel() }) { Text("下载离线公式小模型") }
                }
            }
        }

        // Local ML Kit Chinese Handwriting-to-Text Model Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("离线手写转文字 (ML Kit 中文)", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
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

        Text("在线 AI 与局域网 Orca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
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
                value = apiKey, onValueChange = { apiKey = it },
                label = { Text(if (savedKey) "API Key 已保存，留空保留" else "输入 API Key") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            if (provider == "deepseek") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    mapOf("deepseek-flash" to "Flash · 图文", "deepseek-v4-pro" to "Pro · 文字").forEach { (id, name) ->
                        FilterChip(selected = model == id, onClick = { model = id }, label = { Text(name) })
                    }
                }
            }
            OutlinedTextField(
                value = model, onValueChange = { model = it },
                label = { Text("模型 ID（留空恢复默认）") },
                placeholder = { Text(OnlineOcrClient.defaultModelFor(provider)) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Button(enabled = ocrClient.secureStorageAvailable && (savedKey || apiKey.isNotBlank()), onClick = {
                ocrClient.saveSettings(provider, apiKey, model)
                state.activeSheet = null
            }) { Text("保存并设为默认 AI") }
        } else {
            Text("局域网直连 · 端到端加密", style = MaterialTheme.typography.titleMedium)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(lanStatusMsg, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = pairCodeInput,
                        visualTransformation = PasswordVisualTransformation(),
                        onValueChange = { pairCodeInput = it },
                        label = { Text("粘贴 Orca 配对码（orca://pair?code=...）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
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
                            value = lanHost,
                            onValueChange = { lanHost = it },
                            label = { Text("局域网 IP") },
                            placeholder = { Text("192.168.x.x") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = lanPort,
                            onValueChange = { lanPort = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("端口") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = lanToken,
                        onValueChange = { lanToken = it },
                        label = { Text("设备 Token (deviceToken)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lanPubKey,
                        onValueChange = { lanPubKey = it },
                        label = { Text("服务端 Curve25519 公钥 (Base64)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lanAgent,
                        onValueChange = { lanAgent = it },
                        label = { Text("目标 Agent（留空自动发现，如 claude / codex）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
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
