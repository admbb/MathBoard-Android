package com.mathboard.nativeapp.network

import org.junit.Test
import org.junit.Assert.*

class PairingMigrationTest {
    private val old = mapOf("device_token" to "test", "server_pubkey_b64" to "key", "port" to 6768, "other" to true)

    @Test fun encryptedCommitBeforeCleanup() {
        val secured = mutableMapOf<String, Any?>()
        migratePairing(old, false, { secured.putAll(it); true }, {
            assertEquals(secured.keys, it)
            assertEquals(6768, secured["port"])
            assertFalse("other" in it)
            true
        })
        assertEquals("test", secured["device_token"])
    }
    @Test fun failedCommitPreservesLegacy() {
        var removed = false
        assertThrows(IllegalStateException::class.java) {
            migratePairing(old, false, { false }, { removed = true; true })
        }
        assertFalse(removed)
    }
    @Test fun resumeCleanupWithoutReplacingNewPairing() {
        migratePairing(old, true, { error("overwrite") }, { "device_token" in it })
    }
}
