package com.mathboard.nativeapp.collab.host

/** One main-thread lease per service. Repeated starts cannot extend the OS timeout. */
internal class HostCpuLease(private val acquire: (Long) -> AutoCloseable) : AutoCloseable {
    private var started = false
    private var lease: AutoCloseable? = null

    fun start() {
        if (started) return
        started = true
        lease = acquire(6L * 60 * 60 * 1000)
    }

    override fun close() {
        started = true
        val current = lease
        lease = null
        current?.close()
    }
}
