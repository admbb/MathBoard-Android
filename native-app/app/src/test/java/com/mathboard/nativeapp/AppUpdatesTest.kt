package com.mathboard.nativeapp

import com.mathboard.nativeapp.ui.gemini.AppUpdates
import com.mathboard.nativeapp.ui.gemini.isReleaseCacheFresh
import okhttp3.OkHttpClient
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import org.junit.Assert.*
import org.junit.Test

class AppUpdatesTest {
    @Test fun sendsEtagAndReusesCachedReleaseOnNotModified() {
        val hash = "b".repeat(64)
        val payload = """{"tag_name":"v7.19.0","body":"日志","assets":[{"name":"MathBoard-841-arm64.apk","digest":"sha256:$hash","size":123,"browser_download_url":"https://github.com/admbb/MathBoard-Android/releases/download/v7.19.0/MathBoard-841-arm64.apk"}]}"""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            if (exchange.requestHeaders.getFirst("User-Agent") != "MathBoard-Android/" + BuildConfig.VERSION_NAME) {
                exchange.sendResponseHeaders(400, -1)
                exchange.close()
                return@createContext
            }
            exchange.responseHeaders.add("ETag", "\"v1\"")
            if (exchange.requestHeaders.getFirst("If-None-Match") == "\"v1\"") {
                exchange.sendResponseHeaders(304, -1)
            } else {
                val bytes = payload.toByteArray(Charsets.UTF_8)
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            exchange.close()
        }
        server.start()
        val client = OkHttpClient()
        try {
            val url = "http://127.0.0.1:${server.address.port}/"
            val first = AppUpdates.fetch(client, url, null, null)
            assertEquals("\"v1\"", first.etag)
            val second = AppUpdates.fetch(client, url, first.payload, first.etag)
            assertEquals(first, second)
        } finally { server.stop(0); client.dispatcher.executorService.shutdown(); client.connectionPool.evictAll() }
    }
    @Test fun cacheExpiresAndClockRollbackIsRejected() {
        val checked = 10_000_000L
        assertTrue(isReleaseCacheFresh(checked + 1, checked))
        assertFalse(isReleaseCacheFresh(checked + 6 * 60 * 60 * 1000L, checked))
        assertFalse(isReleaseCacheFresh(checked - 1, checked))
    }
    @Test fun validatesReleaseAsset() {
        val hash = "a".repeat(64)
        val json = """{"tag_name":"v7.19.0","body":"更新说明","assets":[{"name":"MathBoard-841-arm64.apk","digest":"sha256:$hash","size":123,"browser_download_url":"https://github.com/admbb/MathBoard-Android/releases/download/v7.19.0/MathBoard-841-arm64.apk"}]}"""
        val release = requireNotNull(AppUpdates.parse(json))
        val debug = json.replace("-arm64.apk", "-arm64-debug.apk")
        val next = debug.replace("841", "849")
        val draft = debug.replace("841", "850").replace("{\"tag_name", "{\"draft\":true,\"tag_name")
        assertNull(AppUpdates.parse(debug))
        assertNull(AppUpdates.parse("[$json]", true))
        assertEquals(849L, AppUpdates.parse("[$draft,$json,$debug,$next]", true)?.code)
        val compact = requireNotNull(AppUpdates.encodeCache(release.copy(notes = "长日志".repeat(4000))))
        assertTrue(compact.toByteArray().size < 1024)
        assertEquals(release.copy(notes = ""), AppUpdates.decodeCache(compact, false))
        assertNull(AppUpdates.decodeCache(compact, true))
        assertNull(AppUpdates.decodeCache("bad", false))
        assertEquals(841L, release.code)
        assertEquals(hash, release.digest)
        assertEquals("更新说明", release.notes)
        assertNull(AppUpdates.parse(json.replace("github.com/admbb", "example.com/admbb")))
        assertNull(AppUpdates.parse(json.replace("sha256:$hash", "sha256:bad")))
    }
}
