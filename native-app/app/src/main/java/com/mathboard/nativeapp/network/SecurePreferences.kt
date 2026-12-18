package com.mathboard.nativeapp.network

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

internal object SecurePreferences {
    @Synchronized fun open(context: Context, name: String): SharedPreferences {
        val app = context.applicationContext
        val master = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        return EncryptedSharedPreferences.create(app, name, master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    }

    @Synchronized fun orca(context: Context, name: String): SharedPreferences {
        val old = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val secure = open(context, name + "_encrypted")
        val stored = secure.contains("device_token")
        if (stored && old.contains("device_token")) {
            // A failed Android commit may have updated memory only. Verify decryption and
            // complete a durable encrypted write before retrying plaintext removal.
            check(!secure.getString("device_token", null).isNullOrBlank())
            check(!secure.getString("server_pubkey_b64", null).isNullOrBlank())
            check(secure.edit().putLong("migration_check", System.nanoTime()).commit())
        }
        migratePairing(old.all, stored, { values ->
            val edit = secure.edit()
            values.forEach { (key, value) ->
                when (value) {
                    is String -> edit.putString(key, value)
                    is Int -> edit.putInt(key, value)
                    else -> error("配对配置格式错误")
                }
            }
            edit.commit()
        }, { keys ->
            val edit = old.edit()
            keys.forEach { edit.remove(it) }
            edit.commit()
        })
        return secure
    }
}

// Never drop the original pairing until the encrypted transaction has committed.
internal fun migratePairing(old: Map<String, *>, alreadyStored: Boolean,
                           save: (Map<String, *>) -> Boolean, remove: (Set<String>) -> Boolean) {
    val keys = setOf("host", "port", "device_token", "server_pubkey_b64", "preferred_agent", "preferred_worktree")
    val values = old.filterKeys { it in keys }
    if (values.isEmpty()) return
    if (!alreadyStored) check(save(values)) { "安全存储写入失败" }
    check(remove(values.keys)) { "旧配对信息清理失败" }
}
