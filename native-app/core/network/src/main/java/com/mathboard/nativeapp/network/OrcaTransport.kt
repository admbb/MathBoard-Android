package com.mathboard.nativeapp.network

import com.mathboard.nativeapp.network.OrcaLanRpcClient.Companion.decodePublicKey
import com.mathboard.nativeapp.network.OrcaLanRpcClient.Companion.decryptFrame
import com.mathboard.nativeapp.network.OrcaLanRpcClient.Companion.encryptFrame
import com.mathboard.nativeapp.network.OrcaLanRpcClient.LanConfig
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject

private val CLIENT_CAPABILITIES = listOf(
    "agent-session.structured.v1",
    "agent-session.structured.claude.v1",
    "agent-session.structured.registered-agents.v1",
    "agent-session.structured.client-launch-mode.v1",
    "agent-session.pending-send-result.v1"
)

private val wsHttpClient = com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket stays open
    .pingInterval(20, TimeUnit.SECONDS)
    .build()

internal suspend fun openAuthenticatedConnection(cfg: LanConfig): AuthenticatedConnection {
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
    require(request.url.host.equals(cfg.host.trim().removeSurrounding("[", "]"), true) &&
        request.url.port == cfg.port && request.url.username.isEmpty() && request.url.password.isEmpty()) { "主机地址无效" }
    require(android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(request.url.host)) {
        "该地址未获局域网直连授权，请使用已配置的内网主机或 .local / .ts.net 地址"
    }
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
            val err = IllegalStateException("无法连接局域网服务，请在设置中检查配对和网络", t)
            readySignal.completeExceptionally(err)
            authSignal.completeExceptionally(err)
            pendingCalls.values.forEach { it.completeExceptionally(err) }
            pendingCalls.clear()
            streamHandlers.values.forEach { it.second(err) }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            val err = IllegalStateException("连接已关闭 ($code: $reason)")
            if (!authSignal.isCompleted) authSignal.completeExceptionally(err)
            pendingCalls.values.forEach { it.completeExceptionally(err) }
            pendingCalls.clear()
            streamHandlers.values.forEach { it.second(err) }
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

internal class AuthenticatedConnection(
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
        return try {
            currentCoroutineContext().ensureActive()
            check(ws.send(sealOutbound(req.toString()))) { "Orca 连接已断开" }
            withTimeout(timeoutMs) { deferred.await() }
        } catch (t: Throwable) {
            pendingCalls.remove(id)
            currentCoroutineContext().ensureActive()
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
