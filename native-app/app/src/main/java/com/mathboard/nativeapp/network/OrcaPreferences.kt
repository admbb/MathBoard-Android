package com.mathboard.nativeapp.network

import android.content.Context
import com.mathboard.nativeapp.network.OrcaLanRpcClient.LanConfig

internal class OrcaPreferences(context: Context) : OrcaLanRpcClient.ConfigStore {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        runCatching { SecureCredentialStore.open(appContext).section("orca") }.getOrNull()
    }
    private val revision = androidx.compose.runtime.mutableIntStateOf(0)
    override val configurationRevision get() = revision.intValue
    override val secureStorageAvailable get() = prefs != null

    override fun getConfig(): LanConfig {
        val prefs = prefs ?: return LanConfig()
        return LanConfig(
            host = prefs.getString("host", "").orEmpty(),
            port = prefs.getInt("port", 6768).coerceIn(1, 65535),
            deviceToken = prefs.getString("device_token", "").orEmpty(),
            serverPublicKeyB64 = prefs.getString("server_pubkey_b64", "").orEmpty(),
            preferredAgent = prefs.getString("preferred_agent", "").orEmpty(),
            preferredWorktree = prefs.getString("preferred_worktree", "").orEmpty()
        )
    }

    override fun write(config: LanConfig) {
        val prefs = checkNotNull(prefs) { "无法打开安全存储" }
        prefs.edit()
            .putString("host", config.host.trim())
            .putInt("port", config.port.coerceIn(1, 65535))
            .putString("device_token", config.deviceToken.trim())
            .putString("server_pubkey_b64", config.serverPublicKeyB64.trim())
            .putString("preferred_agent", config.preferredAgent.trim())
            .putString("preferred_worktree", config.preferredWorktree.trim())
            .apply()
        revision.intValue++
    }

}
