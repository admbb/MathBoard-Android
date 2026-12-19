package com.mathboard.nativeapp

import org.junit.Assert.*
import org.junit.Test

class StartupRecoveryTest {
    @Test fun diagnosticIncludesEventTimeOnlyWhenKnown() {
        assertEquals("ANR", timedReport("ANR", 0L))
        val detail = timedReport("ANR", 1_700_000_000_000L)
        assertTrue(detail.contains("2023-11-"))
        assertTrue(detail.endsWith("ANR"))
    }
    @Test fun reportKeepsCauseAndFramesWithoutUserData() {
        val cause = IllegalStateException("private contents")
        val trace = startupTrace(RuntimeException("token=secret", cause))
        assertTrue(trace.contains("IllegalStateException"))
        assertTrue(trace.contains("StartupRecoveryTest"))
        assertFalse(trace.contains("private contents"))
        assertFalse(trace.contains("secret"))
    }
}
