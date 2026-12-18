package com.mathboard.nativeapp

import android.app.Instrumentation
import android.app.Presentation
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import android.view.MotionEvent
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.ui.gemini.*
import java.io.File
import com.mathboard.nativeapp.feature.reference.*
import com.mathboard.nativeapp.feature.presentation.*
import kotlinx.coroutines.*

/** Render only the test process's own Compose views on a private display. No screen capture permission. */
internal class SheetRenderCheck(private val runner: Instrumentation) {
    private class Owner : SavedStateRegistryOwner, OnBackPressedDispatcherOwner {
        override val onBackPressedDispatcher = OnBackPressedDispatcher()
        override val lifecycle = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)
        override val savedStateRegistry get() = controller.savedStateRegistry
        init {
            controller.performRestore(null)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
    }

    private fun main(block: () -> Unit) {
        var error: Throwable? = null
        runner.runOnMainSync { error = runCatching(block).exceptionOrNull() }
        error?.let { throw it }
    }

    fun run() {
        val ctx = runner.targetContext
        val output = ImageReader.newInstance(2120, 1280, PixelFormat.RGBA_8888, 3)
        // Drain the virtual display even when a snapshot isn't being requested.
        output.setOnImageAvailableListener({ it.acquireLatestImage()?.close() },
            android.os.Handler(android.os.Looper.getMainLooper()))
        val display = ctx.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "MathBoard UI test", 2120, 1280, 320, output.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        val prefs = ctx.getSharedPreferences("canvas_tools", 0)
        val saved = prefs.getString("dock_edge", null)
        prefs.edit().putString("dock_edge", "BOTTOM").apply()
        try {
            for (tool in listOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER, ToolType.ERASER, ToolType.LASER, ToolType.ARROW, ToolType.LASSO, null)) {
                lateinit var dialog: Presentation
                lateinit var owner: Owner
                lateinit var view: ComposeView
                lateinit var frame: FrameLayout
                val state = GeminiWorkspaceState()
                val settings = mutableStateOf(false)
                state.canvasMode = CanvasMode.A4_PAGED
                main {
                    dialog = Presentation(ctx, display.display)
                    owner = Owner()
                    val decor = dialog.window!!.decorView
                    decor.setViewTreeLifecycleOwner(owner)
                    decor.setViewTreeOnBackPressedDispatcherOwner(owner)
                    decor.setViewTreeSavedStateRegistryOwner(owner)
                    view = ComposeView(dialog.context)
                    val actions = MainActivity()
                    if (tool != null) {
                        state.activeTool = tool
                        state.activeToolSettingsTarget = tool
                    }
                    view.setContent {
                        GeminiComposeTheme(darkTheme = tool == ToolType.LASSO) {
                            Box(Modifier.fillMaxSize()) {
                                if (settings.value) NotebookSettings(state, actions)
                                else if (tool != null) Box(Modifier.fillMaxSize()) {
                                    Box(Modifier.padding(14.dp, 10.dp)) { GeminiTopBar(state, actions) }
                                    CanvasToolDock(state, actions)
                                    BrushWheel(state, actions)
                                    QuickActionWheel(state, actions)
                                    androidx.compose.runtime.CompositionLocalProvider(
                                        androidx.activity.compose.LocalActivityResultRegistryOwner provides actions
                                    ) { DeskOverlay(state) }
                                } else RustCalcSheet(state, actions)
                            }
                        }
                    }
                    frame = FrameLayout(dialog.context)
                    val canvas = MathBoardCanvasView(dialog.context)
                    canvas.bindDocument(NotebookDoc())
                    frame.addView(canvas)
                    frame.addView(view)
                    dialog.setContentView(frame)
                    canvas.post { state.zoomPercent = (canvas.currentZoom * 100).toInt() }
                    dialog.show()
                }
                try {
                    runner.waitForIdleSync()
                    Thread.sleep(800)
                    fun snapshot(name: String) = main {
                        check(view.width > 0 && view.height > 0)
                        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                        // Draw the board directly to bypass FrameLayout's stale software snapshot of the hardware layer.
                        val target=Canvas(bitmap)
                        frame.getChildAt(0).draw(target)
                        view.draw(target)
                        if(name=="reference") check(bitmap.getPixel(1000,500)==bitmap.getPixel(1900,500)
                            && bitmap.getPixel(1450,500)!=bitmap.getPixel(1900,500)) { "Page left edge hidden under panel" }
                        File(ctx.cacheDir, "$name.png").outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                        bitmap.recycle()
                    }
                    if (tool != null) check(state.activeToolSettingsTarget == tool) { "Bubble dismissed itself: $tool" }
                    val name = tool?.name ?: "math"
                    snapshot(name)
                    if (tool == ToolType.PEN) {
                        main {
                            state.quickWheelExpanded = true
                            state.wheelExpanded = true
                            state.activeToolSettingsTarget = null
                            state.activeColor = 0xff1d4ed8.toInt()
                        }
                        Thread.sleep(500)
                        val savedPin = prefs.getBoolean("quick_wheel_pinned", false)
                        main { state.quickWheelPinned = true }
                        Thread.sleep(150)
                        snapshot("quick-wheel")
                        main {
                            val d = view.resources.displayMetrics.density
                            fun tap(left: Float, dy: Float): Boolean {
                                val t = android.os.SystemClock.uptimeMillis()
                                fun send(a: Int): Boolean {
                                    val e = MotionEvent.obtain(t,t+a,a,view.width-left*d,view.height/2f+dy*d,0)
                                    return view.dispatchTouchEvent(e).also { e.recycle() }
                                }
                                val hit = send(MotionEvent.ACTION_DOWN)
                                if (hit) send(MotionEvent.ACTION_UP)
                                return hit
                            }
                            check(!tap(182f,-156f) && !tap(182f,156f)) { "Wheel blocked transparent corners" }
                            try {
                                check(tap(12f,0f) && !state.quickWheelExpanded && !state.quickWheelPinned) { "Collapse tab failed" }
                            } finally { prefs.edit().putBoolean("quick_wheel_pinned", savedPin).apply() }
                        }
                        Thread.sleep(500)
                        main { state.quickWheelExpanded = false; state.wheelExpanded = false }
                    }
                    main {
                        if (tool == null) {
                            val time = android.os.SystemClock.uptimeMillis()
                            for (action in 0..1) {
                                val event = android.view.MotionEvent.obtain(time, time + action * 60L,
                                    action, 370f, 1374f, 0)
                                try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                            }
                        } else {
                            state.activeWidth = 13f
                            state.highlighterStraight = true
                            state.laserRadius = 30f
                            state.doubleArrow = true
                            state.eraserRadius = 64f
                        }
                    }
                    Thread.sleep(500)
                    snapshot(name + "-changed")
                    if (tool == ToolType.PEN) {
                        // 1060 x 640 dp on the private display. Move the actual handle through all edges.
                        fun drag(x: Float, y: Float, toX: Float, toY: Float, edge: String) {
                            val start = android.os.SystemClock.uptimeMillis()
                            for (i in 0..9) {
                                main {
                                    val t = minOf(i, 8) / 8f
                                    val event = MotionEvent.obtain(start, android.os.SystemClock.uptimeMillis(),
                                        when (i) { 0 -> MotionEvent.ACTION_DOWN; 9 -> MotionEvent.ACTION_UP; else -> MotionEvent.ACTION_MOVE },
                                        x + (toX - x) * t, y + (toY - y) * t, 0)
                                    try { check(view.dispatchTouchEvent(event)) } finally { event.recycle() }
                                }
                                Thread.sleep(40)
                            }
                            check(prefs.getString("dock_edge", null) == edge) { "Failed drag to $edge" }
                            Thread.sleep(320)
                            main { check(state.activeToolSettingsTarget == null) }
                            snapshot("before-$edge")
                            val (px, py) = when (edge) {
                                "TOP" -> 700f to 70f
                                "LEFT" -> 70f to 390f
                                "RIGHT" -> 2050f to 375f
                                else -> 721f to 1210f
                            }
                            main {
                                val now = android.os.SystemClock.uptimeMillis()
                                for (action in 0..1) {
                                    val event = MotionEvent.obtain(now, now + action * 30L, action, px, py, 0)
                                    try { check(view.dispatchTouchEvent(event)) } finally { event.recycle() }
                                }
                            }
                            Thread.sleep(240)
                            snapshot("dock-$edge")
                            check(state.activeToolSettingsTarget == tool) { "Failed to open bubble at $edge" }
                        }
                        drag(467f, 1210f, 56f, 610f, "LEFT")
                        drag(70f, 172f, 1060f, 150f, "TOP")
                        drag(447f, 70f, 2060f, 650f, "RIGHT")
                        drag(2050f, 172f, 1040f, 1230f, "BOTTOM")
                        main { state.activeToolSettingsTarget = null }
                        Thread.sleep(150)
                        snapshot("workspace")
                        val sample = File(ctx.cacheDir,"reference-test.pdf")
                        val pdf = android.graphics.pdf.PdfDocument()
                        try {
                            repeat(3) { i ->
                                val p = pdf.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(540,720,i+1).create())
                                p.canvas.drawText("y = x² + ${i+1}",70f,135f,android.graphics.Paint().apply { textSize=36f })
                                pdf.finishPage(p)
                            }
                            sample.outputStream().use { pdf.writeTo(it) }
                        } finally { pdf.close() }
                        val uri = android.net.Uri.fromFile(sample)
                        val clip = runBlocking { SourcePage(uri,0).render(ctx.contentResolver,2048,NormalizedRegion(0f,0f,.5f,.25f),true,true) }
                        check(clip.width==1125 && clip.height==750 && clip.getPixel(0,0)==0)
                        val ref = ctx.getSharedPreferences("references",0)
                        val old = ref.getString("pdf",null)
                        val folder = ref.getBoolean("folder",false)
                        val treeOld = ref.getString("tree",null)
                        val tree = android.provider.DocumentsContract.buildTreeDocumentUri(ctx.packageName+".referencecheck","sample")
                        val rows = runBlocking { scanReferenceFolder(ctx.contentResolver,tree) }
                        check(rows.size==200 && rows[1].name=="题2.png")
                        val sampleImage = runBlocking { SourcePage(rows.first().uri).render(ctx.contentResolver,2048,NormalizedRegion(0f,0f,.5f,.5f)) }
                        check(sampleImage.width==760 && sampleImage.height==460)
                        val scope = MainScope()
                        try {
                            ref.edit().putString("pdf",uri.toString()).putBoolean("folder",false).apply()
                            main {
                                state.desk.activity=ctx
                                state.desk.scope=scope
                                state.desk.board=frame.getChildAt(0) as MathBoardCanvasView
                                state.desk.open=true
                                state.desk.expanded=true
                            }
                            Thread.sleep(950)
                            snapshot("reference")
                            check(state.desk.source?.pdfIndex==0)
                            val receiver = ImageReader.newInstance(1280,720,PixelFormat.RGBA_8888,4)
                            var latest: Bitmap? = null
                            receiver.setOnImageAvailableListener({ reader ->
                                reader.acquireLatestImage()?.use { img ->
                                    val plane=img.planes[0]
                                    latest=Bitmap.createBitmap(plane.rowStride/4,720,Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(plane.buffer) }
                                }
                            }, android.os.Handler(android.os.Looper.getMainLooper()))
                            val second = ctx.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                                "Audience check",1280,720,240,receiver.surface,DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
                            try {
                                main {
                                    state.desk.displays=listOf(second.display)
                                    state.desk.show(Feed.BOTH,second.display)
                                    state.desk.panel=true
                                }
                                Thread.sleep(800)
                                check(state.desk.live && state.desk.resolution.isNotBlank())
                                snapshot("cast-controls")
                                val before = requireNotNull(latest)
                                File(ctx.cacheDir,"audience.png").outputStream().use { before.compress(Bitmap.CompressFormat.PNG,100,it) }
                                check(before.getPixel(260,360)!=android.graphics.Color.BLACK)
                                main { state.desk.frozen=true; state.desk.select(SourcePage(uri,1)) }
                                Thread.sleep(150)
                                check(before.sameAs(latest))
                                main { state.desk.black=true; state.desk.refresh() }
                                Thread.sleep(150)
                                check(latest!!.getPixel(260,360)==android.graphics.Color.BLACK)
                                main { state.desk.black=false; state.desk.frozen=false; state.desk.show(Feed.BOARD,second.display) }
                                Thread.sleep(200)
                            } finally {
                                main { state.desk.disconnect(); state.desk.panel=false }
                                second.release()
                                receiver.close()
                            }
                            main { state.desk.open=false }
                            Thread.sleep(300)
                            ref.edit().putString("tree",tree.toString()).putBoolean("folder",true).apply()
                            main { state.desk.open=true; state.desk.expanded=true }
                            Thread.sleep(1000)
                            check(state.desk.source?.uri==rows.first().uri)
                            snapshot("gallery")
                        } finally {
                            main { state.desk.open=false; state.desk.retract() }
                            scope.cancel()
                            ref.edit().putString("pdf",old).putString("tree",treeOld).putBoolean("folder",folder).apply()
                        }
                        main { settings.value = true }
                        Thread.sleep(600)
                        snapshot("notebook-settings")
                    }
                } finally {
                    main {
                        dialog.dismiss()
                        owner.lifecycle.currentState = Lifecycle.State.DESTROYED
                    }
                }
            }
        } finally {
            prefs.edit().putString("dock_edge", saved).apply()
            display.release()
            output.close()
        }
    }
}
