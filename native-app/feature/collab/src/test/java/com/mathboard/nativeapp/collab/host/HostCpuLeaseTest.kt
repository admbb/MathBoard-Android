package com.mathboard.nativeapp.collab.host

import org.junit.Assert.*
import org.junit.Test

class HostCpuLeaseTest {
    @Test fun duplicateStartsDoNotExtendDeadlineAndStopReleasesOnce() {
        val timeouts = mutableListOf<Long>()
        var releases = 0
        val lease = HostCpuLease { timeouts.add(it); AutoCloseable { releases++ } }
        lease.start()
        lease.start()
        lease.close()
        lease.close()
        lease.start()
        assertEquals(listOf(21_600_000L), timeouts)
        assertEquals(1, releases)
    }

    @Test fun earlyStopPreventsLateAcquisition() {
        val lease = HostCpuLease { error("unexpected acquire") }
        lease.close()
        lease.start()
    }

    @Test fun deniedLockCanStillBeClosed() {
        val lease = HostCpuLease { throw SecurityException() }
        assertThrows(SecurityException::class.java) { lease.start() }
        lease.close()
    }
}
