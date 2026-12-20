package com.mathboard.nativeapp

import com.mathboard.nativeapp.collab.LanCollabClient
import com.mathboard.nativeapp.network.SharedHttpClient
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SharedHttpClientTest {
    @Test fun closingCollaborationDoesNotCancelOtherNetworkCalls() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            exchange.sendResponseHeaders(200, 2)
            exchange.responseBody.use { it.write("ok".toByteArray()) }
        }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val room = LanCollabClient("http://127.0.0.1:${server.address.port}", "", "", "test", scope, {}, {})
        val call = SharedHttpClient.base.newCall(Request.Builder().url("http://127.0.0.1:${server.address.port}/").build())
        val response = java.util.concurrent.atomic.AtomicReference<String>()
        val worker = Thread { response.set(runCatching { call.execute().use { it.body?.string() } }.getOrNull()) }
        try {
            worker.start()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            room.stop()
            assertFalse(call.isCanceled())
            release.countDown(); worker.join(5000)
            assertEquals("ok", response.get())
        } finally {
            release.countDown(); call.cancel(); scope.cancel(); server.stop(0)
        }
    }
}
