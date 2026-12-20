package com.mathboard.nativeapp.canvas

import android.graphics.*
import kotlinx.coroutines.*
import androidx.ink.geometry.ImmutableAffineTransform
import androidx.ink.geometry.PartitionedMesh
import androidx.ink.storage.decode
import java.util.Base64
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.*
import com.mathboard.nativeapp.model.*

/** Native meshes are disposable. Never serialize a native handle or trust an ID alone
 * after a lasso transform, undo or remote edit. */
// The wet-layer handoff also needs a bounded signature while its mesh is pending.
fun strokeSignature(ink: InkStroke): Int = JetpackInkMeshCache.fastSignature(ink).hashCode()

object JetpackInkMeshCache {
    var enabled: Boolean
        get() = JetpackInkBrushMapper.enabled
        set(value) { JetpackInkBrushMapper.enabled = value }

    fun fastSignature(ink: InkStroke): Long = with(ink) {
        var hash = version
        fun add(value: Int) { hash = (hash xor value.toLong()) * 1099511628211L }
        fun sample(p: StrokePoint) {
            add(p.x.toRawBits()); add(p.y.toRawBits()); add(p.pressure.toRawBits())
            add(p.tilt.toRawBits()); add(p.eventTimeMs.hashCode())
        }
        add(versionNonce); add(tool.ordinal); add(nibStyle.ordinal)
        add(color); add(alpha); add(width.toRawBits())
        add(dashed.hashCode()); add(filled.hashCode()); add(doubleArrow.hashCode())
        add(meshX.toRawBits()); add(meshY.toRawBits()); add(meshWidth.toRawBits())
        add(inkMeshB64.length); add(System.identityHashCode(inkMeshB64))
        add(points.size)
        if (points.isNotEmpty()) {
            sample(points.first()); sample(points[points.size / 2]); sample(points.last())
        }
        hash
    }

    val budgetKb = (Runtime.getRuntime().maxMemory() / 1024L / 10L)
        .coerceIn(16_384L, 48_000L).toInt()

    fun estimateKb(inputs: Int, encodedLength: Int): Int =
        (maxOf(4L, inputs * 64L / 1024) + encodedLength * 3L / 4 / 1024 * 2).toInt()

    private val fallback by lazy { InkMeshStore() }
    private val local = ThreadLocal<InkMeshStore>()
    private val active get() = local.get() ?: fallback
    private val cache get() = active.cache
    private val epoch get() = active.epoch

    internal inline fun <T> scoped(store: InkMeshStore, block: () -> T): T {
        val previous = local.get()
        local.set(store)
        return try { block() } finally {
            if (previous == null) local.remove() else local.set(previous)
        }
    }

    private val prefetchScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)) }
    private val recordingMiss = ThreadLocal<() -> Unit>()
    private val renderer = ThreadLocal.withInitial { CanvasStrokeRenderer.create(JetpackInkTextureStore) }
    private val identity by lazy { Matrix() }
    private val multiply by lazy { Paint().apply { blendMode = BlendMode.MULTIPLY } }

    fun clear() = active.clear()
    fun evict(id: String) = active.evict(id)

    private fun store(ink: InkStroke, signature: Long, mesh: Stroke, expectedEpoch: Long) {
        val kb = estimateKb(mesh.inputs.size, ink.inkMeshB64.length)
        if (kb > budgetKb / 8) return
        synchronized(active) {
            if (!active.closed && epoch == expectedEpoch) cache.put(ink.id, InkMeshStore.Entry(signature, mesh, kb))
        }
    }

    fun putFinished(ink: InkStroke, mesh: Stroke) = store(ink, fastSignature(ink), mesh, epoch)

    fun existing(ink: InkStroke): Stroke? =
        cache.get(ink.id)?.takeIf { it.signature == fastSignature(ink) }?.mesh

    fun toInkStroke(template: InkStroke, mesh: Stroke): InkStroke {
        return template.copy(points = JetpackInkBridge.extractStrokePoints(mesh.inputs))
    }

    fun getOrBuild(ink: InkStroke): Stroke? {
        if (!JetpackInkBrushMapper.canRender(ink) || ink.points.isEmpty() || !ink.width.isFinite() || ink.width <= 0f) return null
        // Unscoped exports must not reuse a mesh from another document.
        val scoped = local.get() != null
        val generation = epoch
        val signature = fastSignature(ink)
        if (scoped) cache.get(ink.id)?.let { if (it.signature == signature) return it.mesh }
        val batch = JetpackInkBridge.batch(ink) ?: return null
        val brush = JetpackInkBrushMapper.brush(ink)
        val mesh = if (!ink.hasCustomMesh) Stroke(brush, batch) else {
            require(ink.inkMeshB64.length <= 8_388_608)
            val shape = PartitionedMesh.decode(Base64.getDecoder().decode(ink.inkMeshB64))
            require(shape.getRenderGroupCount() == 1)
            Stroke(brush, batch, shape)
        }
        if (scoped) store(ink, signature, mesh, generation)
        return mesh
    }

    // Called on the UI thread. Only copy the containers of committed points:
    // coordinates are immutable and event times are assigned before publication.
    // Each pane owns its own Job, so the other pane cannot cancel its visible page.
    fun prefetchPages(pages: List<NotePage>, onPageReady: (String) -> Unit): Job? {
        if (!enabled) return null
        val work = pages.map { page ->
            val missing = ArrayList<InkStroke>()
            for (ink in page.strokes) {
                if (ink.isDeleted || ink.points.isEmpty() || !JetpackInkBrushMapper.canRender(ink)) continue
                if (existing(ink) == null) missing.add(ink.copy(points = ink.points.toMutableList()))
            }
            page.id to missing
        }
        if (work.all { it.second.isEmpty() }) return null
        val owner = active
        val startEpoch = owner.epoch
        return prefetchScope.launch(local.asContextElement(owner)) {
            for ((id, strokes) in work) {
                var built = false
                for (ink in strokes) {
                    ensureActive()
                    if (!enabled || owner.closed || owner.epoch != startEpoch) return@launch
                    try {
                        if (getOrBuild(ink) != null && existing(ink) != null) built = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: RuntimeException) {
                        // An invalid imported mesh must not prevent the rest of the page loading.
                    } catch (e: LinkageError) {
                        disable(e)
                        return@launch
                    }
                }
                if (built) withContext(Dispatchers.Main.immediate) { onPageReady(id) }
                yield()
            }
        }
    }

    // Limit cache-only drawing to display-list recording. Exports and geometry
    // operations still require complete synchronous meshes.
    fun record(onMiss: () -> Unit, block: () -> Unit) {
        recordingMiss.set(onMiss)
        try { block() } finally { recordingMiss.remove() }
    }

    fun drawCachedOnly(canvas: Canvas, ink: InkStroke): Boolean {
        val mesh = existing(ink) ?: return false
        return render(canvas, ink, mesh)
    }

    fun draw(canvas: Canvas, ink: InkStroke): Boolean {
        if (!enabled || !JetpackInkBrushMapper.canRender(ink)) return false
        return try {
            val miss = recordingMiss.get()
            if (miss != null) {
                if (drawCachedOnly(canvas, ink)) return true
                miss()
                return false
            }
            render(canvas, ink, getOrBuild(ink) ?: return false)
        } catch (_: IllegalArgumentException) {
            false
        } catch (e: RuntimeException) {
            disable(e)
        } catch (e: LinkageError) {
            disable(e)
        }
    }

    private fun render(canvas: Canvas, ink: InkStroke, mesh: Stroke): Boolean {
        val tx = ink.meshTransform()
        val saved = if (ink.tool == ToolType.HIGHLIGHTER) {
            val box = mesh.shape.computeBoundingBox() ?: return false
            val bounds = android.graphics.RectF(
                box.xMin * tx.m00 + tx.m20, box.yMin * tx.m11 + tx.m21,
                box.xMax * tx.m00 + tx.m20, box.yMax * tx.m11 + tx.m21)
            bounds.sort()
            bounds.inset(-2f, -2f)
            canvas.saveLayer(bounds, multiply)
        } else canvas.save()
        try {
            if (ink.hasCustomMesh) {
                canvas.translate(tx.m20, tx.m21)
                canvas.scale(tx.m00, tx.m11)
            }
            renderer.get()!!.draw(canvas, mesh, identity)
        }
        finally { canvas.restoreToCount(saved) }
        return true
    }

    fun disable(error: Throwable): Boolean {
        enabled = false
        clear()
        android.util.Log.w("MathBoardInk", "Falling back to Canvas", error)
        return false
    }
}

// A cut mesh stays in its original space. Selection moves, duplicate and cross-pane
// copies already transform the first point, while uniform resizing scales the width.
internal fun InkStroke.meshTransform(): ImmutableAffineTransform {
    if (!hasCustomMesh || meshWidth <= 0f || points.isEmpty()) return androidx.ink.geometry.AffineTransform.IDENTITY
    val scale = width / meshWidth
    return ImmutableAffineTransform(scale, 0f, points.first().x - scale * meshX,
        0f, scale, points.first().y - scale * meshY)
}
