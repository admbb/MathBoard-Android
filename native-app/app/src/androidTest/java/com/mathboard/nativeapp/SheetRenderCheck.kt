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
        val display = ctx.getSystemService(DisplayManager::class.java).createVirtualDisplay(
            "MathBoard UI test", 2120, 1280, 320, output.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        try {
            for (tool in listOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER, ToolType.ERASER, ToolType.LASER, ToolType.ARROW, null)) {
                lateinit var dialog: Presentation
                lateinit var owner: Owner
                lateinit var view: ComposeView
                val state = GeminiWorkspaceState()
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
                        GeminiComposeTheme(darkTheme = false) {
                            Surface {
                                if (tool != null) CanvasToolDock(state, actions)
                                else RustCalcSheet(state, actions)
                            }
                        }
                    }
                    dialog.setContentView(view)
                    dialog.show()
                }
                try {
                    runner.waitForIdleSync()
                    Thread.sleep(800)
                    fun snapshot(name: String) = main {
                        check(view.width > 0 && view.height > 0)
                        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                        view.draw(Canvas(bitmap))
                        File(ctx.cacheDir, "$name.png").outputStream().use {
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                        bitmap.recycle()
                    }
                    if (tool != null) check(state.activeToolSettingsTarget == tool) { "Bubble dismissed itself: $tool" }
                    val name = tool?.name ?: "math"
                    snapshot(name)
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
                } finally {
                    main {
                        dialog.dismiss()
                        owner.lifecycle.currentState = Lifecycle.State.DESTROYED
                    }
                }
            }
        } finally {
            display.release()
            output.close()
        }
    }
}
