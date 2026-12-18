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
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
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
            check(view.getSelectedOrRecentStrokes().size == if (mode == LassoMode.FREE) 1 else 2)
        }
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

    override fun onStart() {
        val result = runCatching {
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
            RustMathCore.engineInfo() + " Artwork PDF / backup / overscroll / four dock drags OK · A4 boundary / eraser entry / drag / clip / mode / pages OK · tool bubbles OK · lasso / precision eraser / shapes / clear ink / undo / redo OK"
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", result.getOrElse { it.stackTraceToString() }) })
    }
}
