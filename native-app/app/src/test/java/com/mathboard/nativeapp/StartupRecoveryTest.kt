package com.mathboard.nativeapp

import org.junit.Assert.*
import org.junit.Test

class StartupRecoveryTest {
    @Test fun reportKeepsCauseAndFramesWithoutUserData() {
        val cause = IllegalStateException("private contents")
        val trace = startupTrace(RuntimeException("token=secret", cause))
        assertTrue(trace.contains("IllegalStateException"))
        assertTrue(trace.contains("StartupRecoveryTest"))
        assertFalse(trace.contains("private contents"))
        assertFalse(trace.contains("secret"))
    }
}
