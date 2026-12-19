package com.mathboard.nativeapp

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.canvas.*
import com.mathboard.nativeapp.model.*
import java.io.File

// Runs only in the throwaway package. Never inject input into a user's notebook.
internal fun Instrumentation.checkLiveInk(): String {
    check(targetContext.packageName.endsWith(".debug.inktest"))
    val activity = startActivitySync(Intent(targetContext,MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    val view = activity.canvasView
    val page = NotePage()
    val book = NotebookDoc(pages=mutableListOf(page))
    val origin = IntArray(2)
    val visible = MathBoardCanvasView::class.java.getDeclaredField("nativeWet").apply { isAccessible=true }
    fun main(block:()->Unit) {
        var failure:Throwable? = null
        runOnMainSync { failure=runCatching(block).exceptionOrNull() }
        failure?.let { throw it }
    }
    try {
        waitForIdleSync()
        main {
            activity.currentDoc = book
            view.bindDocument(book)
            view.getLocationOnScreen(origin)
            activity.uiState.wheelExpanded = true
            activity.uiState.wheelPinned = true
            view.activeTool = ToolType.PEN
            view.activeWidth = 14f
            view.activeColor = android.graphics.Color.BLUE
            view.autoStraightenLine = false
        }
        SystemClock.sleep(650)
        val begin=SystemClock.uptimeMillis()
        val times=mutableListOf<Long>()
        val props=MotionEvent.PointerProperties().apply { id=0; toolType=MotionEvent.TOOL_TYPE_STYLUS }
        val x0=view.width/2-180
        val y0=view.height/2
        fun send(i:Int,action:Int) {
            val coords=MotionEvent.PointerCoords().apply { x=x0+i*1.5f; y=y0.toFloat(); pressure=.9f }
            val event=MotionEvent.obtain(begin,SystemClock.uptimeMillis(),action,1,arrayOf(props),arrayOf(coords),
                0,0,1f,1f,0,0,InputDevice.SOURCE_STYLUS,0)
            try {
                val start=System.nanoTime()
                check(view.onTouchEvent(event))
                if(action==MotionEvent.ACTION_MOVE) times.add(System.nanoTime()-start)
            } finally { event.recycle() }
        }
        fun capture(name:String) {
            SystemClock.sleep(180)
            val image=checkNotNull(uiAutomation.takeScreenshot())
            try {
                File(targetContext.cacheDir,name+".png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG,100,it)
                }
                for (x in 30..330 step 30) {
                    val pixel=image.getPixel(origin[0]+x0+x,origin[1]+y0)
                    check(android.graphics.Color.blue(pixel)-android.graphics.Color.red(pixel)>90) {
                        "Missing ink at "+x+" in "+name
                    }
                }
            } finally { image.recycle() }
        }
        checkInkV2()
        checkStaticPage()
        main { send(0,MotionEvent.ACTION_DOWN) }
        for(i in 1..240) {
            SystemClock.sleep(4)
            main { send(i,MotionEvent.ACTION_MOVE) }
        }
        main { check(visible.getBoolean(view)); check(page.strokes.isEmpty()) }
        capture("live")
        main {
            send(240,MotionEvent.ACTION_UP)
            val committed = page.strokes.single().points
            check(committed.size <= 242) { "Pen up resampled an entire stylus stroke" }
            check(kotlin.math.abs((committed.last().x - committed.first().x) * view.currentZoom - 360f) < .02f)
        }
        capture("committed")
        main { view.undo(); check(page.strokes.isEmpty()); view.redo(); check(page.strokes.size==1) }
        main {
            val ink = page.strokes.single()
            val mesh = checkNotNull(JetpackInkMeshCache.getOrBuild(ink))
            check(mesh === JetpackInkMeshCache.getOrBuild(ink))
            val decoded = JetpackInkMeshCache.toInkStroke(ink, mesh)
            check(kotlin.math.abs(decoded.points.first().x - ink.points.first().x) < .1f)
            check(JetpackInkMeshCache.getOrBuild(ink.copy(width = ink.width + 1f)) !== mesh)
            JetpackInkMeshCache.evict(ink.id)
            checkNotNull(JetpackInkMeshCache.getOrBuild(ink))
            send(0,MotionEvent.ACTION_DOWN)
            send(1,MotionEvent.ACTION_CANCEL)
            check(!visible.getBoolean(view) && page.strokes.size == 1)
        }
        repeat(50) {
            main { send(0,MotionEvent.ACTION_DOWN) }
            SystemClock.sleep(5)
            main { send(20,MotionEvent.ACTION_MOVE) }
            SystemClock.sleep(5)
            main { send(40,MotionEvent.ACTION_UP) }
        }
        SystemClock.sleep(1800)
        main {
            check(page.strokes.size == 51)
            check(JetpackInkMeshCache.enabled)
            check(page.strokes.none { view.jetpackInk?.awaiting(view, it) == true })
        }
        times.sort()
        return "240 injected MOVE events, handler median="+times[120]/1000+"us p95="+times[227]/1000+"us"
    } finally { main { activity.finish() } }
}

private fun checkInkV2() {
    val pen = InkStroke(tool=ToolType.PEN, color=-16777216, width=5f, nibStyle=PenNibStyle.BALLPOINT,
        points=MutableList(201) { StrokePoint(it.toFloat(), 100f, .7f, .25f) })
    for (grade in PencilGrade.entries) {
        val graphite = pen.copy(tool=ToolType.PENCIL, alpha=grade.alpha)
        checkNotNull(JetpackInkMeshCache.getOrBuild(graphite))
        check(JetpackInkBrushRegistry.key(graphite) == "pencil_" + grade.label.lowercase())
    }
    PenNibStyle.entries.forEach { checkNotNull(JetpackInkMeshCache.getOrBuild(pen.copy(nibStyle=it))) }
    val eraser = InkEraser(100f, 100f, 15f)
    check(eraser.erase(pen, EraserMode.STROKE)?.isEmpty() == true)
    val pieces = checkNotNull(eraser.erase(pen, EraserMode.PRECISION))
    check(pieces.size == 2 && pieces.all { it.hasCustomMesh })
    val page = NotePage(strokes=(pieces + pen).toMutableList())
    val compact = JetpackInkBridge.compact(page)
    check(compact.strokes.all { it.points.isEmpty() && it.inkInputsB64.isNotEmpty() })
    JetpackInkMeshCache.clear()
    val loaded = JetpackInkBridge.expand(compact)
    check(loaded == page)
    val gap = LassoRegion(listOf(StrokePoint(96f,96f), StrokePoint(104f,104f)), true)
    check(loaded.strokes.take(2).none { gap.hits(it) })
    check(gap.hits(loaded.strokes.last()))
    val left = loaded.strokes.minBy { it.points.last().x }
    val shifted = left.copy(points=left.points.mapTo(mutableListOf()) { it.copy(x=it.x*2+50,y=it.y*2) },
        width=left.width*2)
    check(LassoRegion(listOf(StrokePoint(80f,185f),StrokePoint(145f,185f),StrokePoint(110f,215f)),false).hits(shifted))
}
