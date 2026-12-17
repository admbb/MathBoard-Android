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
            SheetRenderCheck(this).run()
            RustMathCore.engineInfo() + " tool bubbles OK · lasso / precision eraser / shapes / clear ink / undo / redo OK"
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", result.getOrElse { it.stackTraceToString() }) })
    }
}
