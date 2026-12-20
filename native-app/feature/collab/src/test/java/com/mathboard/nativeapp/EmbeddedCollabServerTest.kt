package com.mathboard.nativeapp

import com.mathboard.nativeapp.collab.host.EmbeddedCollabServer
import okhttp3.*
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class EmbeddedCollabServerTest {
    @Test fun bundledBrowserAssetsAreServedAtProtocolPaths() {
        val port = ServerSocket(0).use { it.localPort }
        val dir = Files.createTempDirectory("mathboard-assets").toFile()
        val assets = java.io.File("src/main/assets/collab")
        assertTrue("missing bundled assets", assets.isDirectory)
        val relay = EmbeddedCollabServer(dir) { path -> java.io.File(assets, path).takeIf { it.isFile }?.readBytes() }
        val client = OkHttpClient()
        try {
            relay.start(port)
            for (path in listOf("/join/123456", "/ciphers/aes.js", "/hashes/sha2.js", "/hashes/utils.js")) {
                client.newCall(Request.Builder().url("http://127.0.0.1:$port$path").build()).execute().use {
                    assertEquals(path, 200, it.code)
                    assertTrue(path, (it.body?.bytes()?.size ?: 0) > 100)
                }
            }
            client.newCall(Request.Builder().url("http://127.0.0.1:$port/ciphers/MISSING.js").build()).execute().use {
                assertEquals(404, it.code)
            }
        } finally { relay.stop(); client.dispatcher.executorService.shutdown() }
    }
    @Test fun portConflictIsReportedAndPortIsReleased() {
        val reserved = ServerSocket(0)
        val port = reserved.localPort
        val dir = Files.createTempDirectory("mathboard-port").toFile()
        try {
            repeat(3) {
                val relay = EmbeddedCollabServer(dir) { null }
                try { assertThrows(Exception::class.java) { relay.start(port) } }
                finally { relay.stop() }
            }
        } finally { reserved.close() }
        val retry = EmbeddedCollabServer(dir) { null }
        try {
            retry.start(port)
            OkHttpClient().newCall(Request.Builder().url("http://127.0.0.1:$port/health").build()).execute().use {
                assertEquals(200, it.code)
            }
        } finally { retry.stop() }
        ServerSocket(port).use { assertTrue(it.isBound) }
    }
    @Test fun rejectsCrossOriginAndRevokesKickedClient() {
        val port = ServerSocket(0).use { it.localPort }
        val dir = Files.createTempDirectory("mathboard-kick").toFile()
        val relay = EmbeddedCollabServer(dir) { null }
        val client = OkHttpClient()
        val sockets = mutableListOf<WebSocket>()
        val base = "http://127.0.0.1:$port"
        fun connect(origin: String? = null): Pair<WebSocket, LinkedBlockingQueue<String>> {
            val events = LinkedBlockingQueue<String>()
            val ready = java.util.concurrent.CountDownLatch(1)
            val request = Request.Builder().url(base).apply { if (origin != null) header("Origin", origin) }.build()
            val socket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { ready.countDown() }
                override fun onMessage(webSocket: WebSocket, text: String) { events.add(text) }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { events.add("closed:$code"); webSocket.close(code, reason) }
            })
            sockets.add(socket); check(ready.await(5, TimeUnit.SECONDS)); return socket to events
        }
        fun await(events: LinkedBlockingQueue<String>, predicate: (String) -> Boolean): String {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < deadline) {
                val event = events.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (predicate(event)) return event
            }
            error("missing expected event")
        }
        try {
            relay.start(port)
            val (_, denied) = connect("http://other.example")
            assertEquals("closed:4003", await(denied) { it.startsWith("closed:") })
            val (host, hostEvents) = connect()
            host.send(JSONObject().put("type", "join").put("id", "teacher-1").put("create", true).toString())
            val room = JSONObject(await(hostEvents) { it.contains("\"joined\"") }).getString("room")
            val (peer, peerEvents) = connect()
            peer.send(JSONObject().put("type", "join").put("id", "student-1").put("room", room).toString())
            val joined = JSONObject(await(peerEvents) { it.contains("\"joined\"") })
            val (resumed, resumedEvents) = connect()
            resumed.send(JSONObject().put("type", "join").put("id", "student-1").put("room", room).put("resume", joined.getString("resume")).toString())
            val resumedJoin = JSONObject(await(resumedEvents) { it.contains("\"joined\"") })
            assertEquals("closed:4001", await(peerEvents) { it.startsWith("closed:") })
            host.send(JSONObject().put("type", "policy").put("kick", "student-1").toString())
            assertEquals("closed:4004", await(resumedEvents) { it.startsWith("closed:") })
            val (again, againEvents) = connect()
            again.send(JSONObject().put("type", "join").put("id", "student-1").put("room", room).put("resume", resumedJoin.getString("resume")).toString())
            assertEquals("closed:4003", await(againEvents) { it.startsWith("closed:") })
        } finally { sockets.forEach { it.cancel() }; relay.stop(); client.dispatcher.executorService.shutdown() }
    }
    @Test fun viewerCannotPublishUntilHostAllowsIt() {
        val port = ServerSocket(0).use { it.localPort }
        val dir = Files.createTempDirectory("mathboard-policy").toFile()
        val relay = EmbeddedCollabServer(dir) { null }
        val client = OkHttpClient()
        val hostFrames = LinkedBlockingQueue<JSONObject>()
        val peerFrames = LinkedBlockingQueue<JSONObject>()
        val sockets = mutableListOf<WebSocket>()
        fun connect(id: String, room: String, frames: LinkedBlockingQueue<JSONObject>): JSONObject {
            val ready = java.util.concurrent.CountDownLatch(1)
            val socket = client.newWebSocket(Request.Builder().url("http://127.0.0.1:$port").build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { ready.countDown() }
                override fun onMessage(webSocket: WebSocket, text: String) { frames.add(JSONObject(text)) }
            })
            sockets.add(socket); check(ready.await(5, TimeUnit.SECONDS))
            socket.send(JSONObject().put("type", "join").put("id", id).put("create", room.isEmpty()).put("room", room).toString())
            return requireNotNull(frames.poll(5, TimeUnit.SECONDS))
        }
        fun awaitType(frames: LinkedBlockingQueue<JSONObject>, type: String): JSONObject {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < until) {
                val item = frames.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (item.optString("type") == type) return item
            }
            error("missing $type")
        }
        try {
            relay.start(port)
            val host = connect("teacher-1", "", hostFrames)
            connect("student-1", host.getString("room"), peerFrames)
            awaitType(peerFrames, "members")
            hostFrames.clear()
            val delta = JSONObject().put("type", "delta_batch").put("body", "ink").toString()
            sockets[1].send(delta)
            Thread.sleep(250)
            assertFalse(hostFrames.any { it.optString("type") == "delta_batch" })
            sockets[0].send(JSONObject().put("type", "policy").put("edit", true).put("follow", true).toString())
            awaitType(peerFrames, "members")
            assertTrue(host.getBoolean("followViewport"))
            val policy = JSONObject().put("type","policy").put("edit",true).put("follow",true)
            sockets[0].send(policy.put("followViewport",false).toString())
            assertFalse(awaitType(peerFrames, "members").getBoolean("followViewport"))
            policy.remove("followViewport")
            sockets[0].send(policy.toString())
            assertTrue(awaitType(peerFrames, "members").getBoolean("followViewport"))
            val view = JSONObject().put("type","viewport_sync").put("body","position").put("host",true)
            sockets[0].send(view.toString())
            val forwarded = awaitType(peerFrames, "viewport_sync")
            assertTrue(forwarded.getBoolean("host"))
            assertEquals("position", forwarded.getString("body"))
            sockets[1].send(view.toString())
            sockets[1].send(JSONObject().put("type","sync_vector").put("body","barrier").toString())
            assertEquals("sync_vector", generateSequence { hostFrames.poll(5, TimeUnit.SECONDS) }
                .first { it.getString("type") != "members" }.getString("type"))
            sockets[1].send("{invalid")
            sockets[1].send("[]")
            sockets[1].send(delta)
            assertEquals("ink", awaitType(hostFrames, "delta_batch").getString("body"))
        } finally { sockets.forEach { it.cancel() }; relay.stop(); client.dispatcher.executorService.shutdown() }
    }
    @Test fun relayPermissionsAndBlobLifecycle() {
        val port = ServerSocket(0).use { it.localPort }
        val dir = Files.createTempDirectory("mathboard-relay").toFile()
        val server = EmbeddedCollabServer(dir) { if (it == "viewer.html") "viewer".toByteArray() else null }
        val client = OkHttpClient()
        val base = "http://127.0.0.1:$port"
        val sockets = mutableListOf<WebSocket>()
        fun request(path: String, ticket: String = "", method: String = "GET", data: ByteArray = byteArrayOf()): Response {
            val builder = Request.Builder().url(base + path).header("Authorization", "Bearer $ticket")
            if (method == "PUT") builder.put(data.toRequestBody()) else if (method == "HEAD") builder.head()
            return client.newCall(builder.build()).execute()
        }
        fun join(id: String, room: String = ""): Pair<WebSocket, JSONObject> {
            val frames = LinkedBlockingQueue<String>()
            val opened = java.util.concurrent.CountDownLatch(1)
            val socket = client.newWebSocket(Request.Builder().url(base).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { opened.countDown() }
                override fun onMessage(webSocket: WebSocket, text: String) { frames.add(text) }
            })
            sockets.add(socket); check(opened.await(5, TimeUnit.SECONDS))
            socket.send(JSONObject().put("type", "join").put("id", id).put("create", room.isEmpty()).put("room", room).toString())
            return socket to JSONObject(requireNotNull(frames.poll(5, TimeUnit.SECONDS)))
        }
        try {
            server.start(port)
            request("/health").use { assertEquals("MathBoard", it.body?.string()) }
            request("/join/123456").use { assertEquals("viewer", it.body?.string()) }
            request("/join/abc").use { assertEquals(404, it.code) }
            val (hostSocket, host) = join("teacher-1")
            val (_, peer) = join("student-1", host.getString("room"))
            assertTrue(host.getBoolean("host")); assertFalse(peer.getBoolean("host"))
            val bytes = "hello".toByteArray()
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val path = "/rooms/${host.getString("room")}/blobs/$hash"
            request(path, peer.getString("ticket"), "PUT", bytes).use { assertEquals(403, it.code) }
            request("/rooms/${host.getString("room")}/blobs/${"a".repeat(64)}", host.getString("ticket"), "PUT", bytes).use { assertEquals(422, it.code) }
            request(path, host.getString("ticket"), "PUT", bytes).use { assertEquals(201, it.code) }
            request(path, host.getString("ticket"), "PUT", bytes).use { assertEquals(201, it.code) }
            request(path, peer.getString("ticket"), "HEAD").use {
                assertEquals(200, it.code)
                assertEquals(5L, it.header("Content-Length")?.toLong())
                assertEquals(0, it.body!!.bytes().size)
            }
            assertEquals(5L, server.allocatedBytes)
            request(path, peer.getString("ticket")).use { assertArrayEquals(bytes, it.body?.bytes()) }
            request(path).use { assertEquals(403, it.code) }
            hostSocket.send(JSONObject().put("type", "policy").put("edit", true).put("follow", true).toString())
            sockets.forEach { it.close(1000, "done") }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4)
            while (server.allocatedBytes > 0 && System.nanoTime() < deadline) {
                server.expireRooms(System.currentTimeMillis() + 1_900_000)
                Thread.sleep(10)
            }
            assertEquals(0L, server.allocatedBytes)
        } finally { sockets.forEach { it.cancel() }; server.stop(); client.dispatcher.executorService.shutdown(); assertFalse(dir.exists()) }
    }
}
