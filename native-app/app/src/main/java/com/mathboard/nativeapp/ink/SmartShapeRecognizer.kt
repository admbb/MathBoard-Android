package com.mathboard.nativeapp.ink

import com.mathboard.nativeapp.model.StrokePoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-bloat, sub-millisecond on-device geometric shape recognizer for Hold-to-Snap.
 * Recognizes freehand strokes into crisp vector Straight Lines, Circles, Ellipses,
 * Triangles, and Rectangles/Squares.
 */
object SmartShapeRecognizer {

    data class RecognizedShape(
        val kind: String,
        val points: MutableList<StrokePoint>
    )

    fun recognize(raw: List<StrokePoint>): RecognizedShape? {
        if (raw.size < 6) return null
        val first = raw.first()
        val last = raw.last()

        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var pathLen = 0.0
        for (i in raw.indices) {
            val p = raw[i]
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
            if (i > 0) {
                pathLen += hypot((p.x - raw[i - 1].x).toDouble(), (p.y - raw[i - 1].y).toDouble())
            }
        }

        val w = maxX - minX
        val h = maxY - minY
        val diag = hypot(w.toDouble(), h.toDouble())
        if (diag < 32.0 || pathLen < 36.0) return null

        val chord = hypot((last.x - first.x).toDouble(), (last.y - first.y).toDouble())

        // 1. Straight line check (open stroke, low perpendicular deviation)
        if (chord > diag * 0.72 && pathLen / max(1.0, chord) < 1.12) {
            val maxDev = maxPerpendicularDistance(raw, first, last)
            if (maxDev / max(1.0, chord) < 0.075) {
                var endX = last.x
                var endY = last.y
                val angleDeg = Math.toDegrees(atan2((last.y - first.y).toDouble(), (last.x - first.x).toDouble()))
                val normDeg = ((angleDeg % 180.0) + 180.0) % 180.0
                if (normDeg < 6.0 || normDeg > 174.0) endY = first.y
                else if (abs(normDeg - 90.0) < 6.0) endX = first.x
                return RecognizedShape(
                    kind = "直线",
                    points = mutableListOf(
                        StrokePoint(first.x, first.y, 0.55f, 0f),
                        StrokePoint(endX, endY, 0.55f, 0f)
                    )
                )
            }
        }

        // 2. Closed-loop shapes (Circle, Ellipse, Triangle, Rectangle)
        val isClosed = chord <= max(46.0, diag * 0.32) && pathLen >= diag * 1.9
        if (!isClosed) return null

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = max(12f, w * 0.5f)
        val ry = max(12f, h * 0.5f)

        // Check normalized ellipse radial fit error
        var radErrSum = 0.0
        for (p in raw) {
            val nx = (p.x - cx) / rx
            val ny = (p.y - cy) / ry
            val r = hypot(nx.toDouble(), ny.toDouble())
            radErrSum += abs(r - 1.0)
        }
        val meanEllipseErr = radErrSum / raw.size

        // Polygon simplification via Ramer-Douglas-Peucker
        val simplified = simplifyClosedPolygon(raw, (diag * 0.055).toFloat())

        // Triangle: 3 distinct corners & clearly not a smooth circle
        if (simplified.size == 3 && meanEllipseErr > 0.105) {
            val pts = mutableListOf<StrokePoint>()
            for (v in simplified) pts.add(StrokePoint(v.x, v.y, 0.55f, 0f))
            pts.add(StrokePoint(simplified[0].x, simplified[0].y, 0.55f, 0f))
            return RecognizedShape("三角形", pts)
        }

        // Rectangle / Square: 4 corners with near-orthogonal edges
        if (simplified.size == 4 && meanEllipseErr > 0.085) {
            val orthogonal = areAnglesNearRight(simplified)
            if (orthogonal) {
                val aspect = w / max(1f, h)
                val snapped = if (aspect in 0.85f..1.18f) {
                    val side = (w + h) * 0.5f
                    val half = side * 0.5f
                    mutableListOf(
                        StrokePoint(cx - half, cy - half, 0.55f, 0f),
                        StrokePoint(cx + half, cy - half, 0.55f, 0f),
                        StrokePoint(cx + half, cy + half, 0.55f, 0f),
                        StrokePoint(cx - half, cy + half, 0.55f, 0f),
                        StrokePoint(cx - half, cy - half, 0.55f, 0f)
                    )
                } else {
                    mutableListOf(
                        StrokePoint(minX, minY, 0.55f, 0f),
                        StrokePoint(maxX, minY, 0.55f, 0f),
                        StrokePoint(maxX, maxY, 0.55f, 0f),
                        StrokePoint(minX, maxY, 0.55f, 0f),
                        StrokePoint(minX, minY, 0.55f, 0f)
                    )
                }
                return RecognizedShape(if (aspect in 0.85f..1.18f) "正方形" else "矩形", snapped)
            }
        }

        // Circle / Ellipse
        if (meanEllipseErr <= 0.18) {
            val aspect = w / max(1f, h)
            val isCircle = aspect in 0.80f..1.25f
            val finalRx = if (isCircle) (rx + ry) * 0.5f else rx
            val finalRy = if (isCircle) finalRx else ry
            val segments = 64
            val pts = MutableList(segments + 1) { i ->
                val theta = (2.0 * PI * i) / segments
                StrokePoint(
                    cx + (finalRx * cos(theta)).toFloat(),
                    cy + (finalRy * sin(theta)).toFloat(),
                    0.55f,
                    0f
                )
            }
            return RecognizedShape(if (isCircle) "圆形" else "椭圆", pts)
        }

        return null
    }

    private fun maxPerpendicularDistance(pts: List<StrokePoint>, a: StrokePoint, b: StrokePoint): Double {
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val len = hypot(dx, dy)
        if (len < 1e-6) return 0.0
        var best = 0.0
        for (p in pts) {
            val num = abs(dy * p.x - dx * p.y + b.x.toDouble() * a.y - b.y.toDouble() * a.x)
            best = max(best, num / len)
        }
        return best
    }

    private fun simplifyClosedPolygon(pts: List<StrokePoint>, epsilon: Float): List<StrokePoint> {
        val rdp = rdp(pts, epsilon.toDouble())
        val cleaned = rdp.toMutableList()
        if (cleaned.size >= 2) {
            val d = hypot((cleaned.first().x - cleaned.last().x).toDouble(), (cleaned.first().y - cleaned.last().y).toDouble())
            if (d < epsilon * 1.8) cleaned.removeAt(cleaned.lastIndex)
        }
        // Merge vertices that are nearly collinear (interior angle > 152 deg)
        var changed = true
        while (changed && cleaned.size > 3) {
            changed = false
            for (i in cleaned.indices) {
                val prev = cleaned[(i - 1 + cleaned.size) % cleaned.size]
                val curr = cleaned[i]
                val next = cleaned[(i + 1) % cleaned.size]
                val angle = cornerAngleDeg(prev, curr, next)
                if (angle > 152.0 || angle < 18.0) {
                    cleaned.removeAt(i)
                    changed = true
                    break
                }
            }
        }
        return cleaned
    }

    private fun rdp(pts: List<StrokePoint>, eps: Double): List<StrokePoint> {
        if (pts.size <= 2) return pts
        var maxDist = 0.0
        var index = 0
        val a = pts.first()
        val b = pts.last()
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val len = hypot(dx, dy)
        for (i in 1 until pts.lastIndex) {
            val d = if (len < 1e-6) {
                hypot((pts[i].x - a.x).toDouble(), (pts[i].y - a.y).toDouble())
            } else {
                abs(dy * pts[i].x - dx * pts[i].y + b.x.toDouble() * a.y - b.y.toDouble() * a.x) / len
            }
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > eps) {
            val left = rdp(pts.subList(0, index + 1), eps)
            val right = rdp(pts.subList(index, pts.size), eps)
            left.dropLast(1) + right
        } else {
            listOf(a, b)
        }
    }

    private fun cornerAngleDeg(a: StrokePoint, b: StrokePoint, c: StrokePoint): Double {
        val v1x = (a.x - b.x).toDouble()
        val v1y = (a.y - b.y).toDouble()
        val v2x = (c.x - b.x).toDouble()
        val v2y = (c.y - b.y).toDouble()
        val n1 = sqrt(v1x * v1x + v1y * v1y)
        val n2 = sqrt(v2x * v2x + v2y * v2y)
        if (n1 < 1e-4 || n2 < 1e-4) return 180.0
        val cosVal = ((v1x * v2x + v1y * v2y) / (n1 * n2)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(kotlin.math.acos(cosVal))
    }

    private fun areAnglesNearRight(verts: List<StrokePoint>): Boolean {
        if (verts.size != 4) return false
        var good = 0
        for (i in 0 until 4) {
            val a = verts[(i + 3) % 4]
            val b = verts[i]
            val c = verts[(i + 1) % 4]
            val ang = cornerAngleDeg(a, b, c)
            if (ang in 62.0..118.0) good++
        }
        return good >= 3
    }
}
