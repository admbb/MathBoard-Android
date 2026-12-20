package com.mathboard.nativeapp.network

import android.graphics.Bitmap
import com.mathboard.nativeapp.model.TeachingStage
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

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
class OrcaLanRpcClient(private val store: ConfigStore) {
    interface ConfigStore {
        val secureStorageAvailable: Boolean
        val configurationRevision: Int
        fun getConfig(): LanConfig
        fun write(config: LanConfig)
    }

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

    val secureStorageAvailable get() = store.secureStorageAvailable
    val configurationRevision get() = store.configurationRevision

    data class HostCatalog(
        val summary: String,
        val worktrees: List<String>,
        val agents: List<String>
    )

    @Volatile
    private var cachedSessionId: String? = null
    @Volatile
    private var cachedRuntimeFence: Int? = null

    private var sessionStage: TeachingStage? = null

    fun resetSession() {
        cachedSessionId = null
        cachedRuntimeFence = null
    }

    private suspend fun cancelTurn(conn: AuthenticatedConnection, sid: String, fence: Int): Boolean =
        withContext(NonCancellable) {
            runCatching {
                val method = "agentSession.cancel"
                val envelope = JSONObject()
                    .put("sessionId", sid)
                    .put("clientOperationId", createOperationId())
                    .put("expectedRuntimeFence", fence)
                    .put("payloadFingerprint", structuredPayloadFingerprint(method, sid, JSONObject()))
                checkedResult(conn.call(method, JSONObject().put("envelope", envelope), timeoutMs = 3500L))
            }.isSuccess
        }

    fun getConfig() = store.getConfig()

    fun saveConfig(config: LanConfig) {
        check(secureStorageAvailable) { "无法打开安全存储" }
        require(config.isConfigured)
        if (config == getConfig()) return
        resetSession()
        store.write(config)
    }

    // Probe only authenticated service availability. Never create a teaching session here.
    suspend fun checkReady(): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = openAuthenticatedConnection(getConfig())
            try {
                checkedResult(conn.call("status.get", JSONObject(), timeoutMs = 5000L))
                true
            } finally {
                conn.close()
            }
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            false
        }
    }

    fun isConfigured(): Boolean = getConfig().isConfigured

    /**
     * Connects to the configured LAN Orca server, completes E2EE v2 auth,
     * and discovers available worktrees & agents.
     */
    suspend fun fetchHostCatalog(configOverride: LanConfig? = null): HostCatalog =
        discoverOrcaHost(configOverride ?: getConfig())

    suspend fun testConnection(configOverride: LanConfig? = null): String =
        fetchHostCatalog(configOverride).summary

    /**
     * Streams an AI conversation turn directly over encrypted LAN WebSocket RPC to remote Orca.
     * Supports uploading canvas/selection/photo bitmaps via `agentSessionAttachment`.
     */
    private var sessionPrompt: String? = null

    fun streamChat(
        input: String, attachments: List<Bitmap>, stage: TeachingStage,
        customOverride: String? = null, extraInstruction: String? = null
    ): Flow<TutorUpdate> = channelFlow {
        val effective = stage.effectiveSystemPrompt(customOverride, extraInstruction)
        if (sessionStage != stage || sessionPrompt != effective) {
            sessionPrompt = effective
            resetSession()
            sessionStage = stage
        }
        val question = stage.effectiveLanQuestion(input, customOverride, extraInstruction)
        val cfg = getConfig()
        if (!cfg.isConfigured) {
            throw IllegalStateException("尚未配置局域网 Orca 连接，请在右上角「设置 → 局域网直连 Orca」中粘贴配对码或填写 IP")
        }

        val conn = openAuthenticatedConnection(cfg)
        try {
            send(TutorUpdate(status = "已连接局域网，正在准备回复…"))

            // 1. Resolve target worktree
            val worktreeId = cfg.preferredWorktree.ifBlank {
                val wtRes = runCatching { conn.call("worktree.list", JSONObject(), timeoutMs = 8000L) }.getOrNull()
                extractWorktreeIds(wtRes).firstOrNull().orEmpty()
            }

            // Legacy text fallback is safe only if structured RPC is unavailable before sending.
            var mayFallback = attachments.isEmpty() && cfg.preferredAgent.isBlank() && cfg.preferredWorktree.isBlank()
            val fallbackErr = try {
                streamViaStructuredSession(conn, cfg, worktreeId, question, attachments, { mayFallback = false }) {
                    send(it)
                }
                return@channelFlow
            } catch (err: Exception) {
                currentCoroutineContext().ensureActive()
                if (!mayFallback || !isMissingMethod(err.message.orEmpty())) throw err
                err
            }
            val agentsRes = conn.call("agent.list", JSONObject(), timeoutMs = 8000L)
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
                        send(TutorUpdate(text))
                    }
                    val busy = readRes?.optJSONObject("result")?.optBoolean("working", false) == true
                    if (!busy && lastText.isNotBlank() && tick >= 2) break
                }
                if (lastText.isNotBlank()) return@channelFlow
            }

            throw fallbackErr
        } finally {
            conn.close()
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun uploadBitmapToHost(conn: AuthenticatedConnection, sid: String, bmp: Bitmap): String {
        val bytes = encodeAttachment(bmp)
        return uploadAttachment(sid, bytes) { method, params ->
            conn.call(method, params, timeoutMs = 15_000L).optJSONObject("result") ?: JSONObject()
        }
    }

    private suspend fun streamViaStructuredSession(
        conn: AuthenticatedConnection,
        cfg: LanConfig,
        worktreeId: String,
        question: String,
        attachments: List<Bitmap>,
        beforeSend: () -> Unit,
        onPartial: suspend (TutorUpdate) -> Unit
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
            onPartial(TutorUpdate(status = "正在远程工作区创建 `${agentId}` 会话…"))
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
            val created = checkedResult(createRes)
            val createdId = created.optString("sessionId").ifBlank { sessionId }
            val createdFence = created.optInt("fence", 1)
            check(cfg == getConfig()) { "直连配置已更改，请重新提问" }
            cachedSessionId = createdId
            cachedRuntimeFence = createdFence
            fence = createdFence
        }

        val activeSessionId = cachedSessionId ?: sessionId
        val imagePaths = attachments.mapIndexed { index, bitmap ->
            onPartial(TutorUpdate(status = "正在加密上传图片 ${index + 1}/${attachments.size}…"))
            uploadBitmapToHost(conn, activeSessionId, bitmap)
        }
        var sendStarted = false
        val eventChannel = Channel<Result<JSONObject>>(Channel.BUFFERED)
        // Omit textAppend:1 so Orca publishes full reduced item states in every snapshot/batch frame.
        val subReqId = conn.subscribe(
            method = "agentSession.subscribe",
            params = JSONObject().put("sessionId", activeSessionId),
            onEvent = { ev ->
                if (eventChannel.trySend(Result.success(ev)).isFailure) eventChannel.close(IllegalStateException("消息积压，请重新连接"))
            },
            onError = { err -> eventChannel.close(err) }
        )

        try {
            // Never send before the initial snapshot, or the previous answer could be replayed.
            val preExistingItemIds = HashSet<String>()
            val preExistingTurnId: String
            val openingSnap = withTimeoutOrNull(12_000L) { eventChannel.receive().getOrThrow() }
                ?: error("等待 Orca 会话快照超时，问题尚未发送")
            run {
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

            onPartial(TutorUpdate(status = "会话已就绪，正在发送问题给 `${agentId}`…"))
            val blocks = JSONArray().put(JSONObject().put("type", "text").put("text", question))
            for (imgPath in imagePaths) {
                blocks.put(JSONObject().put("type", "image-ref").put("path", imgPath))
            }
            val sendBody = JSONObject()
                .put("kind", "message")
                .put("role", "user")
                .put("blocks", blocks)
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

            check(cfg == getConfig()) { "直连配置已更改，请重新提问" }
            currentCoroutineContext().ensureActive()
            beforeSend()
            sendStarted = true
            checkedResult(conn.call("agentSession.send", sendParams, timeoutMs = 35_000L))
            onPartial(TutorUpdate(status = "`${agentId}` 正在思考并生成回复…"))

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
                val received = withTimeoutOrNull(waitMs) { eventChannel.receive() }
                    ?: break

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
                    onPartial(TutorUpdate(combined))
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
                    if (combined != lastEmitted) onPartial(TutorUpdate(combined))
                    break
                }
            }
            val finalCombined = itemTexts.values.joinToString("\n\n").trim()
            if (finalCombined.isNotBlank()) {
                if (finalCombined != lastEmitted) onPartial(TutorUpdate(finalCombined))
            } else {
                throw IllegalStateException("等待远程 Agent 回复超时，请确认电脑端 `${agentId}` 已登录且未卡在审批提示")
            }
        } finally {
            if (sendStarted && !currentCoroutineContext().isActive) {
                if (!cancelTurn(conn, activeSessionId, cachedRuntimeFence ?: fence ?: 1) &&
                    activeSessionId == cachedSessionId
                ) resetSession()
            }
            conn.unsubscribe(subReqId, activeSessionId)
            eventChannel.close()
        }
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
        internal fun isMissingMethod(message: String) =
            listOf("method_not_found", "unknown_method", "unknown method", "method not found").any {
                message.contains(it, ignoreCase = true)
            }

        internal suspend fun uploadAttachment(
            sid: String, bytes: ByteArray, rpc: suspend (String, JSONObject) -> JSONObject
        ): String {
            val prefix = "agentSessionAttachment.upload"
            val start = JSONObject().put("sessionId", sid).put("name", "mathboard.png").put("byteLength", bytes.size)
            val id = rpc(prefix + "Start", start).getString("uploadId")
            fun params() = JSONObject().put("uploadId", id)
            try {
                var offset = 0
                while (offset < bytes.size) {
                    val end = minOf(bytes.size, offset + 192 * 1024)
                    val chunk = java.util.Base64.getEncoder().encodeToString(bytes.copyOfRange(offset, end))
                    val ack = rpc(prefix + "Append", params().put("offset", offset).put("contentBase64", chunk))
                    check(ack.getInt("receivedBytes") == end) { "图片分块长度不符，已中止发送" }
                    offset = end
                }
                val result = rpc(prefix + "Commit", params())
                check(result.getInt("byteLength") == bytes.size && result.optString("path").isNotBlank()) {
                    "Orca 图片上传不完整，未发送问题"
                }
                return result.getString("path")
            } catch (e: Throwable) {
                withContext(NonCancellable) {
                    runCatching { withTimeout(2000L) { rpc(prefix + "Abort", params()) } }
                }
                throw e
            }
        }

        internal fun createOperationId(nowMs: Long = System.currentTimeMillis()): String {
            val entropy = UUID.randomUUID().toString().replace("-", "").lowercase()
            return "$nowMs-$entropy"
        }

        // A transport acknowledgement can carry a refused agent operation.
        internal fun checkedResult(response: JSONObject): JSONObject {
            val result = response.optJSONObject("result") ?: error("Orca 未返回操作确认")
            val value = result.optJSONObject("value") ?: result
            val submission = value.optJSONObject("submission")
            if (!result.optBoolean("ok", true) || submission?.optString("dispatchState") == "rejected") {
                val refusal = result.optJSONObject("refusal") ?: result.optJSONObject("error")
                    ?: submission?.optJSONObject("rejection")
                val reason = refusal?.optString("message").orEmpty().ifBlank {
                    refusal?.optString("code").orEmpty().ifBlank { "请新建对话并检查工作区与 Agent 状态" }
                }
                error("Orca 拒绝了本次操作：$reason")
            }
            return value
        }

        // Android JSONObject.quote escapes slashes. Orca computes the fingerprint using JSON.stringify.
        private fun quoteForWire(value: String): String = buildString {
            append('"')
            value.forEachIndexed { i, c ->
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\u000c' -> append("\\f")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> {
                        val unpaired = (c.isHighSurrogate() && value.getOrNull(i + 1)?.isLowSurrogate() != true) ||
                            (c.isLowSurrogate() && value.getOrNull(i - 1)?.isHighSurrogate() != true)
                        if (c.code < 32 || unpaired) append("\\u").append(c.code.toString(16).padStart(4, '0'))
                        else append(c)
                    }
                }
            }
            append('"')
        }

        internal fun canonicalizeJson(value: Any?): String = when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> {
                val keys = mutableListOf<String>()
                val it = value.keys()
                while (it.hasNext()) keys.add(it.next())
                keys.sort()
                keys.joinToString(",", "{", "}") { k ->
                    "${quoteForWire(k)}:${canonicalizeJson(value.opt(k))}"
                }
            }
            is JSONArray -> {
                (0 until value.length()).joinToString(",", "[", "]") { idx ->
                    canonicalizeJson(value.opt(idx))
                }
            }
            is String -> quoteForWire(value)
            is Boolean, is Number -> value.toString()
            else -> quoteForWire(value.toString())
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

        fun parsePairingOffer(rawInput: String): ParsedPairingOffer? = parseOrcaOffer(rawInput)

        private fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
