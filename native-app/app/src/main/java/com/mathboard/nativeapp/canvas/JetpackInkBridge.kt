package com.mathboard.nativeapp.canvas

import androidx.ink.brush.InputToolType
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.*
import com.mathboard.nativeapp.model.*
import java.io.*
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Compact only detached snapshots. UI, OCR, PDF and collaboration always see points.
 * Ink quantizes input coordinates. A compressed float stream also makes migration
 * lossless and lets StartupRecovery open pages even when the native loader fails. */
internal object JetpackInkBridge : com.mathboard.nativeapp.model.InkPageCodec {
    fun batch(ink: InkStroke): MutableStrokeInputBatch? {
        val batch = MutableStrokeInputBatch()
        val path = if (ink.tool.isGeometry) ink.outlines().first() else ink.points
        val origin = path.firstOrNull()?.eventTimeMs ?: -1L
        var elapsed = -1L
        for (i in path.indices) {
            val p = path[i]
            if (!p.x.isFinite() || !p.y.isFinite()) return null
            elapsed = if (origin >= 0 && p.eventTimeMs >= origin) maxOf(elapsed + 1, p.eventTimeMs - origin) else maxOf(elapsed + 1, i * 4L)
            batch.add(InputToolType.STYLUS, p.x, p.y, elapsed,
                pressure = p.pressure.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: .5f, tiltRadians = p.tilt.takeIf { it.isFinite() }?.coerceIn(0f, 1.5707963f) ?: 0f,
                orientationRadians = 0f)
        }
        return batch
    }

    fun extractStrokePoints(inputs: StrokeInputBatch): MutableList<StrokePoint> {
        val input = StrokeInput()
        require(inputs.size in 1..1_000_000)
        return MutableList(inputs.size) { i ->
            inputs.populate(i, input)
            StrokePoint(input.x, input.y, if (input.hasPressure) input.pressure else .5f,
                if (input.hasTilt) input.tiltRadians else 0f).apply { eventTimeMs = input.elapsedTimeMillis }
        }
    }

    internal fun backup(points: List<StrokePoint>): String {
        val out = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(out)).use { stream ->
            stream.writeInt(points.size)
            for (p in points) {
                stream.writeFloat(p.x)
                stream.writeFloat(p.y)
                stream.writeFloat(p.pressure)
                stream.writeFloat(p.tilt)
            }
        }
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    private fun recover(data: String): MutableList<StrokePoint> {
        val bytes = Base64.getDecoder().decode(data)
        return DataInputStream(GZIPInputStream(bytes.inputStream())).use { stream ->
            val count = stream.readInt()
            require(count in 1..1_000_000)
            MutableList(count) {
                StrokePoint(stream.readFloat(), stream.readFloat(), stream.readFloat(), stream.readFloat())
            }.also { require(stream.read() == -1) }
        }
    }

    override fun compact(page: NotePage): NotePage {
        if (!JetpackInkBrushMapper.enabled) return page
        return page.copy(strokes = page.strokes.mapTo(mutableListOf()) { s ->
            if (!s.tool.isHandwriting || s.points.size !in 1..1_000_000) return@mapTo s
            try {
                val inputs = JetpackInkMeshCache.existing(s)?.inputs ?: batch(s) ?: return@mapTo s
                s.copy(inkFormatVersion = 2, points = mutableListOf(),
                    inkInputsB64 = Base64.getEncoder().encodeToString(inputs.encode()),
                    inkRecoveryB64 = backup(s.points))
            } catch (_: RuntimeException) { s }
            catch (_: LinkageError) { s }
        })
    }

    fun expand(s: InkStroke): InkStroke {
        if (s.points.isNotEmpty() || s.inkFormatVersion < 2 ||
            (s.inkInputsB64.isEmpty() && s.inkRecoveryB64.isEmpty())) return s
        val recovery = if (s.inkRecoveryB64.isNotEmpty()) recover(s.inkRecoveryB64) else null
        val inputs = if (s.inkInputsB64.isEmpty() || (!JetpackInkBrushMapper.enabled && recovery != null)) null
            else try { StrokeInputBatch.decode(Base64.getDecoder().decode(s.inkInputsB64)) }
            catch (e: RuntimeException) { if (recovery == null) throw e else null }
            catch (e: LinkageError) { if (recovery == null) throw IOException("Ink unavailable", e) else null }
        if (inputs != null && recovery != null && inputs.size == recovery.size) {
            val input = StrokeInput()
            recovery.forEachIndexed { index, p ->
                inputs.populate(index, input)
                p.eventTimeMs = input.elapsedTimeMillis
            }
        }
        val restored = s.copy(points = recovery ?: extractStrokePoints(requireNotNull(inputs)),
            inkInputsB64 = "", inkRecoveryB64 = "", inkFormatVersion = if (s.hasCustomMesh) 2 else 1)
        if (inputs != null && !s.hasCustomMesh && JetpackInkBrushMapper.enabled && inputs.size in 1..96000) {
            try {
                JetpackInkMeshCache.putFinished(restored, Stroke(JetpackInkBrushMapper.brush(restored), inputs))
            } catch (_: RuntimeException) { /* rebuild from exact samples when drawn */ }
            catch (_: LinkageError) { JetpackInkBrushMapper.enabled = false }
        }
        return restored
    }

    override fun expand(page: NotePage): NotePage =
        if (page.strokes.none { it.points.isEmpty() && it.inkFormatVersion >= 2 }) page
        else page.copy(strokes = page.strokes.mapTo(mutableListOf()) { expand(it) })
}
