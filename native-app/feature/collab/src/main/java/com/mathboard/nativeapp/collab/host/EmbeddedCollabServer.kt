package com.mathboard.nativeapp.collab.host

import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Local relay. Room metadata is ephemeral; blobs live only in its private cache directory. */
class EmbeddedCollabServer(private val blobs: File, private val asset: (String) -> ByteArray?) {
    private data class Member(val id: String, val name: String, val host: Boolean, val ticket: String,
        val resume: String, val socket: DefaultWebSocketServerSession) {
        val queue = Channel<String>(Channel.UNLIMITED)
        val pendingBytes = AtomicLong()
    }
    private class Room(val secret: String, val encrypted: Boolean) {
        val members = ConcurrentHashMap<String, Member>()
        var blobBytes = 0L // guarded by blobLock
        val banned = ConcurrentHashMap.newKeySet<String>()
        @Volatile var edit = false
        @Volatile var follow = true
        @Volatile var followViewport = true
        @Volatile var lastEmpty = System.currentTimeMillis()
    }
    private val random = SecureRandom()
    private val rooms = ConcurrentHashMap<String, Room>()
    // Includes in-flight uploads. Unique commits retain their reservation.
    private val allocated = AtomicLong()
    val allocatedBytes get() = allocated.get()
    private val blobLock = Any()
    private var server: ApplicationEngine? = null
    private var cleanup: java.util.concurrent.ScheduledExecutorService? = null
    private fun token(): String = ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(it) }
    private fun file(room: String, hash: String) = File(File(blobs, room), hash)
    private fun send(member: Member, data: JSONObject, volatile: Boolean = false) {
        val text = data.toString()
        val size = text.toByteArray(Charsets.UTF_8).size.toLong()
        if (volatile && member.pendingBytes.get() >= 131072) return
        val pending = member.pendingBytes.addAndGet(size)
        if (pending > 12L * 1024 * 1024) {
            member.pendingBytes.addAndGet(-size)
            member.socket.launch { member.socket.close(CloseReason(1013, "slow client")) }
        } else if (member.queue.trySend(text).isFailure) member.pendingBytes.addAndGet(-size)
    }
    private suspend fun members(room: Room) {
        val list = JSONArray()
        room.members.values.forEach { list.put(JSONObject().put("id", it.id).put("name", it.name)
            .put("role", if (it.host) "HOST" else if (room.edit) "EDITOR" else "VIEWER")) }
        val message = JSONObject().put("type", "members").put("list", list).put("edit", room.edit).put("follow", room.follow).put("followViewport", room.followViewport)
        room.members.values.forEach { send(it, message) }
    }
    fun start(port: Int) {
        check(server == null)
        blobs.mkdirs()
        allocated.set(blobs.walkTopDown().filter { it.isFile }.sumOf { it.length() })
        val engine = embeddedServer(CIO, host = "0.0.0.0", port = port) {
            install(WebSockets) { pingPeriodMillis = 30_000; timeoutMillis = 30_000; maxFrameSize = 2L * 1024 * 1024; masking = false }
            intercept(ApplicationCallPipeline.Plugins) {
                call.response.header("Cache-Control", "no-store")
                call.response.header("X-Content-Type-Options", "nosniff")
                call.response.header("Referrer-Policy", "no-referrer")
            }
            routing {
                get("/health") { call.respondText("MathBoard") }
                get("/favicon.ico") { call.respond(HttpStatusCode.NoContent) }
                get("/join/{code}") {
                    val code = call.parameters["code"].orEmpty()
                    val bytes = if (code.matches(Regex("[0-9]{6}"))) asset("viewer.html") else null
                    if (bytes == null) call.respond(HttpStatusCode.NotFound) else call.respondBytes(bytes, ContentType.Text.Html.withCharset(Charsets.UTF_8))
                }
                get("/{group}/{name}") {
                    val group = call.parameters["group"].orEmpty(); val name = call.parameters["name"].orEmpty()
                    val bytes = if (group in setOf("ciphers", "hashes") && name.matches(Regex("[a-z0-9_]+\\.js"))) asset("$group/$name") else null
                    if (bytes == null) call.respond(HttpStatusCode.NotFound) else {
                        val js = bytes.toString(Charsets.UTF_8).replace("'@noble/hashes/crypto'", "'./crypto.js'")
                        call.respondText(js, ContentType.parse("text/javascript"))
                    }
                }
                route("/rooms/{code}/blobs/{hash}") {
                    handle {
                        val code = call.parameters["code"].orEmpty(); val hash = call.parameters["hash"].orEmpty()
                        val room = rooms[code]
                        val member = room?.members?.values?.firstOrNull { call.request.headers["Authorization"] == "Bearer ${it.ticket}" }
                        if (!code.matches(Regex("[0-9]{6}")) || !hash.matches(Regex("[a-f0-9]{64}")) || member == null) {
                            call.respond(HttpStatusCode.Forbidden); return@handle
                        }
                        val f = file(code, hash)
                        if (call.request.httpMethod == HttpMethod.Get || call.request.httpMethod == HttpMethod.Head) {
                            if (!f.isFile) call.respond(HttpStatusCode.NotFound) else {
                                if (call.request.httpMethod == HttpMethod.Head) call.respond(object : OutgoingContent.NoContent() {
                                    override val status = HttpStatusCode.OK
                                    override val contentType = ContentType.Application.OctetStream
                                    override val contentLength = f.length()
                                })
                                else call.respondFile(f)
                            }; return@handle
                        }
                        if (call.request.httpMethod != HttpMethod.Put || !(member.host || room.edit)) { call.respond(HttpStatusCode.Forbidden); return@handle }
                        val size = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: 0
                        val admitted = synchronized(blobLock) {
                            if (size <= 0 || size > 40L * 1024 * 1024 || allocated.get() + size > 512L * 1024 * 1024) false
                            else { allocated.addAndGet(size); true }
                        }
                        if (!admitted) { call.respond(HttpStatusCode.PayloadTooLarge); return@handle }
                        var committed = false
                        val temp = File(blobs, "upload-${token()}")
                        try {
                            val input = call.receiveChannel(); val digest = MessageDigest.getInstance("SHA-256"); var total = 0L
                            temp.outputStream().use { out ->
                                val buffer = ByteArray(65536)
                                while (!input.isClosedForRead) {
                                    val n = input.readAvailable(buffer, 0, buffer.size); if (n <= 0) break
                                    total += n; check(total <= size); digest.update(buffer, 0, n); out.write(buffer, 0, n)
                                }
                            }
                            val actual = digest.digest().joinToString("") { "%02x".format(it) }
                            if (total != size || actual != hash) call.respond(HttpStatusCode.UnprocessableEntity)
                            else {
                                val result = synchronized(blobLock) {
                                    if (rooms[code] !== room || room.members[member.id] !== member ||
                                        !(member.host || room.edit)) HttpStatusCode.Forbidden
                                    else {
                                        if (!f.exists()) {
                                            f.parentFile?.mkdirs()
                                            check(temp.renameTo(f))
                                            room.blobBytes += size
                                            committed = true
                                        }
                                        HttpStatusCode.Created
                                    }
                                }
                                call.respond(result)
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { call.respond(HttpStatusCode.BadRequest) }
                        finally {
                            if (!committed) {
                                temp.delete()
                                allocated.addAndGet(-size)
                            }
                        }
                    }
                }
                webSocket("/") { handleSocket(this) }
            }
        }
        try {
            engine.start(wait = false)
            server = engine
        } catch (error: Throwable) {
            runCatching { engine.stop(0, 1000) }
            throw error
        }
        cleanup = java.util.concurrent.Executors.newSingleThreadScheduledExecutor().also { timer ->
            timer.scheduleAtFixedRate({
                expireRooms(System.currentTimeMillis())
            }, 30, 30, java.util.concurrent.TimeUnit.SECONDS)
        }
    }
    internal fun expireRooms(now: Long) {
        val expired = mutableListOf<Pair<File, Long>>()
        synchronized(rooms) {
            rooms.entries.removeIf { (code, room) ->
                if (room.members.isNotEmpty() || now - room.lastEmpty <= 1_800_000) false
                else synchronized(blobLock) {
                    val dir = File(blobs, code)
                    val trash = File(blobs, "expired-" + token())
                    if (dir.exists() && !dir.renameTo(trash)) false
                    else {
                        expired.add(trash to room.blobBytes)
                        true
                    }
                }
            }
        }
        for ((dir, bytes) in expired) {
            if (dir.deleteRecursively()) allocated.addAndGet(-bytes)
        }
    }

    private suspend fun handleSocket(socket: DefaultWebSocketServerSession) {
        val host = socket.call.request.headers[HttpHeaders.Host]
        val origin = socket.call.request.headers[HttpHeaders.Origin]
        if (origin != null && origin != "http://$host") { socket.close(CloseReason(4003, "join denied")); return }
        var room: Room? = null; var member: Member? = null
        try {
            val first = withTimeoutOrNull(8000) { socket.incoming.receive() as? Frame.Text }
            if (first == null) { socket.close(CloseReason(4003, "join denied")); return }
            val f = JSONObject(first.readText()); val id = f.optString("id")
            require(f.optString("type") == "join" && id.matches(Regex("[-a-zA-Z0-9]{8,64}")))
            val create = f.optBoolean("create"); var code = f.optString("room")
            synchronized(rooms) {
                if (create) {
                    check(rooms.size < 128)
                    do { code = (100000 + random.nextInt(900000)).toString() } while (rooms.containsKey(code))
                    rooms[code] = Room(token(), f.optBoolean("encrypted"))
                }
                room = rooms[code]
            }
            val r = requireNotNull(room)
            val isHost = create || f.optString("secret").let { it.isNotEmpty() && it == r.secret }
            require(f.optString("secret").isEmpty() || isHost)
            val m = Member(id, f.optString("name", "同学").take(20), isHost, token(), token(), socket)
            val old = synchronized(rooms) {
                require(rooms[code] === r && id !in r.banned && r.members.size < 40 && r.encrypted == f.optBoolean("encrypted"))
                val existing = r.members[id]; require(existing == null || existing.resume == f.optString("resume"))
                member = m; r.members[id] = m; existing
            }
            old?.socket?.close(CloseReason(4001, "replaced"))
            val sender = socket.launch {
                for (text in m.queue) {
                    try { socket.send(Frame.Text(text)) }
                    finally { m.pendingBytes.addAndGet(-text.toByteArray(Charsets.UTF_8).size.toLong()) }
                }
            }
            val joined = JSONObject().put("type", "joined").put("room", code).put("resume", m.resume).put("ticket", m.ticket)
                .put("host", isHost).put("edit", r.edit).put("follow", r.follow).put("followViewport", r.followViewport)
            if (isHost) joined.put("secret", r.secret)
            send(m, joined); members(r)
            for (frame in socket.incoming) {
                if (frame !is Frame.Text || r.members[id] !== m) continue
                val raw = frame.readText()
                val msg = try { JSONObject(raw) } catch (_: org.json.JSONException) { continue }
                val type = msg.optString("type")
                if (type == "policy" && m.host) {
                    r.edit = msg.optBoolean("edit"); r.follow = msg.optBoolean("follow", r.follow)
                    r.followViewport = msg.optBoolean("followViewport", r.follow)
                    val victim = synchronized(rooms) {
                        r.members[msg.optString("kick")]?.takeIf { !it.host }?.also {
                            r.banned.add(it.id); r.members.remove(it.id, it)
                        }
                    }
                    victim?.socket?.close(CloseReason(4004, "removed"))
                    members(r); continue
                }
                val volatile = type in setOf("presence", "live_stroke", "viewport_sync")
                val allowed = when (type) {
                    "room_meta", "page_sync", "preview", "viewport_sync" -> m.host
                    "sync_vector" -> true
                    "delta_batch", "presence", "live_stroke" -> m.host || r.edit
                    else -> false
                }
                if (!allowed || (volatile && raw.toByteArray().size > 65536)) continue
                val forwarded = JSONObject().put("type", type).put("from", id).put("name", m.name).put("host", m.host).put("body", msg.opt("body"))
                val to = msg.optString("to")
                r.members.values.filter { it !== m && (to.isEmpty() || it.id == to) }.forEach { send(it, forwarded, volatile) }
            }
            m.queue.close(); sender.cancel()
        } catch (_: Exception) { runCatching { socket.close(CloseReason(4003, "join denied")) } }
        finally {
            val r = room; val m = member
            m?.queue?.close()
            if (r != null && m != null) {
                val removed = synchronized(rooms) {
                    r.members.remove(m.id, m).also { if (it && r.members.isEmpty()) r.lastEmpty = System.currentTimeMillis() }
                }
                if (removed) members(r)
            }
        }
    }
    fun stop() {
        cleanup?.shutdownNow()
        cleanup = null
        try { server?.stop(500, 2000) }
        finally {
            server = null
            rooms.clear()
            blobs.deleteRecursively()
            allocated.set(0)
        }
    }
}
