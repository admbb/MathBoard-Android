package com.mathboard.nativeapp.network

import com.mathboard.nativeapp.network.OrcaLanRpcClient.HostCatalog
import com.mathboard.nativeapp.network.OrcaLanRpcClient.LanConfig
import com.mathboard.nativeapp.network.OrcaLanRpcClient.ParsedPairingOffer
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Connects to the configured LAN Orca server, completes E2EE v2 auth,
 * and discovers available worktrees & agents.
 */
internal suspend fun discoverOrcaHost(cfg: LanConfig): HostCatalog = withContext(Dispatchers.IO) {
    if (!cfg.isConfigured) {
        throw IllegalStateException("请先填写局域网 IP、端口、设备 Token 与服务端公钥（或粘贴 Orca 配对码）")
    }
    val conn = openAuthenticatedConnection(cfg)
    try {
        val statusRes = conn.call("status.get", JSONObject(), timeoutMs = 8000L)
        val runtimeId = statusRes.optJSONObject("_meta")?.optString("runtimeId").orEmpty()
        val worktreesRes = runCatching { conn.call("worktree.list", JSONObject(), timeoutMs = 8000L) }.getOrNull()
        val agentsRes = runCatching { conn.call("agentSession.agents", JSONObject(), timeoutMs = 8000L) }.getOrNull()
        val worktrees = extractWorktreeIds(worktreesRes)
        val agents = extractAllStructuredAgents(agentsRes)
        val suffix = if (runtimeId.isNotBlank()) " · runtime ${runtimeId.take(8)}" else ""
        val summary = "直连成功 (${cfg.host}:${cfg.port}$suffix)，发现 ${worktrees.size} 个工作区、${agents.size} 个 Agent"
        HostCatalog(summary = summary, worktrees = worktrees, agents = agents)
    } finally {
        conn.close()
    }
}

internal fun extractWorktreeIds(rpcResponse: JSONObject?): List<String> {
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

internal fun extractAllStructuredAgents(rpcResponse: JSONObject?): List<String> {
    val result = rpcResponse?.opt("result") ?: return emptyList()
    val arr = when (result) {
        is JSONArray -> result
        is JSONObject -> result.optJSONArray("agents") ?: result.optJSONArray("items")
        else -> null
    } ?: return emptyList()
    val out = mutableListOf<String>()
    for (i in 0 until arr.length()) {
        val item = arr.opt(i)
        val name = when (item) {
            is String -> item
            is JSONObject -> item.optString("id").ifBlank { item.optString("agent").ifBlank { item.optString("name") } }
            else -> ""
        }
        if (name.isNotBlank() && name !in out) out.add(name)
    }
    return out
}

internal fun extractFirstStructuredAgent(rpcResponse: JSONObject?): String? =
    extractAllStructuredAgents(rpcResponse).firstOrNull()

internal fun extractFirstAgentId(rpcResponse: JSONObject?): String? {
    val result = rpcResponse?.opt("result") ?: return null
    val arr = when (result) {
        is JSONArray -> result
        is JSONObject -> result.optJSONArray("agents") ?: result.optJSONArray("items")
        else -> null
    } ?: return null
    val first = arr.optJSONObject(0) ?: return null
    return first.optString("id").ifBlank { first.optString("sessionId") }.ifBlank { null }
}

/**
 * Parses `orca://pair?code=<base64url>` (or `#<base64url>` or bare `<base64url>`)
 * matching `src/shared/remote-runtime/pairing/pairing.ts`.
 */
internal fun parseOrcaOffer(rawInput: String): ParsedPairingOffer? {
    val trimmed = rawInput.trim().trim('"', '\'', '`', '<', '>')
    if (trimmed.isEmpty() || trimmed.length > 8192) return null

    val jsonText = decodeOffer(trimmed) ?: return null
    val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
    val v = obj.optInt("v", -1)
    val endpoint = obj.optString("endpoint", "").trim()
    val deviceToken = obj.optString("deviceToken", "").trim()
    val publicKeyB64 = obj.optString("publicKeyB64", "").trim()
    if (v != 2 || endpoint.isEmpty() || deviceToken.isEmpty() || publicKeyB64.isEmpty()) return null

    val epUri = runCatching { URI(endpoint) }.getOrNull() ?: return null
    if (!epUri.scheme.equals("ws", true) || epUri.userInfo != null) return null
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


private fun decodeOffer(trimmed: String): String? {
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
    return runCatching {
        String(java.util.Base64.getDecoder().decode(normalizedB64), Charsets.UTF_8)
    }.getOrNull() ?: return null
}
