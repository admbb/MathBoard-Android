package com.mathboard.nativeapp

import android.graphics.*
import android.hardware.HardwareBuffer
import android.media.ImageReader
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.canvas.StaticPageCache
import com.mathboard.nativeapp.model.*

/** Exercise a real hardware target, not a Bitmap Canvas masquerading as a cache hit. */
internal fun checkStaticPage() {
    val doc = NotebookDoc()
    val page = doc.currentPage()
    val background = Bitmap.createBitmap(620, 877, Bitmap.Config.ARGB_8888)
    background.eraseColor(Color.WHITE)
    repeat(300) { i ->
        val y = 20f + i * 5
        page.strokes.add(InkStroke(tool = ToolType.PEN, color = Color.BLUE, width = 2f,
            points = mutableListOf(StrokePoint(30f,y), StrokePoint(1170f,y+3))))
    }
    page.geogebras.add(GeoGebraCard(x=20f,y=30f,title="test",ggbFileName="test"))
    val cache = StaticPageCache()
    val render: (Canvas) -> Unit = {
        MathBoardCanvasView.renderPageToCanvas(it, page, doc.paperTheme, background, true)
    }
    val reader = ImageReader.newInstance(620, 877, PixelFormat.RGBA_8888, 3,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    val root = RenderNode("cache-test").apply { setPosition(0,0,620,877) }
    val renderer = HardwareRenderer()
    // Keep both trees attached. Replacing the cached tree with the direct one on
    // the same renderer discards the detached display list on One UI.
    val directReader = ImageReader.newInstance(620,877,PixelFormat.RGBA_8888,3,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    val directRoot = RenderNode("direct-test").apply { setPosition(0,0,620,877) }
    val directRenderer = HardwareRenderer().apply {
        setSurface(directReader.surface)
        setContentRoot(directRoot)
    }
    try {
        renderer.setSurface(reader.surface)
        renderer.setContentRoot(root)
        fun frame(cached: Boolean, zoom: Float = 0.5f): Bitmap {
            val target = if(cached) root else directRoot
            val hardware = if(cached) renderer else directRenderer
            val images = if(cached) reader else directReader
            val c = target.beginRecording()
            try {
                c.drawColor(Color.WHITE)
                c.scale(zoom, zoom)
                if (cached) cache.draw(c, page, doc, background, render) else render(c)
            } finally { target.endRecording() }
            hardware.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            return checkNotNull(images.acquireNextImage()).use { image ->
                checkNotNull(image.hardwareBuffer).use { buffer ->
                    val hw = checkNotNull(Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB)))
                    try { checkNotNull(hw.copy(Bitmap.Config.ARGB_8888, false)) } finally { hw.recycle() }
                }
            }
        }
        val direct = frame(false)
        val replay = frame(true)
        check(direct.sameAs(replay)) { "Cached page differs from direct hardware draw" }
        direct.recycle()
        replay.recycle()
        frame(true, 0.75f).recycle()
        check(cache.recordings == 1)
        page.strokes.add(InkStroke(tool=ToolType.PEN,color=Color.RED,width=9f,
            points=mutableListOf(StrokePoint(10f,40f),StrokePoint(1020f,1440f))))
        cache.appended(page)
        val appended = frame(true)
        val complete = frame(false)
        check(appended.sameAs(complete)) { "Incremental ink differs from direct hardware draw" }
        check(cache.recordings == 1)
        appended.recycle()
        complete.recycle()
        // Cross multiple former 64-stroke rebuild boundaries, including coalesced frames.
        repeat(9) { batch ->
            repeat(15) { i ->
                val y = 600f + batch * 90 + i * 5
                page.strokes.add(InkStroke(tool = ToolType.PEN, color = Color.RED, width = 3f,
                    points = mutableListOf(StrokePoint(10f,y), StrokePoint(1239f,y+30)),
                    isDeleted = i == 3))
                cache.appended(page)
            }
            val grouped = frame(true)
            val ungrouped = frame(false)
            check(grouped.sameAs(ungrouped)) { "Ink group mismatch at batch $batch" }
            grouped.recycle()
            ungrouped.recycle()
            check(cache.recordings == 1) { "Append rebuilt the base page" }
        }
        check(cache.backgroundFor(page) === background)
        background.eraseColor(Color.CYAN)
        check(cache.backgroundFor(page) == null)
        frame(true).recycle()
        check(cache.recordings == 2)
        cache.dirty(page.id)
        frame(true).recycle()
        check(cache.recordings == 3)
        val software = Bitmap.createBitmap(620, 877, Bitmap.Config.ARGB_8888)
        cache.draw(Canvas(software), page, doc, background, render)
        check(cache.recordings == 3)
        software.recycle()
        repeat(1024) { i ->
            val y = 20f + i % 850
            page.strokes.add(InkStroke(tool = ToolType.PEN, color = Color.BLACK, width = 2f,
                points = mutableListOf(StrokePoint(40f,y), StrokePoint(90f,y+5))))
            cache.appended(page)
            if ((i+1) % 64 == 0 || i == 510) {
                frame(true).recycle()
                check(cache.layerCount <= 47)
                if (i == 510) check(cache.needsCompaction)
                if ((i+1) % 512 == 0) {
                    check(cache.layerCount == 1 && !cache.needsCompaction)
                    val full = frame(false)
                    val compact = frame(true)
                    check(full.sameAs(compact))
                    full.recycle()
                    compact.recycle()
                }
            }
        }
        check(cache.recordings == 5)
    } finally {
        directRenderer.destroy()
        directReader.close()
        renderer.destroy()
        reader.close()
        cache.release()
        background.recycle()
    }
}

/** Synthetic book, deliberately disconnected from the user's persistence callbacks. */
internal fun android.app.Instrumentation.checkPageTurns(): String {
    check(targetContext.packageName.endsWith(".debug.inktest"))
    val activity = startActivitySync(android.content.Intent(targetContext, MainActivity::class.java)
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    val book = NotebookDoc(pages = MutableList(50) { n ->
        NotePage(strokes = MutableList(201) { i ->
            InkStroke(tool = ToolType.PEN, width = 3f, color = Color.BLUE,
                points = MutableList(24) { t -> StrokePoint(50f + t * 17, 35f + i * 8 + (t+n)%5) })
        })
    })
    lateinit var board: MathBoardCanvasView
    lateinit var cache: StaticPageCache
    val field = MathBoardCanvasView::class.java.getDeclaredField("staticPage").apply { isAccessible = true }
    val job = MathBoardCanvasView::class.java.getDeclaredField("prefetchJob").apply { isAccessible = true }
    fun main(block: () -> Unit) {
        var error: Throwable? = null
        runOnMainSync { error = runCatching(block).exceptionOrNull() }
        error?.let { throw it }
    }
    fun frame(index: Int, settle: Boolean) {
        val latch = java.util.concurrent.CountDownLatch(1)
        main {
            book.activePageIndex = index
            board.bindDocument(book, resetView = false)
            board.viewTreeObserver.registerFrameCommitCallback { latch.countDown() }
        }
        check(latch.await(8, java.util.concurrent.TimeUnit.SECONDS)) { "No frame at $index" }
        if (settle) {
            var task: kotlinx.coroutines.Job? = null
            main { task = job.get(board) as? kotlinx.coroutines.Job }
            kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeout(15000) { task?.join() } }
            val presented = java.util.concurrent.CountDownLatch(1)
            main {
                board.viewTreeObserver.registerFrameCommitCallback { presented.countDown() }
                board.invalidate()
            }
            check(presented.await(8, java.util.concurrent.TimeUnit.SECONDS))
        }
        main { check(cache.size <= 3) }
    }
    try {
        main {
            check(com.mathboard.nativeapp.canvas.JetpackInkMeshCache.enabled)
            board = MathBoardCanvasView(activity)
            activity.rootFrame.addView(board, android.widget.FrameLayout.LayoutParams(-1,-1))
            cache = field.get(board) as StaticPageCache
        }
        frame(24,true)
        frame(25,true)
        val before = cache.recordings
        val start = android.os.SystemClock.elapsedRealtime()
        repeat(20) { frame(24,false); frame(25,false) }
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        val delta = cache.recordings - before
        check(delta == 0) { "Hot pages re-recorded $delta times" }
        main {
            val inactive = book.pages[24]
            inactive.strokes[0] = inactive.strokes[0].copy(color = Color.RED)
            board.invalidateCachedPage(inactive.id)
        }
        val unchanged = cache.recordings
        frame(25, false)
        check(cache.recordings == unchanged) { "An inactive edit invalidated the visible page" }
        frame(24, true)
        check(cache.recordings > unchanged) { "Stale page after a remote edit" }
        repeat(50) { frame(it,it == 49) }
        main {
            val page = book.pages.last()
            check(!cache.invalidateProvisional(page.id)) { "Page still provisional" }
            val mesh = com.mathboard.nativeapp.canvas.InkDebugChecks
            check(mesh.hasMeshes(board, page))
            val peer = MathBoardCanvasView(activity)
            peer.readOnlyReferenceMode = true
            activity.rootFrame.addView(peer)
            peer.bindDocument(book)
            activity.rootFrame.removeView(peer)
            check(mesh.hasMeshes(board, page))
        }
        return "50 pages x 201 strokes, 40 hot turns in $elapsed ms, $delta re-recordings, slots=${cache.size}, final meshes and peer release OK"
    } finally {
        main { runCatching { activity.rootFrame.removeView(board) }; activity.finish() }
    }
}
