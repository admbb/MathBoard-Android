package com.mathboard.nativeapp

import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.canvas.FunctionPlot
import com.mathboard.nativeapp.math.GraphAction
import com.mathboard.nativeapp.math.GraphCalculation
import com.mathboard.nativeapp.rust.RustMathCore
import java.io.File
import kotlin.math.abs

/** Run with adb shell am instrument -w com.mathboard.nativeapp.debug.test/com.mathboard.nativeapp.MathSmokeRunner */
class MathSmokeRunner : Instrumentation() {
    private var relay:String?=null
    private var join:String=""
    override fun onCreate(arguments: Bundle?) {
        formulaOnly = arguments?.getString("formula") == "true"
        relay=arguments?.getString("relay")
        join=arguments?.getString("join").orEmpty()
        handles = arguments?.getString("handles").orEmpty()
        pagesOnly = arguments?.getString("pages") == "true"
        inkOnly = arguments?.getString("ink") == "true"
        super.onCreate(arguments)
        start()
    }

    private fun checkPreviewRefresh() {
        val page = NotePage()
        val card = GeoGebraCard(x=0f, y=0f, title="preview", ggbFileName="same-file")
        page.geogebras.add(card)
        val theme = NotebookDoc().paperTheme
        val target = Bitmap.createBitmap(440, 300, Bitmap.Config.ARGB_8888)
        val source = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try {
            for (color in listOf(android.graphics.Color.RED, android.graphics.Color.BLUE, android.graphics.Color.RED)) {
                source.eraseColor(color)
                val out = java.io.ByteArrayOutputStream()
                check(source.compress(Bitmap.CompressFormat.PNG, 100, out))
                card.previewBase64 = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
                com.mathboard.nativeapp.canvas.drawPageContent(Canvas(target), page, theme)
                check(target.getPixel(220, 140) == color) { "Stale GeoGebra preview" }
            }
        } finally {
            source.recycle()
            target.recycle()
        }
    }

    private fun checkWorkspace() {
        checkPreviewRefresh()
        val intent = android.content.Intent(targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = startActivitySync(intent) as MainActivity
        val book = NotebookDoc(title="对照练习", activePageIndex=7, pages=MutableList(8){NotePage()})
        val temp = java.nio.file.Files.createTempDirectory(targetContext.cacheDir.toPath(),"compare").toFile()
        val storage = com.mathboard.nativeapp.storage.NotebookRepository(object:android.content.ContextWrapper(targetContext) {
            override fun getFilesDir() = temp
        })
        val bytes = File(targetContext.cacheDir,"compare.ggb").readBytes()
        val hash = storage.ggbStore.store(bytes)
        val changed = storage.ggbStore.store(File(targetContext.cacheDir,"changed.ggb").readBytes())
        val changedPreview = File(targetContext.cacheDir,"changed.preview").readText()
        check(changed != hash && changedPreview.isNotBlank())
        val preview = File(targetContext.cacheDir,"compare.preview").readText()
        fun field(name:String) = MainActivity::class.java.getDeclaredField(name).apply { isAccessible=true }
        fun active() = field("canvasView").get(activity) as MathBoardCanvasView
        fun step(block:()->Unit) {
            var error:Throwable? = null
            runOnMainSync { error=runCatching(block).exceptionOrNull() }
            error?.let { throw it }
            waitForIdleSync()
        }
        try {
            step {
                field("repository").set(activity,storage)
                activity.currentDoc = book
                activity.toggleCompare()
                val studio = (field("uiState").get(activity) as com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceState).desk
                val right = active()
                studio.adjust(.37f)
                check(studio.fraction==studio.externalFraction && studio.fraction==.37f)
                studio.adjust(.5f)
                activity.changePane(0,-5,null,false)
                check(studio.board === right && studio.board !== active()) { "Reference pane reached audience" }
                check(active().referenceTarget() === book.pages[1])
                check(active().readOnlyReferenceMode)
                activity.changePane(0,0,null,true)
            }
            Thread.sleep(500)
            step {
                active().putGgb(GeoGebraCard(x=0f,y=0f,title="对照练习.ggb",ggbFileName=hash,previewBase64=preview))
                activity.changePane(0,0,null,true)
                activity.copyAcross(false)
                check(active().referenceTarget() === book.pages[7] && active().hasSelection())
                check(activity.flushWrites())
                check(storage.summaries().single().count == 8)
                check(storage.listNotebooks().single().pages.count { it.geogebras.isNotEmpty() } == 2)
                activity.swapPanes()
                check(active().referenceTarget() === book.pages[7])
                activity.swapPanes()
            }
            val restored = com.mathboard.nativeapp.storage.NotebookRepository(object:android.content.ContextWrapper(targetContext) {
                override fun getFilesDir() = File(temp,"restored")
            })
            val backup = android.net.Uri.fromFile(File(temp,"exercise.mathnote"))
            storage.exportMathNoteToUri(book,backup)
            val imported = restored.importMathNoteFromUri(backup)
            check(imported.id != book.id)
            val card = imported.pages[7].geogebras.single()
            check(card.id != imported.pages[1].geogebras.single().id && card.previewBase64 == preview)
            check(restored.ggbStore.read(card.ggbFileName).contentEquals(bytes))
            val pdf = File(temp, "export.pdf")
            val engine = com.mathboard.nativeapp.storage.NativePdfEngine(targetContext,restored)
            engine.exportNotebookToPdf(imported,android.net.Uri.fromFile(pdf))
            val descriptor = android.os.ParcelFileDescriptor.open(pdf,android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            android.graphics.pdf.PdfRenderer(descriptor).use { renderer ->
                check(renderer.pageCount == 8)
                renderer.openPage(7).use { page ->
                    val bmp = Bitmap.createBitmap(page.width,page.height,Bitmap.Config.ARGB_8888)
                    page.render(bmp,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val cx = card.x.toInt()
                    val cy = card.y.toInt()
                    val bottom = cy + card.height.toInt()
                    val right = cx + card.width.toInt()
                    check((bottom-48 until bottom-18).all { y ->
                        (right-162 until right-36).all { x -> bmp.getPixel(x,y) == android.graphics.Color.WHITE }
                    }) { "GGB interaction button leaked into PDF" }
                    check((cy+40 until bottom-60).any { y ->
                        (cx+10 until right-10).any { x -> android.graphics.Color.red(bmp.getPixel(x,y)) < 160 }
                    }) { "GGB preview missing from PDF" }
                    bmp.recycle()
                }
            }
            Thread.sleep(500)
            step {
                val decor = activity.window.decorView
                val image = Bitmap.createBitmap(decor.width,decor.height,Bitmap.Config.ARGB_8888)
                decor.draw(Canvas(image))
                File(targetContext.cacheDir,"split.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                image.recycle()
                val copy = book.pages[7].geogebras.single()
                active().putGgb(copy.copy(ggbFileName=changed,previewBase64=changedPreview),true)
                check(book.pages[7].geogebras.single().ggbFileName == changed)
                check(book.pages[1].geogebras.single().ggbFileName == hash)
                activity.onUndo()
                val previous = book.pages[7].geogebras.single()
                check(previous.ggbFileName == hash && previous.previewBase64 == preview)
                activity.onUndo()
                check(book.pages[7].geogebras.isEmpty() && book.pages[1].geogebras.size==1)
                val other = NotebookDoc(title="另一册")
                activity.changePane(0,0,other,false)
                check(active().referenceTarget() === other.currentPage())
                activity.changePane(1,0,null,false)
                check(active().referenceTarget() === book.pages[7])
                activity.toggleCompare()
                check(active().panePage==null)
            }
            // Use an app-owned pending download. No changes to the user's visible documents.
            val resolver = targetContext.contentResolver
            val uri = checkNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                android.content.ContentValues().apply {
                    put("_display_name", "verify-${System.nanoTime()}.ggb")
                    put("mime_type", "application/vnd.geogebra.file")
                    put("is_pending", 1)
                }))
            try {
                checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
                val viewIntent = android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri,"application/vnd.geogebra.file").setPackage(targetContext.packageName)
                check(viewIntent.resolveActivity(targetContext.packageManager) != null)
                step { callActivityOnNewIntent(activity,viewIntent) }
                val until = SystemClock.elapsedRealtime()+8000
                var loaded = false
                while (!loaded && SystemClock.elapsedRealtime()<until) {
                    Thread.sleep(100)
                    step { loaded = active().referenceTarget().geogebras.singleOrNull()?.ggbFileName == hash }
                }
                check(loaded) { "ACTION_VIEW failed to import original GGB" }
                step { activity.onUndo(); check(active().referenceTarget().geogebras.isEmpty()) }
            } finally { resolver.delete(uri,null,null) }
        } finally { runOnMainSync { check(activity.flushWrites()); activity.finish() }; temp.deleteRecursively() }
    }

    private fun checkCanvas() {
        val view = MathBoardCanvasView(targetContext)
        val doc = NotebookDoc()
        val page = doc.currentPage()
        val ink = InkStroke(tool = ToolType.LINE, width = 5f, color = 0xff2456bc.toInt(),
            points = mutableListOf(StrokePoint(200f,600f), StrokePoint(1040f,600f)))
        page.strokes.add(ink)
        page.strokes.add(ink.copy(id = "outside", points = mutableListOf(
            StrokePoint(720f,850f), StrokePoint(760f,850f))))
        view.layout(0,0,1000,1400)
        view.bindDocument(doc)
        val zoom = view.currentZoom
        val time = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float) {
            val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val coords = MotionEvent.PointerCoords().apply {
                this.x = 500 + zoom*(x-620)
                this.y = 700 + zoom*(y-877)
                pressure = .5f
            }
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, 1, arrayOf(pointer),
                arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            try { check(view.onTouchEvent(event)) } finally { event.recycle() }
        }
        fun capture(name: String) {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(targetContext.cacheDir, "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        // Use the real MotionEvent dispatch and viewport transform, isolated from the user's books.
        val pair = NotebookDoc(pages=MutableList(8) { NotePage() })
        val dest = MathBoardCanvasView(targetContext)
        dest.layout(0,0,1000,1400)
        pair.activePageIndex = 7
        view.panePage = pair.pages[1]
        view.bindDocument(pair)
        dest.panePage = pair.pages[7]
        dest.bindDocument(pair)
        val original = GeoGebraCard(x=0f,y=0f,title="三角形.ggb",ggbFileName="original")
        view.putGgb(original)
        view.readOnlyReferenceMode = true
        view.activeTool = ToolType.PEN
        send(0,300f,250f); send(2,470f,330f); send(1,470f,330f)
        check(pair.pages[1].strokes.isEmpty())
        view.activeTool = ToolType.LASSO
        send(0,600f,850f); send(1,600f,850f)
        val payload = checkNotNull(view.exportSelectionPayload())
        dest.importSelectionPayload(payload)
        val copied = pair.pages[7].geogebras.single()
        check(copied.id != original.id && dest.hasSelection())
        dest.putGgb(copied.copy(ggbFileName="changed"),true)
        check(pair.pages[1].geogebras.single().ggbFileName=="original")
        dest.undo()
        check(pair.pages[7].geogebras.single()==copied)
        dest.undo()
        check(pair.pages[7].geogebras.isEmpty())
        dest.redo()
        check(pair.pages[7].geogebras.single()==copied)
        capture("ggb-card")
        view.panePage = null
        view.readOnlyReferenceMode = false
        view.activeTool = ToolType.PEN
        val isolated = NotebookDoc()
        view.bindDocument(isolated)
        val sheet = isolated.currentPage()
        val down = MotionEvent.ACTION_DOWN
        val move = MotionEvent.ACTION_MOVE
        val up = MotionEvent.ACTION_UP
        // Run the pending hold callback explicitly on the UI thread to exercise
        // the real history path without depending on wall-clock scheduling.
        view.activeTool = ToolType.PEN
        send(down, 100f, 200f)
        repeat(12) { send(move, 110f + it * 12f, 200f + (it % 2)) }
        val snapCallback = MathBoardCanvasView::class.java.getDeclaredField("holdSnapRunnable").apply { isAccessible = true }.get(view) as Runnable
        snapCallback.run()
        send(up, 242f, 200f)
        check(sheet.strokes.single().points.size == 2) { "Hold did not snap" }
        view.undo()
        check(sheet.strokes.single().points.size > 2) { "Undo must restore the original stroke" }
        view.undo()
        check(sheet.strokes.isEmpty()) { "Second undo must remove the original stroke" }
        view.redo()
        check(sheet.strokes.single().points.size > 2)
        view.redo()
        check(sheet.strokes.single().points.size == 2)
        view.undo()
        view.undo()
        var textRequests = 0
        var pulled = 0
        var progress = 0
        view.listener = object : MathBoardCanvasView.Listener {
            override fun onPullReleased() { pulled++ }
            override fun onPagePull(percent: Int) { progress = percent }
            override fun onDocumentMutated() {}
            override fun onZoomChanged(zoomPercent: Int) {}
            override fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean) {}
            override fun onSelectionChanged(hasSelection: Boolean) {}
            override fun onVideoCardTapped(video: VideoCard) {}
            override fun onRequestTextInsert(worldX: Float, worldY: Float) { textRequests++ }
        }
        view.activeTool = ToolType.HAND
        fun pull(distance: Float, end: Int = up, dx: Float = 0f) {
            view.bindDocument(isolated)
            fun finger(action: Int, t: Float) {
                val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
                val coords = MotionEvent.PointerCoords().apply {
                    x = 300f + t * dx
                    y = 1200f - t * distance * targetContext.resources.displayMetrics.density
                }
                val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, 1, arrayOf(props),
                    arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
                try { check(view.onTouchEvent(event)) } finally { event.recycle() }
            }
            finger(down, 0f)
            finger(move, .55f)
            finger(move, 1f)
            check(pulled == 0)
            finger(end, 1f)
            check(progress == 0)
        }
        pull(40f)
        pull(145f, MotionEvent.ACTION_CANCEL)
        pull(105f, dx = 680f)
        isolated.design = isolated.design.copy(pullToAdd = false)
        pull(130f)
        isolated.design = isolated.design.copy(pullToAdd = true)
        isolated.mode = CanvasMode.INFINITE
        pull(130f)
        isolated.mode = CanvasMode.A4_PAGED
        isolated.pages.add(NotePage())
        pull(130f)
        isolated.pages.removeAt(1)
        pull(450f)
        check(pulled == 1)
        view.bindDocument(isolated)
        for (tool in ToolType.entries.filter { it.isHandwriting || it.isGeometry || it == ToolType.TEXT }) {
            view.activeTool = tool
            send(down,-100f,200f)
            send(move,80f,250f)
            send(up,100f,280f)
            check(sheet.strokes.isEmpty() && textRequests == 0) { "Desk start: $tool" }
            send(down,1100f,300f)
            send(move,1380f,500f)
            send(move,1160f,700f)
            send(up,900f,820f)
            if (tool == ToolType.TEXT) {
                check(textRequests == 1)
                send(down,900f,500f)
                send(up,1400f,520f)
                check(textRequests == 1)
            } else {
                val points = sheet.strokes.single().points
                check(abs(points.last().x - 1240f)<.01f && abs(points.last().y - 400f)<.01f) { "$tool: $points" }
                view.undo()
                check(sheet.strokes.isEmpty())
            }
        }
        view.activeTool = ToolType.PENCIL
        send(down,80f,500f)
        val pointer = MotionEvent.PointerProperties().apply { id=0; toolType=MotionEvent.TOOL_TYPE_STYLUS }
        fun coords(x: Float,y: Float) = MotionEvent.PointerCoords().apply {
            this.x = 500 + zoom*(x-620)
            this.y = 700 + zoom*(y-877)
            pressure = .5f
        }
        val batched = MotionEvent.obtain(time,time+1,move,1,arrayOf(pointer),arrayOf(coords(-80f,540f)),
            0,0,1f,1f,0,0,InputDevice.SOURCE_STYLUS,0)
        batched.addBatch(time+2,arrayOf(coords(90f,600f)),0)
        try { check(view.onTouchEvent(batched)) } finally { batched.recycle() }
        send(up,120f,660f)
        check(abs(sheet.strokes.single().points.last().y-520f)<.02f)
        view.undo()

        // Press the S Pen button mid-stroke, then release the button before lifting.
        view.activeTool = ToolType.PEN
        send(down,100f,300f)
        send(move,210f,300f)
        val side = MotionEvent.obtain(time, time+3, move, 1, arrayOf(pointer), arrayOf(coords(920f,900f)),
            0, MotionEvent.BUTTON_STYLUS_PRIMARY, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        try { check(view.onTouchEvent(side)) } finally { side.recycle() }
        send(up,940f,920f)
        check(abs(sheet.strokes.single().points.last().x-210f)<.02f)
        view.undo()
        check(sheet.strokes.isEmpty())

        // Start both fingers on the desk. Lifting the last one must not insert text.
        view.activeTool=ToolType.TEXT
        view.palmRejection.stylusOnlyWriting=false
        fun touch(action: Int, vararg xs: Float) {
            val pointers = Array(xs.size) { MotionEvent.PointerProperties().apply { id=it; toolType=MotionEvent.TOOL_TYPE_FINGER } }
            val event = MotionEvent.obtain(time+800,time+820,action,xs.size,pointers,Array(xs.size) {coords(xs[it],550f)},
                0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
            try { check(view.onTouchEvent(event)) } finally { event.recycle() }
        }
        touch(down,-145f)
        touch(MotionEvent.ACTION_POINTER_DOWN or 256,-145f,-50f)
        touch(move,-130f,-5f)
        touch(MotionEvent.ACTION_POINTER_UP or 256,-130f,-5f)
        touch(up,260f)
        check(view.currentZoom>zoom && textRequests==1)
        view.fitPageToView()
        view.palmRejection.stylusOnlyWriting=true
        view.addTextCard(-12f,40f,"desk")
        view.saveGraph(GraphCard(x=1400f,y=0f,expressions=listOf("x")))
        view.addVideoCard(VideoCard(x=10f,y=-90f,title="desk",sourceUrl=""))
        check(sheet.texts.isEmpty() && sheet.graphs.isEmpty() && sheet.videos.isEmpty())
        view.activeTool = ToolType.PEN
        send(down,100f,200f)
        send(up,-100f,260f)
        check(abs(sheet.strokes.single().points.last().y-230f)<.02f)
        view.activeTool = ToolType.ERASER
        view.eraserMode = EraserMode.STROKE
        send(down,-120f,230f)
        send(move,-8f,230f)
        check(sheet.strokes.size==1)
        send(up,80f,230f)
        check(sheet.strokes.isEmpty())
        view.undo()
        check(sheet.strokes.size==1)
        view.changeMode(CanvasMode.INFINITE)
        view.activeTool = ToolType.PENCIL
        send(down,-150f,350f)
        send(move,-100f,360f)
        send(up,-80f,380f)
        val hidden = sheet.strokes.last()
        check(hidden.points.all { it.x<0f })
        view.changeMode(CanvasMode.A4_PAGED)
        check(hidden in sheet.strokes && hidden !in view.getSelectedOrRecentStrokes())
        check(view.clearPageHandwriting() && sheet.strokes.single() == hidden)
        view.changeMode(CanvasMode.INFINITE)
        check(view.getSelectedOrRecentStrokes().single() == hidden)
        view.changeMode(CanvasMode.A4_PAGED)

        val graph = GraphCard(x=200f,y=550f,width=300f,height=200f,expressions=listOf("x"))
        view.saveGraph(graph)
        view.activeTool = ToolType.POINTER
        send(down,260f,580f)
        send(move,1450f,1000f)
        send(up,1450f,1000f)
        check(graph.x+graph.width<=1240.01f && graph.x>900f)
        // The resize handle is outside the paper, but must still receive the gesture.
        send(down,graph.x+graph.width+10f,graph.y+graph.height+10f)
        send(move,1170f,graph.y+graph.height)
        send(up,1170f,graph.y+graph.height)
        check(graph.width < 300f)
        view.clearSelection()
        view.activeTool = ToolType.LASSO
        view.lassoMode = LassoMode.RECTANGLE
        send(down,880f,900f)
        send(move,1230f,1230f)
        send(up,1230f,1230f)
        check(view.selectedGraph()!=null)
        check(!view.hasSelectedHandwriting())
        send(down,1000f,1000f)
        send(move,-180f,-140f)
        send(up,-180f,-140f)
        check(abs(graph.x)<.01f && abs(graph.y)<.01f)
        view.clearSelection()
        view.activeTool = ToolType.PEN
        send(down,300f,600f)
        isolated.pages.add(NotePage())
        isolated.activePageIndex=1
        view.bindDocument(isolated)
        send(up,700f,610f)
        check(isolated.currentPage().strokes.isEmpty() && sheet.strokes.single()==hidden)

        // Check every margin pixel, including legacy objects placed on the infinite canvas.
        sheet.strokes.add(ink.copy(points=mutableListOf(StrokePoint(-110f,220f),StrokePoint(1370f,600f))))
        sheet.texts.add(TextCard(x=1210f,y=500f,text="Outside",color=android.graphics.Color.BLACK))
        sheet.formulas.add(FormulaCard(x=-80f,y=900f,latex="x^2",bgColor=android.graphics.Color.RED))
        sheet.images.add(ImageCard(x=1160f,y=1600f,imageBase64=""))
        sheet.videos.add(VideoCard(x=50f,y=1660f,title="clip",sourceUrl=""))
        graph.x=-100f
        val bmp = Bitmap.createBitmap(1440,1954,Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.translate(100f,100f)
        val oldClip=c.clipBounds
        MathBoardCanvasView.renderPageToCanvas(c,sheet,isolated.paperTheme,null,true)
        check(c.clipBounds==oldClip)
        val pixels=IntArray(bmp.width*bmp.height)
        bmp.getPixels(pixels,0,bmp.width,0,0,bmp.width,bmp.height)
        for (i in pixels.indices) {
            if (i%1440 !in 100..1339 || i/1440 !in 100..1853) check(pixels[i]==0) { "Leaked pixel $i" }
        }
        check(bmp.getPixel(300,300)!=0)
        bmp.recycle()
        view.listener=null
        view.bindDocument(doc)
        val originalStrokes = page.strokes.toList()
        page.strokes.indices.forEach { i -> page.strokes[i] = page.strokes[i].copy(tool = ToolType.PEN) }
        view.activeTool = ToolType.LASSO
        for (mode in LassoMode.entries) {
            view.clearSelection()
            view.lassoMode = mode
            send(MotionEvent.ACTION_DOWN, 400f, 400f)
            if (mode == LassoMode.FREE) send(MotionEvent.ACTION_MOVE, 820f, 400f)
            val endX = if (mode == LassoMode.FREE) 400f else 820f
            send(MotionEvent.ACTION_MOVE, endX, 900f)
            capture(mode.name)
            send(MotionEvent.ACTION_UP, endX, 900f)
            check(view.hasSelection())
            check(view.hasSelectedHandwriting())
            val outlineField = MathBoardCanvasView::class.java.getDeclaredField("selectedLassoPoints").apply { isAccessible = true }
            val outline = outlineField.get(view) as List<*>
            check(if (mode == LassoMode.FREE) outline.size >= 3 else outline.isEmpty())
            check(view.getSelectedOrRecentStrokes().size == if (mode == LassoMode.FREE) 1 else 2)
        }
        page.strokes.clear()
        page.strokes.addAll(originalStrokes)
        view.activeTool = ToolType.ERASER
        view.eraserRadius = 36f
        view.eraserMode = EraserMode.PRECISION
        send(MotionEvent.ACTION_DOWN, 620f,600f)
        capture("cut")
        send(MotionEvent.ACTION_UP, 620f,600f)
        check(page.strokes.size == 3)
        check(abs((page.strokes[1].points.first().x - page.strokes[0].points.last().x)*zoom - 72f) < .01f)
        view.undo()
        check(page.strokes.size == 2)
        view.redo()
        check(page.strokes.size == 3)
        view.shapeDashed = true
        view.shapeFilled = true
        view.doubleArrow = true
        view.highlighterStraight = true
        for (tool in listOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER, ToolType.ARROW, ToolType.RECT)) {
            view.activeTool = tool
            send(MotionEvent.ACTION_DOWN, 250f, 300f)
            send(MotionEvent.ACTION_MOVE, 490f, 230f)
            send(MotionEvent.ACTION_UP, 790f, 500f)
            val s = page.strokes.last()
            check(s.tool == tool)
            check(s.dashed == tool.isGeometry)
            check(s.filled == tool.canFill)
            check(s.doubleArrow == (tool == ToolType.ARROW))
            if (tool == ToolType.HIGHLIGHTER) check(s.points.size == 2)
        }
        page.formulas.add(FormulaCard(x = 0f, y = 0f, latex = "x"))
        page.texts.add(TextCard(x = 0f, y = 0f, text = "keep"))
        page.images.add(ImageCard(x = 0f, y = 0f, imageBase64 = ""))
        page.graphs.add(GraphCard(x = 0f, y = 0f, expressions = listOf("x")))
        page.videos.add(VideoCard(x = 0f, y = 0f, title = "keep", sourceUrl = ""))
        page.pdfFileName = "keep.pdf"
        val before = page.strokes.toList()
        check(view.clearPageHandwriting())
        check(page.strokes == before.filterNot { it.tool.isHandwriting })
        check(!view.clearPageHandwriting())
        view.undo()
        check(page.strokes == before)
        view.redo()
        check(page.strokes.size == before.size - 3)
        check(page.graphs.size == 1 && page.formulas.size == 1 && page.texts.size == 1 &&
            page.images.size == 1 && page.videos.size == 1 && page.pdfFileName == "keep.pdf")
    }

    private fun checkLegacyCopy() {
        if (!targetContext.packageName.endsWith(".debug.migration")) return
        val prefix = "migration_" + java.util.UUID.randomUUID()
        val sandbox = object:android.content.ContextWrapper(targetContext) {
            override fun getApplicationContext() = this
            override fun getNoBackupFilesDir() = File(targetContext.noBackupFilesDir,prefix)
            override fun getSharedPreferences(name:String?, mode:Int) = targetContext.getSharedPreferences(prefix+name,mode)
            override fun deleteSharedPreferences(name:String?) = targetContext.deleteSharedPreferences(prefix+name)
        }
        val token = java.util.UUID.randomUUID().toString()
        val prefs = sandbox.getSharedPreferences("mathboard_orca_lan_v1",0)
        check(prefs.edit().putString("device_token",token).putString("server_pubkey_b64",token).commit())
        val old = com.mathboard.nativeapp.network.SecurePreferences.open(sandbox,"mathboard_native_ocr_keystore")
        check(old.edit().putString("gemini_api_key",token).commit())
        check(sandbox.getSharedPreferences("canvas_tools",0).edit().putFloat("pen_width",4.25f).commit())
        val credentials = com.mathboard.nativeapp.network.SecureCredentialStore.open(sandbox)
        check(credentials.section("cloud").getString("gemini_api_key",null) == token)
        check(credentials.section("orca").getString("device_token",null) == token)
        check(credentials.section("orca").getString("server_pubkey_b64",null) == token)
        check(!prefs.contains("device_token") && !prefs.contains("server_pubkey_b64"))
        check(com.mathboard.nativeapp.storage.SettingsRepository(sandbox).tools.getFloat("pen_width",0f)==4.25f)
        check(!File(sandbox.noBackupFilesDir,"datastore/credentials.preferences_pb").readBytes().decodeToString().contains(token))
        val src = File(targetContext.cacheDir,"historical.json")
        val temp = java.nio.file.Files.createTempDirectory(targetContext.cacheDir.toPath(),"legacy").toFile()
        try {
            val media = com.mathboard.nativeapp.storage.MediaBlobStore(File(temp,"blobs"))
            val store = com.mathboard.nativeapp.storage.PagedStore(temp,media)
            val original = com.mathboard.nativeapp.storage.NotebookJson.fromJson(org.json.JSONObject(src.readText()))
            src.copyTo(File(temp,original.id+".json"))
            store.save(store.load(original.id))
            check(store.load(original.id) == original)
            check(media.import(media.export(original)) == original)
            val backup = File(temp,original.id+".legacy.bak")
            check(src.readBytes().contentEquals(backup.readBytes()))
            check(com.mathboard.nativeapp.storage.NotebookJson.fromJson(org.json.JSONObject(backup.readText())) == original)
            android.util.Log.i("MathMigration","Historical migration and rollback passed")
            val bitmap = Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
            fun sampleImage(n:Int):String {
                bitmap.eraseColor(android.graphics.Color.WHITE)
                Canvas(bitmap).drawLine(0f,n.toFloat(),512f,512f,android.graphics.Paint())
                return java.io.ByteArrayOutputStream().use { bytes ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes))
                    android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)
                }
            }
            val sample = NotebookDoc(pages = MutableList(60) { n ->
                NotePage(strokes=MutableList(200) { i ->
                    InkStroke(tool=ToolType.PEN,color=1,width=2f,
                        points=mutableListOf(StrokePoint(i.toFloat(),n.toFloat())))
                }).apply {
                    if(n%2==0) images.add(ImageCard(x=0f,y=0f,imageBase64=sampleImage(n)))
                }
            })
            bitmap.recycle()
            store.save(sample,true)
            val started = System.nanoTime()
            check(com.mathboard.nativeapp.storage.NotebookIndex(temp,store).list().any { it.count==60 })
            val indexMs = (System.nanoTime()-started)/1e6
            val times = List(9) { index ->
                val next = sample.copy(pages=sample.pages.toMutableList())
                next.pages[0] = sample.pages.first().copy(texts=mutableListOf(TextCard(x=1f,y=2f,text=index.toString())))
                val t = System.nanoTime()
                store.save(next,true)
                (System.nanoTime()-t)/1e6
            }.sorted()
            check(store.load(sample.id,true).currentPage().texts.single().text=="7")
            check(store.load(sample.id).currentPage().texts.single().text=="8")
            android.util.Log.i("MathMigration","indexMs="+indexMs+" medianMs="+times[4]+" maxMs="+times.last())
        } finally { temp.deleteRecursively() }
    }

    private var pagesOnly = false
    private var inkOnly = false
    private var handles = ""

    private var formulaOnly = false

    // Android uses ICU regex syntax, which differs from the host JVM for literal braces.
    private fun checkFormulaRendering() {
        val renderer = com.mathboard.nativeapp.math.NativeMathRenderer
        renderer.initFonts(targetContext)
        val bitmap = Bitmap.createBitmap(960, 480, Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val pixels = IntArray(bitmap.width * bitmap.height)
        try {
            for (tex in listOf("x^2", """\left（ \dfrac{1}{2} \right ）""",
                """\begin{cases}x & x>0 \\ -x & x\leq 0\end{cases}""",
                """\begin{pmatrix}1&2\\3&4\end{pmatrix}""")) {
                bitmap.eraseColor(0)
                val (w, h) = renderer.measureFormula(tex, 36f, paint)
                check(w in 1f..940f && h in 1f..460f)
                renderer.drawFormula(Canvas(bitmap), tex, 10f, 10f, 36f, paint)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                check(pixels.any { it != 0 }) { "Blank formula: $tex" }
            }
        } finally { bitmap.recycle() }
    }

    override fun onStart() {
        if (formulaOnly) {
            val result = runCatching { checkFormulaRendering(); "4 Android formula renders OK" }
            finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream", result.getOrElse { it.stackTraceToString() }) })
            return
        }
        relay?.let { url ->
            val result=runCatching { roomCheck(url,join) }
            finish(if(result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream",result.getOrElse { it.stackTraceToString() }) })
            return
        }
        if (handles.isNotEmpty()) {
            val result = runCatching { checkHandlesAndModels(handles) }
            finish(if(result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream",result.getOrElse { it.stackTraceToString() }) })
            return
        }
        if (inkOnly || pagesOnly) {
            val result = runCatching {
                if (pagesOnly) {
                    checkStaticPage()
                    checkPageTurns()
                } else checkLiveInk()
            }
            finish(if(result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
                Bundle().apply { putString("stream",result.getOrElse { it.stackTraceToString() }) })
            return
        }
        val result = runCatching {
            System.loadLibrary("digitalink")
            val ort = ai.onnxruntime.OrtEnvironment.getEnvironment()
            ai.onnxruntime.OnnxTensor.createTensor(ort,java.nio.FloatBuffer.wrap(floatArrayOf(3f)),longArrayOf(1L)).use {
                check(it.floatBuffer.get(0) == 3f)
            }
            checkFormulaRendering()
            checkLegacyCopy()
            check(RustMathCore.isNativeLoaded)
            val card = GraphCard(x = 0f, y = 0f, width = 760f, height = 460f,
                expressions = GraphCalculation.expressions("y=x^2-1, g(x)=x+1"), yMax = 7.0)
            fun compute(op: GraphAction) = GraphCalculation.evaluate(card, 0, op, "2", "3")
            check(compute(GraphAction.CROSS).text == "(x, y) ≈ (-1, 0), (2, 3)") { compute(GraphAction.CROSS).text }
            check(compute(GraphAction.EXTREMA).markers == listOf(0.0 to -1.0))
            check(abs(FunctionPlot.sample("sin(x)",card.copy(degrees=true,xMin=0.0,xMax=180.0))!![500]-1.0)<1e-9)
            check(compute(GraphAction.DERIVATIVE).curve == "2*x")
            check(compute(GraphAction.TANGENT).curve == "4*x - 5")
            check(compute(GraphAction.SECOND).curve == "2")
            check(compute(GraphAction.INTEGRAL).latex!!.contains("5.33333"))
            check(RustMathCore.definiteIntegral("1/x", -1.0, 1.0).isFailure)
            check(RustMathCore.solveRoots("1/(x-0.123)").getOrThrow().isEmpty())
            check(abs(FunctionPlot.sample("cos(x)", card)!![500] - 1.0) < 1e-9)
            check(RustMathCore.derivative("错误(").isFailure)
            listOf(card.copy(markers = compute(GraphAction.CROSS).markers), card.copy(expressions = listOf("tan(x)", "1/x"))).forEachIndexed { i, g ->
                val bitmap = Bitmap.createBitmap(1520, 920, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.scale(2f, 2f)
                FunctionPlot.draw(canvas, g, i == 1)
                File(targetContext.cacheDir, "plot$i.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
            var canvasError: Throwable? = null
            runOnMainSync { canvasError = runCatching { checkCanvas() }.exceptionOrNull() }
            canvasError?.let { throw it }
            NotebookArtworkCheck.run(targetContext)
            SheetRenderCheck(this).run()
            checkStaticPage()
            checkWorkspace()
            RustMathCore.engineInfo() + " GGB offline + split UI OK · Artwork PDF / backup / overscroll / four dock drags OK · A4 boundary / eraser entry / drag / clip / mode / pages OK · tool bubbles OK · lasso / precision eraser / shapes / clear ink / undo / redo OK"
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", result.getOrElse { it.stackTraceToString() }) })
    }
}
