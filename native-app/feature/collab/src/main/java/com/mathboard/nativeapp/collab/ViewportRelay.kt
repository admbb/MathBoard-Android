package com.mathboard.nativeapp.collab

import android.os.SystemClock
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

internal fun MathBoardCanvasView.currentLogicalViewport(pageId: String) = readViewport { z, x, y, w, h ->
    ViewportMath.toLogicalViewport(pageId, w, h, z, x, y)
}

internal fun MathBoardCanvasView.applyLogicalViewport(vp: ViewportSync, animate: Boolean = true) {
    if (referenceTarget().id != vp.page) return
    val (scale, x, y) = ViewportMath.toLocalTransform(vp, width, height) ?: return
    animateViewport(scale, x, y, animate)
}

/** Main-thread only. Viewport traffic bypasses the attachment and document work queue. */
internal class ViewportRelay(
    private val room: CollabSessionController,
    private val scope: CoroutineScope,
    private val board: MathBoardCanvasView,
    private val client: LanCollabClient
) {
    private var latest: ViewportSync? = null
    private var trailing: Job? = null
    private var last = -60L
    private var deadline = 0L

    fun bind(enabled: Boolean) {
        board.onViewportChanged = null
        board.onUserViewportGesture = null
        board.cancelViewportAnimation()
        trailing?.cancel()
        trailing = null
        if (!enabled) {
            latest = null
            room.localViewportFollowing = true
            return
        }
        board.onViewportChanged = {
            if (room.host) changed() else align(false)
        }
        if (!room.host) board.onUserViewportGesture = { room.localViewportFollowing = false }
    }

    private fun changed() {
        if (SystemClock.elapsedRealtime() - last >= 60L) broadcast()
        deadline = SystemClock.elapsedRealtime() + 120L
        if (trailing?.isActive == true) return
        trailing = scope.launch {
            while (true) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L) break
                delay(remaining)
            }
            broadcast()
        }
    }

    fun broadcast(to: String = "") {
        if (!room.running || !room.host || !room.followViewport) return
        val vp = board.currentLogicalViewport(board.referenceTarget().id) ?: return
        if (to.isEmpty()) last = SystemClock.elapsedRealtime()
        client.send("viewport_sync", wire.encodeToString(vp), to)
    }

    fun receive(frame: org.json.JSONObject) {
        if (room.host || !room.followViewport || !frame.optBoolean("host")) return
        val vp = runCatching { wire.decodeFromString<ViewportSync>(client.body(frame)) }.getOrNull() ?: return
        if (!ViewportMath.valid(vp)) return
        latest = vp
        align()
    }

    fun align(animate: Boolean = true) {
        val vp = latest ?: return
        if (room.localViewportFollowing && room.followViewport && !room.host) board.applyLogicalViewport(vp, animate)
    }

    fun resume(select: (String) -> Unit) {
        room.localViewportFollowing = true
        val vp = latest ?: return
        if (room.follow) select(vp.page)
        align()
    }
}
