package com.mathboard.nativeapp.network

import androidx.datastore.core.*
import androidx.datastore.preferences.core.*
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.subtle.AesGcmJce
import com.mathboard.nativeapp.storage.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class PairingMigrationTest {
    @Test fun namespaceAndLegacyPreservation() {
        val old = mapOf("device_token" to "test", "server_pubkey_b64" to "key", "port" to 6768)
        val first = merged(emptyPreferences(), "orca/", old)
        val cloud = merged(first, "cloud/", mapOf("gemini_api_key" to "cloudKey"))
        val retry = merged(cloud, "orca/", mapOf("device_token" to "older"), true)
        assertEquals("cloudKey", retry[stringPreferencesKey("cloud/gemini_api_key")])
        assertEquals("test", retry[stringPreferencesKey("orca/device_token")])
        assertEquals(6768, retry[intPreferencesKey("orca/port")])
    }

    @Test fun authenticatedRoundTripAndCorruption() = runBlocking {
        val codec = AeadSerializer(AesGcmJce(ByteArray(32)), PreferencesFileSerializer, "test".toByteArray())
        val out = ByteArrayOutputStream()
        val original = merged(emptyPreferences(), "cloud/", mapOf("api_key" to "legacy-value"))
        codec.writeTo(original, out)
        val bytes = out.toByteArray()
        assertFalse(bytes.decodeToString().contains("legacy-value"))
        assertEquals(original, codec.readFrom(bytes.inputStream()))
        bytes[0] = (bytes[0].toInt() xor 1).toByte()
        try { codec.readFrom(bytes.inputStream()); fail("damaged file accepted") }
        catch (_: CorruptionException) { }
    }

    @Test fun concurrentUpdatesKeepAllKeys() = runBlocking {
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(data.value).also { data.value = it }
        }
        val bank = PreferenceBank(store, emptyPreferences(), this) { error("unexpected failure") }
        coroutineScope {
            repeat(100) { i -> launch(Dispatchers.Default) { bank.section("tools").edit().putInt("slot$i",i).apply() } }
        }
        bank.finish()
        assertEquals(100, store.data.value.asMap().size)
        assertEquals(bank.state.value, store.data.value)
    }
}
