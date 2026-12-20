package com.mathboard.nativeapp

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import com.mathboard.nativeapp.model.*
import java.io.File
import kotlin.math.*

internal fun Instrumentation.checkHandlesAndModels(mode: String): String {
    check(targetContext.packageName.endsWith(".debug.inktest"))
    val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    waitForIdleSync()
    SystemClock.sleep(750)
    val board = activity.canvasView
    fun main(block: () -> Unit) {
        var error: Throwable? = null
        runOnMainSync { error = runCatching(block).exceptionOrNull() }
        error?.let { throw it }
    }
    fun send(x: Float, y: Float, action: Int) {
        val t = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(t,t,action,1,
            arrayOf(MotionEvent.PointerProperties().apply { id=0;toolType=MotionEvent.TOOL_TYPE_STYLUS }),
            arrayOf(MotionEvent.PointerCoords().apply { this.x=x; this.y=y;pressure=.8f }),
            0,0,1f,1f,0,0,InputDevice.SOURCE_STYLUS,0)
        try { check(board.onTouchEvent(event)) } finally { event.recycle() }
    }
    val client = activity.ocrClient
    val ids = listOf("test-one", "test-two", "test-three")
    try {
        if (mode == "restore") {
            check(client.getModel("gemini") == ids[1])
            check(client.modelIds("gemini").containsAll(ids))
            check(client.modelIds("doubao").none { it in ids })
            main {
                client.selectModel("gemini", ids - ids[1], ids[1])
                check(client.getModel("gemini") !in ids)
                check(ids[1] !in client.modelIds("gemini"))
            }
            return "Model selection survived process restart, provider isolation and removal OK"
        }
        val page = NotePage()
        val book = NotebookDoc(pages=mutableListOf(page))
        val x = board.width/2f
        val y = board.height/2f
        main {
            client.selectModel("gemini", ids + ids, ids[1])
            check(client.modelIds("gemini").count { it in ids } == ids.size)
            activity.currentDoc = book
            board.bindDocument(book)
            board.activeTool = ToolType.PEN
            board.activeWidth = 6f
            send(x-95,y+20,0)
            for(i in -94..94) send(x+i, y+22*sin(i/20f),2)
            send(x+95,y-20,1)
        }
        SystemClock.sleep(500)
        main {
            check(page.strokes.size==1)
            board.activeTool=ToolType.LASSO
            board.lassoMode=LassoMode.FREE
            for(i in 0..128) {
                val a=i*PI/64
                send(x+155*cos(a).toFloat(), y+82*sin(a).toFloat(), when(i) {0->0;128->1;else->2})
            }
            check(board.hasSelection())
        }
        SystemClock.sleep(400)
        val image = checkNotNull(uiAutomation.takeScreenshot())
        File(targetContext.cacheDir,"handles.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        image.recycle()
        main {
            val w = page.strokes.single().width
            send(x+110,y+58,0)
            send(x+135,y+71,2)
            send(x+135,y+71,1)
            check(page.strokes.single().width > w)
        }
        SystemClock.sleep(650)
        return "Freehand selection and resize OK, multiple IDs saved"
    } finally { main { activity.finish() } }
}
