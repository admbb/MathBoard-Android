package com.mathboard.nativeapp.canvas

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.StrokePoint

internal class LaserOverlay(private val board: MathBoardCanvasView) {
    private var laserDown = false
    private data class LaserSample(val x: Float, val y: Float, val timeMs: Long, val breakBefore: Boolean)
    private val laserTrail = ArrayDeque<LaserSample>()
    private val laserHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val laserCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val laserDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    fun handleLaserTouch(event: MotionEvent) {
        val now = android.os.SystemClock.uptimeMillis()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                board.hoverVisible = false
                val wp = board.viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
                laserDown = true
                if (board.laserMode == LaserMode.DOT) laserTrail.clear()
                laserTrail.addLast(LaserSample(wp.x, wp.y, now, breakBefore = true))
                board.invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (board.laserMode == LaserMode.DOT) laserTrail.clear()
                else for (h in 0 until event.historySize) {
                    val hp = board.viewport.screenToWorld(event.getHistoricalX(0, h), event.getHistoricalY(0, h), 0.5f, 0f)
                    laserTrail.addLast(LaserSample(hp.x, hp.y, now, breakBefore = false))
                }
                val wp = board.viewport.screenToWorld(event.x, event.y, 0.5f, 0f)
                laserTrail.addLast(LaserSample(wp.x, wp.y, now, breakBefore = false))
                while (laserTrail.size > 360) laserTrail.removeFirst()
                board.invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                laserDown = false
                if (board.laserMode == LaserMode.DOT) laserTrail.clear()
                board.invalidate()
            }
        }
    }

    fun renderLaserTrail(canvas: Canvas) {
        if (laserTrail.isEmpty()) return
        val now = android.os.SystemClock.uptimeMillis()
        val maxAge = board.laserDurationMs.coerceIn(400, 3500).toFloat()
        while (laserTrail.size > (if (laserDown) 1 else 0) && now - laserTrail.first().timeMs > maxAge) {
            laserTrail.removeFirst()
        }
        if (laserTrail.isEmpty()) return

        val baseR = Color.red(board.laserColor)
        val baseG = Color.green(board.laserColor)
        val baseB = Color.blue(board.laserColor)
        val beamW = board.laserRadius * 0.44f / board.zoom

        if (board.laserMode == LaserMode.TRAIL && laserTrail.size >= 2) {
            val list = laserTrail
            for (i in 1 until list.size) {
                val p0 = list[i - 1]
                val p1 = list[i]
                if (p1.breakBefore) continue
                val life = (1f - (now - p1.timeMs) / maxAge).coerceIn(0f, 1f)
                if (life <= 0.02f) continue

                laserHaloPaint.color = Color.argb((life * 92).toInt(), baseR, baseG, baseB)
                laserHaloPaint.strokeWidth = beamW * (2.6f * life + 0.6f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserHaloPaint)

                laserCorePaint.color = Color.argb((life * 225).toInt(), baseR, baseG, baseB)
                laserCorePaint.strokeWidth = beamW * (1.1f * life + 0.35f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserCorePaint)

                laserCorePaint.color = Color.argb((life * 245).toInt(), 255, 255, 255)
                laserCorePaint.strokeWidth = beamW * (0.42f * life + 0.15f)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, laserCorePaint)
            }
        }

        // Bright glowing laser tip dot at the newest point
        val tip = laserTrail.last()
        val tipLife = if (laserDown) 1f else (1f - (now - tip.timeMs) / maxAge).coerceIn(0f, 1f)
        if (tipLife > 0.02f) {
            val dotR = board.laserRadius * (if (board.laserMode == LaserMode.DOT) 1f else 0.7f) / board.zoom
            laserDotPaint.color = Color.argb((tipLife * 75).toInt(), baseR, baseG, baseB)
            canvas.drawCircle(tip.x, tip.y, dotR * 1.9f, laserDotPaint)
            laserDotPaint.color = Color.argb((tipLife * 215).toInt(), baseR, baseG, baseB)
            canvas.drawCircle(tip.x, tip.y, dotR, laserDotPaint)
            laserDotPaint.color = Color.argb((tipLife * 255).toInt(), 255, 255, 255)
            canvas.drawCircle(tip.x, tip.y, dotR * 0.45f, laserDotPaint)
        }
        if (!laserDown || (board.laserMode == LaserMode.TRAIL && laserTrail.size > 1)) board.postInvalidateOnAnimation()
    }

    fun tip() = laserTrail.lastOrNull()?.let { StrokePoint(it.x, it.y) }

    fun clear() {
        laserTrail.clear()
        laserDown = false
    }
}
