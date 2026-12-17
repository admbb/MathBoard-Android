package com.mathboard.nativeapp.network

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Zero-middleware Android native LAN client for stablyai/orca Runtime WebSocket RPC.
 *
 * Implements the exact wire protocol from stablyai/orca:
 * - Pairing offer decoding (`orca://pair?code=<base64url>` or bare `<base64url>`, v=2)
 * - Direct WebSocket transport (`ws://<LAN_IP>:6768`)
 * - NaCl crypto_box E2EE handshake (`e2ee_hello` -> `e2ee_ready` -> encrypted `e2ee_auth` -> `e2ee_authenticated`)
 * - Encrypted RPC envelope (`{id, method, params}` / `{id, ok, result|_meta}` / `{_keepalive:true}`)
 * - Structured agent session streaming (`worktree.list`, `agentSession.agents`, `agentSession.create`,
 *   `agentSession.subscribe`, `agentSession.send`) with fallback to `agent.list`/`agent.send`/`agent.read`.
 */
class OrcaLanRpcClient(context: Context) {

    data class LanConfig(
        val host: String = "",
        val port: Int = 6768,
        val deviceToken: String = "",
        val serverPublicKeyB64: String = "",
        val preferredAgent: String = "",
        val preferredWorktree: String = ""
    ) {
        val isConfigured: Boolean
            get() = host.isNotBlank() && port in 1..65535 && deviceToken.isNotBlank() && serverPublicKeyB64.isNotBlank()

        val wsUrl: String
            get() = "ws://${host.trim()}:$port"
    }

    data class ParsedPairingOffer(
        val version: Int,
        val endpoint: String,
        val host: String,
        val port: Int,
        val deviceToken: String,
        val publicKeyB64: String,
        val pairedDeviceId: String = "",
        val scope: String = ""
    )

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val wsHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket stays open
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedSessionId: String? = null
    @Volatile
    private var cachedRuntimeFence: Int? = null

    fun getConfig(): LanConfig = LanConfig(
        host = prefs.getString("host", "").orEmpty(),
        port = prefs.getInt("port", 6768).coerceIn(1, 65535),
        deviceToken = prefs.getString("device_token", "").orEmpty(),
        serverPublicKeyB64 = prefs.getString("server_pubkey_b64", "").orEmpty(),
        preferredAgent = prefs.getString("preferred_agent", "").orEmpty(),
        preferredWorktree = prefs.getString("preferred_worktree", "").orEmpty()
    )

    fun saveConfig(config: LanConfig) {
        cachedSessionId = null
        cachedRuntimeFence = null
        prefs.edit()
            .putString("host", config.host.trim())
            .putInt("port", config.port.coerceIn(1, 65535))
            .putString("device_token", config.deviceToken.trim())
            .putString("server_pubkey_b64", config.serverPublicKeyB64.trim())
            .putString("preferred_agent", config.preferredAgent.trim())
            .putString("preferred_worktree", config.preferredWorktree.trim())
            .apply()
    }

    fun isConfigured(): Boolean = getConfig().isConfigured

    fun applyPairingCode(rawInput: String): ParsedPairingOffer {
        val offer = parsePairingOffer(rawInput)
            ?: throw IllegalArgumentException("配对码格式无效，请粘贴桌面端 Orca 生成的 orca://pair?code=... 链接")
        val prev = getConfig()
        saveConfig(
            prev.copy(
                host = offer.host,
                port = offer.port,
                deviceToken = offer.deviceToken,
                serverPublicKeyB64 = offer.publicKeyB64
            )
        )
        return offer
    }

    /**
     * Connects to the configured LAN Orca server, completes NaCl Box E2EE auth,
     * and probes `status.get` + `worktree.list`.
     */
    suspend fun testConnection(configOverride: LanConfig? = null): String = withContext(Dispatchers.IO) {
        val cfg = configOverride ?: getConfig()
        if (!cfg.isConfigured) {
            throw IllegalStateException("请先填写局域网 IP、端口、设备 Token 与服务端公钥（或粘贴 Orca 配对码）")
        }
        val conn = openAuthenticatedConnection(cfg)
        try {
            val statusRes = conn.call("status.get", JSONObject(), timeoutMs = 8000L)
            val runtimeId = statusRes.optJSONObject("_meta")?.optString("runtimeId").orEmpty()
            val worktreesRes = runCatching { conn.call("worktree.list", JSONObject(), timeoutMs = 8000L) }.getOrNull()
            val wtCount = extractWorktreeIds(worktreesRes).size
            val suffix = if (runtimeId.isNotBlank()) " · runtime ${runtimeId.take(8)}" else ""
            "直连成功 (${cfg.host}:${cfg.port}$suffix)，发现 $wtCount 个工作区"
        } finally {
            conn.close()
        }
    }

    /**
     * Streams an AI conversation turn directly over encrypted LAN WebSocket RPC to remote Orca.
     */
    fun streamChat(question: String): Flow<String> = channelFlow {
        val cfg = getConfig()
        if (!cfg.isConfigured) {
            throw IllegalStateException("尚未配置局域网 Orca 连接，请在右上角「设置 → 局域网直连 Orca」中粘贴配对码或填写 IP")
        }

        val conn = openAuthenticatedConnection(cfg)
        try {
            send("已通过 NaCl E2EE 直连 `${cfg.host}:${cfg.port}`，正在调度远程 Agent…")

            // 1. Resolve target worktree
            val worktreeId = cfg.preferredWorktree.ifBlank {
                val wtRes = runCatching { conn.call("worktree.list", JSONObject(), timeoutMs = 8000L) }.getOrNull()
                extractWorktreeIds(wtRes).firstOrNull().orEmpty()
            }

            // 2. Try structured agentSession flow first (stablyai/orca native mobile chat protocol)
            val structuredWorked = runCatching {
                streamViaStructuredSession(conn, cfg, worktreeId, question) { partial ->
                    send(partial)
                }
            }
            if (structuredWorked.isSuccess) {
                return@channelFlow
            }

            // 3. Fallback: direct `agent.list` -> `agent.send` -> `agent.read`
            val fallbackErr = structuredWorked.exceptionOrNull()
            val agentsRes = runCatching { conn.call("agent.list", JSONObject(), timeoutMs = 8000L) }.getOrNull()
            val firstAgentId = extractFirstAgentId(agentsRes)
            if (firstAgentId != null) {
                conn.call(
                    "agent.send",
                    JSONObject().put("id", firstAgentId).put("message", question),
                    timeoutMs = 15000L
                )
                var lastText = ""
                for (tick in 0 until 60) {
                    delay(800L)
                    val readRes = runCatching {
                        conn.call("agent.read", JSONObject().put("id", firstAgentId), timeoutMs = 8000L)
                    }.getOrNull()
                    val text = extractLatestAssistantText(readRes)
                    if (text.isNotBlank() && text != lastText) {
                        lastText = text
                        send(text)
                    }
                    val busy = readRes?.optJSONObject("result")?.optBoolean("working", false) == true
                    if (!busy && lastText.isNotBlank() && tick >= 2) break
                }
                if (lastText.isNotBlank()) return@channelFlow
            }

            throw fallbackErr ?: IllegalStateException("远程 Orca 未返回有效会话响应，请确认电脑端已打开工作区与 Agent")
        } finally {
            conn.close()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun streamViaStructuredSession(
        conn: AuthenticatedConnection,
        cfg: LanConfig,
        worktreeId: String,
        question: String,
        onPartial: suspend (String) -> Unit
    ) {
        if (worktreeId.isBlank()) {
            throw IllegalStateException("远程 Orca 当前没有可用工作区")
        }

        // Resolve agent id
        val agentId = cfg.preferredAgent.ifBlank {
            val agentsRes = runCatching { conn.call("agentSession.agents", JSONObject(), timeoutMs = 8000L) }.getOrNull()
            extractFirstStructuredAgent(agentsRes) ?: "claude"
        }

        val sessionId = cachedSessionId ?: UUID.randomUUID().toString()
        var fence = cachedRuntimeFence

        if (cachedSessionId == null) {
            onPartial("正在远程工作区创建 `${agentId}` 会话…")
            val createOpId = createOperationId()
            val createFields = JSONObject()
                .put("worktree", worktreeId)
                .put("agent", agentId)
            val createParams = JSONObject()
                .put("worktree", worktreeId)
                .put("agent", agentId)
                .put(
                    "envelope",
                    JSONObject()
                        .put("sessionId", sessionId)
                        .put("clientOperationId", createOpId)
                        .put("expectedRuntimeFence", JSONObject.NULL)
                        .put("payloadFingerprint", structuredPayloadFingerprint("agentSession.create", sessionId, createFields))
                )
            val createRes = conn.call("agentSession.create", createParams, timeoutMs = 35_000L)
            val createdId = createRes.optJSONObject("result")?.optString("sessionId").orEmpty().ifBlank { sessionId }
            val createdFence = createRes.optJSONObject("result")?.optInt("fence", 1) ?: 1
            cachedSessionId = createdId
            cachedRuntimeFence = createdFence
            fence = createdFence
        }

        val activeSessionId = cachedSessionId ?: sessionId
        val eventChannel = Channel<Result<JSONObject>>(Channel.BUFFERED)
        // Omit textAppend:1 so Orca publishes full reduced item states in every snapshot/batch frame.
        val subReqId = conn.subscribe(
            method = "agentSession.subscribe",
            params = JSONObject().put("sessionId", activeSessionId),
            onEvent = { ev -> eventChannel.trySend(Result.success(ev)) },
            onError = { err -> eventChannel.trySend(Result.failure(err)) }
        )

        try {
            // Drain opening snapshot (up to 1.5s) so we know which itemIds & turnId pre-existed before this turn.
            val preExistingItemIds = HashSet<String>()
            var preExistingTurnId = ""
            val openingSnap = runCatching {
                withTimeout(1_500L) { eventChannel.receiveCatching().getOrNull() }
            }.getOrNull()?.getOrNull()
            if (openingSnap != null) {
                val snapFence = openingSnap.optInt("fence", -1)
                if (snapFence > 0) {
                    cachedRuntimeFence = snapFence
                    fence = snapFence
                }
                val snapItems = openingSnap.optJSONObject("page")?.optJSONArray("items")
                if (snapItems != null) {
                    for (i in 0 until snapItems.length()) {
                        val it = snapItems.optJSONObject(i) ?: continue
                        val id = it.optString("itemId").ifBlank { it.optString("id") }
                        if (id.isNotBlank()) preExistingItemIds.add(id)
                    }
                }
                preExistingTurnId = openingSnap.optJSONObject("latestTurn")?.optString("itemId").orEmpty()
                    .ifBlank { openingSnap.optJSONObject("page")?.optJSONObject("latestTurn")?.optString("itemId").orEmpty() }
            }

            onPartial("会话已就绪，正在发送问题给 `${agentId}`…")
            val sendBody = JSONObject()
                .put("kind", "message")
                .put("role", "user")
                .put("blocks", JSONArray().put(JSONObject().put("type", "text").put("text", question)))
            val sendOpId = createOperationId()
            val sendFields = JSONObject().put("body", sendBody)
            val sendParams = JSONObject()
                .put(
                    "envelope",
                    JSONObject()
                        .put("sessionId", activeSessionId)
                        .put("clientOperationId", sendOpId)
                        .put("expectedRuntimeFence", fence ?: 1)
                        .put("payloadFingerprint", structuredPayloadFingerprint("agentSession.send", activeSessionId, sendFields))
                )
                .put("body", sendBody)

            conn.call("agentSession.send", sendParams, timeoutMs = 35_000L)
            onPartial("`${agentId}` 正在思考并生成回复…")

            val itemTexts = LinkedHashMap<String, String>()
            var lastEmitted = ""
            var lastEmitMs = 0L
            var sawPostSendActivity = false
            var sawCompletedAssistantItem = false
            val deadlineMs = System.currentTimeMillis() + 180_000L

            while (System.currentTimeMillis() < deadlineMs) {
                val remaining = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
                // If we already received assistant text, use a shorter idle settle timeout (12s) and exit cleanly instead of erroring.
                val waitMs = if (itemTexts.isNotEmpty()) minOf(remaining, 12_000L) else minOf(remaining, 60_000L)
                val received = try {
                    withTimeout(waitMs) { eventChannel.receiveCatching().getOrNull() }
                } catch (timeoutErr: Throwable) {
                    if (itemTexts.isNotEmpty()) break else throw timeoutErr
                } ?: break

                val ev = received.getOrThrow()
                val type = ev.optString("type", "")
                if (type == "end") break
                val newFence = ev.optInt("fence", -1)
                if (newFence > 0) cachedRuntimeFence = newFence

                var turnFinishedInBatch = false
                val items = when (type) {
                    "snapshot", "reset" -> ev.optJSONObject("page")?.optJSONArray("items")
                    "batch" -> ev.optJSONObject("batch")?.optJSONArray("items")
                    else -> null
                }
                if (items != null) {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val id = item.optString("itemId").ifBlank { item.optString("id", "item_$i") }
                        if (id in preExistingItemIds) continue

                        val bodyObj = item.optJSONObject("body")
                        val kind = item.optString("kind").ifBlank { bodyObj?.optString("kind").orEmpty() }
                        val role = item.optString("role").ifBlank { bodyObj?.optString("role").orEmpty() }

                        if (kind == "turn") {
                            val turnState = item.optJSONObject("turn")?.optString("state").orEmpty()
                                .ifBlank { bodyObj?.optJSONObject("turn")?.optString("state").orEmpty() }
                                .ifBlank { item.optString("state") }
                            if (turnState == "running") sawPostSendActivity = true
                            if (turnState == "completed" || turnState == "interrupted" || turnState == "unverifiable") {
                                turnFinishedInBatch = true
                            }
                            continue
                        }

                        val isAssistant = role == "assistant" || kind == "assistant" ||
                            (kind == "message" && role != "user")
                        if (isAssistant) {
                            val txt = extractTextFromRenderItem(item)
                            if (txt.isNotBlank()) {
                                itemTexts[id] = txt
                                sawPostSendActivity = true
                            }
                            val msgState = item.optString("state").ifBlank { bodyObj?.optString("state").orEmpty() }
                            if (msgState == "completed") {
                                sawCompletedAssistantItem = true
                            }
                        }
                    }
                }

                val combined = itemTexts.values.joinToString("\n\n").trim()
                val now = System.currentTimeMillis()
                if (combined.isNotBlank() && combined != lastEmitted && now - lastEmitMs >= 32L) {
                    onPartial(combined)
                    lastEmitted = combined
                    lastEmitMs = now
                }

                // Read official AgentSessionLatestTurn: { itemId, observedAt, turn: { state: 'running'|'completed'|'interrupted'|'unverifiable' } }
                val latestTurnObj = ev.optJSONObject("latestTurn")
                    ?: ev.optJSONObject("page")?.optJSONObject("latestTurn")
                val latestTurnItemId = latestTurnObj?.optString("itemId").orEmpty()
                val latestTurnState = latestTurnObj?.optJSONObject("turn")?.optString("state").orEmpty()
                    .ifBlank { latestTurnObj?.optString("state").orEmpty() }
                val isNewTurn = latestTurnItemId.isNotBlank() && latestTurnItemId != preExistingTurnId

                val activity = ev.optJSONObject("activity")
                val topStatus = ev.optString("status", "")
                if (activity != null || topStatus == "working" || topStatus == "running" ||
                    (isNewTurn && latestTurnState == "running")
                ) {
                    sawPostSendActivity = true
                }

                val latestTurnDone = isNewTurn && (
                    latestTurnState == "completed" ||
                        latestTurnState == "interrupted" ||
                        latestTurnState == "unverifiable"
                    )
                val topIdle = topStatus == "idle" || topStatus == "completed" || topStatus == "stopped"
                val done = combined.isNotBlank() && (
                    latestTurnDone ||
                        turnFinishedInBatch ||
                        (sawPostSendActivity && topIdle) ||
                        (sawCompletedAssistantItem && activity == null && latestTurnState != "running")
                    )
                if (done) {
                    if (combined != lastEmitted) onPartial(combined)
                    break
                }
            }
            val finalCombined = itemTexts.values.joinToString("\n\n").trim()
            if (finalCombined.isNotBlank()) {
                if (finalCombined != lastEmitted) onPartial(finalCombined)
            } else {
                throw IllegalStateException("等待远程 Agent 回复超时，请确认电脑端 `${agentId}` 已登录且未卡在审批提示")
            }
        } finally {
            conn.unsubscribe(subReqId, activeSessionId)
            eventChannel.close()
        }
    }

    private suspend fun openAuthenticatedConnection(cfg: LanConfig): AuthenticatedConnection {
        val serverPubKey = decodePublicKey(cfg.serverPublicKeyB64)
        val clientHello = OrcaE2eeV2Session.createClientHello()
        val legacySharedKey = TweetNaClBox.before(serverPubKey, clientHello.clientKeyPair.secretKey)

        val readySignal = CompletableDeferred<Unit>()
        val authSignal = CompletableDeferred<Unit>()
        val pendingCalls = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
        val streamHandlers = ConcurrentHashMap<String, Pair<(JSONObject) -> Unit, (Throwable) -> Unit>>()
        var handshakeState = 0 // 0=awaiting_ready, 1=awaiting_auth, 2=ready
        var v2Session: OrcaE2eeV2Session? = null

        fun sealOutbound(plaintext: String): String =
            v2Session?.sealText(plaintext) ?: encryptFrame(plaintext, legacySharedKey)

        fun openInbound(frameB64: String): String? =
            v2Session?.openText(frameB64) ?: decryptFrame(frameB64, legacySharedKey)

        val request = Request.Builder().url(cfg.wsUrl).build()
        val ws = wsHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                // Always initiate Orca Mobile E2EE v2 (avoids "使用旧版加密" warning on desktop Orca)
                webSocket.send(clientHello.helloJson)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (handshakeState == 0) {
                    val obj = runCatching { JSONObject(text) }.getOrNull()
                    if (obj?.optString("type") == "e2ee_ready") {
                        try {
                            if (obj.optInt("v", 1) == 2) {
                                val session = OrcaE2eeV2Session.completeHandshake(clientHello, obj, serverPubKey)
                                v2Session = session
                                handshakeState = 1
                                readySignal.complete(Unit)
                                val authPlain = JSONObject()
                                    .put("type", "e2ee_auth")
                                    .put("v", 2)
                                    .put("deviceToken", cfg.deviceToken)
                                    .put("transcriptHashB64", session.transcriptHashB64)
                                    .put("clientCapabilities", JSONArray(CLIENT_CAPABILITIES))
                                    .toString()
                                webSocket.send(session.sealText(authPlain))
                            } else {
                                handshakeState = 1
                                readySignal.complete(Unit)
                                val authPlain = JSONObject()
                                    .put("type", "e2ee_auth")
                                    .put("deviceToken", cfg.deviceToken)
                                    .put("clientCapabilities", JSONArray(CLIENT_CAPABILITIES))
                                    .toString()
                                webSocket.send(encryptFrame(authPlain, legacySharedKey))
                            }
                        } catch (t: Throwable) {
                            readySignal.completeExceptionally(t)
                            authSignal.completeExceptionally(t)
                        }
                    } else {
                        val err = IllegalStateException("E2EE v2 握手失败：$text")
                        readySignal.completeExceptionally(err)
                        authSignal.completeExceptionally(err)
                    }
                    return
                }

                val decrypted = openInbound(text)
                if (decrypted == null) {
                    if (handshakeState == 1) {
                        authSignal.completeExceptionally(IllegalStateException("E2EE v2 解密失败，请检查服务端公钥是否匹配"))
                    }
                    return
                }

                val obj = runCatching { JSONObject(decrypted) }.getOrNull() ?: return
                if (obj.optBoolean("_keepalive", false)) return

                if (handshakeState == 1) {
                    if (obj.optString("type") == "e2ee_authenticated") {
                        val expectedHash = v2Session?.transcriptHashB64
                        val serverHash = obj.optString("transcriptHashB64", "")
                        if (expectedHash != null && serverHash.isNotEmpty() && serverHash != expectedHash) {
                            authSignal.completeExceptionally(IllegalStateException("E2EE v2 transcriptHash 校验失败"))
                            return
                        }
                        handshakeState = 2
                        authSignal.complete(Unit)
                    } else {
                        val reason = obj.optString("message").ifBlank { obj.optString("code", "设备认证被拒绝") }
                        authSignal.completeExceptionally(IllegalStateException("Orca 配对认证失败：$reason"))
                    }
                    return
                }

                val id = obj.optString("id", "")
                if (id.isNotEmpty()) {
                    val streamPair = streamHandlers[id]
                    if (streamPair != null) {
                        if (obj.optBoolean("ok", true)) {
                            val result = obj.optJSONObject("result")
                            if (result != null) streamPair.first(result)
                        } else {
                            val errObj = obj.optJSONObject("error")
                            val code = errObj?.optString("code", "stream_error") ?: "stream_error"
                            val msg = errObj?.optString("message", "订阅流失败") ?: "订阅流失败"
                            streamPair.second(IllegalStateException("[$code] $msg"))
                        }
                        return
                    }
                    val deferred = pendingCalls.remove(id)
                    if (deferred != null) {
                        if (obj.optBoolean("ok", false)) {
                            deferred.complete(obj)
                        } else {
                            val errObj = obj.optJSONObject("error")
                            val code = errObj?.optString("code", "rpc_error") ?: "rpc_error"
                            val msg = errObj?.optString("message", "RPC 调用失败") ?: "RPC 调用失败"
                            deferred.completeExceptionally(IllegalStateException("[$code] $msg"))
                        }
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val err = IllegalStateException("无法连接 ${cfg.wsUrl}：${t.message ?: "网络不可达"}", t)
                readySignal.completeExceptionally(err)
                authSignal.completeExceptionally(err)
                pendingCalls.values.forEach { it.completeExceptionally(err) }
                pendingCalls.clear()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                val err = IllegalStateException("连接已关闭 ($code: $reason)")
                if (!authSignal.isCompleted) authSignal.completeExceptionally(err)
                pendingCalls.values.forEach { it.completeExceptionally(err) }
                pendingCalls.clear()
            }
        })

        try {
            withTimeout(10_000L) {
                readySignal.await()
                authSignal.await()
            }
        } catch (t: Throwable) {
            ws.close(1000, "handshake_failed")
            throw t
        }

        return AuthenticatedConnection(ws, ::sealOutbound, pendingCalls, streamHandlers)
    }

    private class AuthenticatedConnection(
        private val ws: WebSocket,
        private val sealOutbound: (String) -> String,
        private val pendingCalls: ConcurrentHashMap<String, CompletableDeferred<JSONObject>>,
        private val streamHandlers: ConcurrentHashMap<String, Pair<(JSONObject) -> Unit, (Throwable) -> Unit>>
    ) {
        suspend fun call(method: String, params: JSONObject, timeoutMs: Long = 35_000L): JSONObject {
            val id = UUID.randomUUID().toString()
            val deferred = CompletableDeferred<JSONObject>()
            pendingCalls[id] = deferred
            val req = JSONObject()
                .put("id", id)
                .put("method", method)
                .put("params", params)
            ws.send(sealOutbound(req.toString()))
            return try {
                withTimeout(timeoutMs) { deferred.await() }
            } catch (t: Throwable) {
                pendingCalls.remove(id)
                throw IllegalStateException("RPC `$method` 失败：${t.message ?: t.javaClass.simpleName}", t)
            }
        }

        fun subscribe(
            method: String,
            params: JSONObject,
            onEvent: (JSONObject) -> Unit,
            onError: (Throwable) -> Unit
        ): String {
            val id = UUID.randomUUID().toString()
            streamHandlers[id] = Pair(onEvent, onError)
            val req = JSONObject()
                .put("id", id)
                .put("method", method)
                .put("params", params)
            ws.send(sealOutbound(req.toString()))
            return id
        }

        fun unsubscribe(subReqId: String, sessionId: String) {
            streamHandlers.remove(subReqId)
            runCatching {
                val req = JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("method", "agentSession.unsubscribe")
                    .put("params", JSONObject().put("sessionId", sessionId))
                ws.send(sealOutbound(req.toString()))
            }
        }

        fun close() {
            streamHandlers.clear()
            pendingCalls.clear()
            runCatching { ws.close(1000, "done") }
        }
    }

    private fun extractWorktreeIds(rpcResponse: JSONObject?): List<String> {
        val result = rpcResponse?.opt("result") ?: return emptyList()
        val arr = when (result) {
            is JSONArray -> result
            is JSONObject -> result.optJSONArray("worktrees") ?: result.optJSONArray("items")
            else -> null
        } ?: return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { item.optString("path").ifBlank { item.optString("name") } }
            if (id.isNotBlank()) out.add(id)
        }
        return out
    }

    private fun extractFirstStructuredAgent(rpcResponse: JSONObject?): String? {
        val result = rpcResponse?.opt("result") ?: return null
        val arr = when (result) {
            is JSONArray -> result
            is JSONObject -> result.optJSONArray("agents") ?: result.optJSONArray("items")
            else -> null
        } ?: return null
        for (i in 0 until arr.length()) {
            val item = arr.opt(i)
            val name = when (item) {
                is String -> item
                is JSONObject -> item.optString("id").ifBlank { item.optString("agent").ifBlank { item.optString("name") } }
                else -> ""
            }
            if (name.isNotBlank()) return name
        }
        return null
    }

    private fun extractFirstAgentId(rpcResponse: JSONObject?): String? {
        val result = rpcResponse?.opt("result") ?: return null
        val arr = when (result) {
            is JSONArray -> result
            is JSONObject -> result.optJSONArray("agents") ?: result.optJSONArray("items")
            else -> null
        } ?: return null
        val first = arr.optJSONObject(0) ?: return null
        return first.optString("id").ifBlank { first.optString("sessionId") }.ifBlank { null }
    }

    private fun extractTextFromRenderItem(item: JSONObject): String {
        val direct = item.optString("text", "")
        if (direct.isNotBlank()) return direct
        val blocks = item.optJSONArray("blocks")
            ?: item.optJSONObject("body")?.optJSONArray("blocks")
            ?: item.optJSONArray("content")
            ?: return ""
        val sb = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            val t = b.optString("text", "")
            if (t.isNotBlank()) {
                if (sb.isNotEmpty()) sb.append("\n")
                sb.append(t)
            }
        }
        return sb.toString()
    }

    private fun extractLatestAssistantText(rpcResponse: JSONObject?): String {
        val result = rpcResponse?.optJSONObject("result") ?: return ""
        val direct = result.optString("text", "").ifBlank { result.optString("output", "") }
        if (direct.isNotBlank()) return direct
        val messages = result.optJSONArray("messages") ?: return ""
        for (i in messages.length() - 1 downTo 0) {
            val m = messages.optJSONObject(i) ?: continue
            if (m.optString("role") == "assistant") {
                val t = extractTextFromRenderItem(m)
                if (t.isNotBlank()) return t
            }
        }
        return ""
    }

    companion object {
        private const val PREFS_NAME = "mathboard_orca_lan_v1"

        private val CLIENT_CAPABILITIES = listOf(
            "agent-session.structured.v1",
            "agent-session.structured.claude.v1",
            "agent-session.structured.registered-agents.v1",
            "agent-session.structured.client-launch-mode.v1",
            "agent-session.pending-send-result.v1"
        )

        internal fun createOperationId(nowMs: Long = System.currentTimeMillis()): String {
            val entropy = UUID.randomUUID().toString().replace("-", "").lowercase()
            return "$nowMs-$entropy"
        }

        internal fun canonicalizeJson(value: Any?): String = when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> {
                val keys = mutableListOf<String>()
                val it = value.keys()
                while (it.hasNext()) keys.add(it.next())
                keys.sort()
                keys.joinToString(",", "{", "}") { k ->
                    "${JSONObject.quote(k)}:${canonicalizeJson(value.opt(k))}"
                }
            }
            is JSONArray -> {
                (0 until value.length()).joinToString(",", "[", "]") { idx ->
                    canonicalizeJson(value.opt(idx))
                }
            }
            is String -> JSONObject.quote(value)
            is Boolean, is Number -> value.toString()
            else -> JSONObject.quote(value.toString())
        }

        internal fun structuredPayloadFingerprint(method: String, sessionId: String, fields: JSONObject): String {
            val root = JSONObject()
                .put("method", method)
                .put("sessionId", sessionId)
                .put("fields", fields)
            return sha256Hex(canonicalizeJson(root))
        }

        internal fun encryptFrame(plaintext: String, sharedKey: ByteArray): String {
            val bundle = TweetNaClBox.encryptBundle(plaintext.toByteArray(Charsets.UTF_8), sharedKey)
            return java.util.Base64.getEncoder().encodeToString(bundle)
        }

        internal fun decryptFrame(frameB64: String, sharedKey: ByteArray): String? {
            val bundle = runCatching { java.util.Base64.getDecoder().decode(frameB64.trim()) }.getOrNull() ?: return null
            val plain = TweetNaClBox.decryptBundle(bundle, sharedKey) ?: return null
            return String(plain, Charsets.UTF_8)
        }

        internal fun decodePublicKey(b64: String): ByteArray {
            val raw = java.util.Base64.getDecoder().decode(b64.trim())
            if (raw.size != TweetNaClBox.PUBLIC_KEY_BYTES) {
                throw IllegalArgumentException("服务端公钥必须是 32 字节 Base64，当前为 ${raw.size} 字节")
            }
            return raw
        }

        /**
         * Parses `orca://pair?code=<base64url>` (or `#<base64url>` or bare `<base64url>`)
         * matching `src/shared/remote-runtime/pairing/pairing.ts`.
         */
        fun parsePairingOffer(rawInput: String): ParsedPairingOffer? {
            val trimmed = rawInput.trim().trim('"', '\'', '`', '<', '>')
            if (trimmed.isEmpty() || trimmed.length > 8192) return null

            val code = if (trimmed.lowercase().startsWith("orca://")) {
                val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
                if (!uri.scheme.equals("orca", ignoreCase = true) || !uri.host.equals("pair", ignoreCase = true)) {
                    return null
                }
                val queryCode = uri.rawQuery
                    ?.split('&')
                    ?.firstOrNull { it.startsWith("code=") }
                    ?.removePrefix("code=")
                queryCode?.takeIf { it.isNotBlank() } ?: uri.rawFragment?.takeIf { it.isNotBlank() } ?: return null
            } else {
                trimmed
            }

            if (code.any { it.isWhitespace() }) return null
            val normalizedB64 = code.replace('-', '+').replace('_', '/').let { s ->
                when (s.length % 4) {
                    0 -> s
                    2 -> "$s=="
                    3 -> "$s="
                    else -> return null
                }
            }
            val jsonText = runCatching {
                String(java.util.Base64.getDecoder().decode(normalizedB64), Charsets.UTF_8)
            }.getOrNull() ?: return null

            val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val v = obj.optInt("v", -1)
            val endpoint = obj.optString("endpoint", "").trim()
            val deviceToken = obj.optString("deviceToken", "").trim()
            val publicKeyB64 = obj.optString("publicKeyB64", "").trim()
            if (v != 2 || endpoint.isEmpty() || deviceToken.isEmpty() || publicKeyB64.isEmpty()) return null

            val epUri = runCatching { URI(endpoint) }.getOrNull() ?: return null
            val host = epUri.host?.takeIf { it.isNotBlank() } ?: return null
            val port = if (epUri.port in 1..65535) epUri.port else 6768

            return ParsedPairingOffer(
                version = v,
                endpoint = endpoint,
                host = host,
                port = port,
                deviceToken = deviceToken,
                publicKeyB64 = publicKeyB64,
                pairedDeviceId = obj.optString("pairedDeviceId", ""),
                scope = obj.optString("scope", "")
            )
        }

        private fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
