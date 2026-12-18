package com.mathboard.nativeapp.network

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.migrations.SharedPreferencesMigration
import androidx.datastore.preferences.core.*
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.integration.android.AndroidKeystoreKmsClient
import com.mathboard.nativeapp.storage.PreferenceStores
import com.mathboard.nativeapp.storage.merged

internal object SecureCredentialStore {
    private const val PAIR = "mathboard_orca_lan_v1"
    private const val OCR = "mathboard_native_ocr_keystore"

    fun open(context: Context) = context.applicationContext.let { app ->
        PreferenceStores.open(app, "credentials", {
            val aead = AndroidKeystoreKmsClient.getOrGenerateNewAeadKey("android-keystore://mathboard_datastore_v1")
            AeadSerializer(aead, PreferencesFileSerializer, (app.packageName + "/credentials/v1").toByteArray())
        }, listOf(
            encryptedImport(app, OCR, "cloud"),
            encryptedImport(app, PAIR + "_encrypted", "orca"),
            SharedPreferencesMigration(app, PAIR, keysToMigrate = setOf("host", "port", "device_token",
                "server_pubkey_b64", "preferred_agent", "preferred_worktree")) { old, current ->
                if (current.contains(stringPreferencesKey("orca/device_token"))) current
                else merged(current, "orca/", old.getAll())
            }
        ))
    }

    // Keep the original encrypted files for rollback until hardware upgrade tests pass.
    private fun encryptedImport(app: Context, file: String, section: String) = object : DataMigration<Preferences> {
        private val marker = booleanPreferencesKey("imported/$file")
        override suspend fun shouldMigrate(currentData: Preferences) = currentData[marker] != true
        override suspend fun migrate(currentData: Preferences): Preferences {
            val legacy = app.getSharedPreferences(file, Context.MODE_PRIVATE)
            val values = if (legacy.all.isEmpty()) emptyMap() else SecurePreferences.open(app, file).all
            return merged(currentData, "$section/", values, true).toMutablePreferences().apply { this[marker] = true }
        }
        override suspend fun cleanUp() = Unit
    }
}
