package com.mathboard.nativeapp.feature.presentation

import android.app.Presentation
import android.graphics.*
import android.hardware.display.DisplayManager
import android.view.*
import android.widget.Toast

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp

import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.feature.reference.*
import kotlinx.coroutines.*

internal enum class Feed(val title: String) { BOARD("纯净画布"), SOURCE("左侧资料"), BOTH("资料 + 画布") }

internal class Studio {
    var choosing = false
    var open by mutableStateOf(false)
    var expanded by mutableStateOf(false)
    var previewLeft = 0f
    var previewRight = 0f
    var showNotes by mutableStateOf(false)
    lateinit var previewNote: suspend (String,Int) -> Bitmap
    var panel by mutableStateOf(false)
    var displays by mutableStateOf(emptyList<Display>())
    var feed by mutableStateOf(Feed.BOARD)
    var policy by mutableStateOf(ViewportPolicy.LOCK_FULL_PAGE)
    var frozen by mutableStateOf(false)
    var black by mutableStateOf(false)
    var live by mutableStateOf(false)
    var resolution by mutableStateOf("")
    var source by mutableStateOf<SourcePage?>(null)
        private set
    lateinit var board: MathBoardCanvasView
    lateinit var activity: android.content.Context
    private var scope: CoroutineScope? = null
    val pages = PdfPages()
    private var userWidth by mutableFloatStateOf(0f)
    val fraction get() = userWidth.takeIf { it>0f } ?: .5f
    val externalFraction get() = userWidth.takeIf { it>0f } ?: .4f
    val settings by lazy { com.mathboard.nativeapp.storage.SettingsRepository(activity) }
    private var folderOverride by mutableStateOf<Boolean?>(null)
    var folder: Boolean
        get() = folderOverride ?: settings.folder
        set(value) {
            folderOverride = value
            settings.folder = value
        }
    var resize: (Float)->Unit = {}
    fun adjust(value: Float) {
        userWidth = value.coerceIn(.28f,.52f)
        resize(fraction)
    }

    fun route(next: MathBoardCanvasView) {
        if (board === next) return
        board.onAudienceFrame = null
        board = next
        if (live) attachFrames()
        screen?.invalidate()
    }
    private fun attachFrames() {
        board.onAudienceFrame = { if (!black && !frozen && feed != Feed.SOURCE) screen?.postInvalidateOnAnimation() }
    }
    var recognize: (Bitmap)->Unit = {}
    private var monitor: ExternalDisplayMonitor? = null
    private var output: Presentation? = null
    private var screen: Audience? = null
    private var load: Job? = null
    private var image: Bitmap? = null
    fun retract() { expanded = false }
    fun start() {
        if(monitor != null) return
        if (scope == null) scope = MainScope()
        monitor = ExternalDisplayMonitor(activity.getSystemService(DisplayManager::class.java)) { list ->
            displays = list
            if (live && list.none { it.displayId == output?.display?.displayId }) disconnect()
        }.also { it.start() }
    }
    fun stop() {
        monitor?.close()
        monitor = null
        displays = emptyList()
        disconnect()
        scope?.cancel()
        scope = null
    }
    fun disconnect() {
        val old = output
        output = null
        if (::board.isInitialized) board.onAudienceFrame = null
        screen = null
        live = false
        load?.cancel()
        load = null
        image = null
        resolution = ""
        frozen = false
        black = false
        old?.dismiss()
    }
    fun select(page: SourcePage?) {
        if (source == page) return
        source = page
        refresh()
    }
    fun refresh() {
        load?.cancel()
        image = null
        screen?.invalidate()
        val page = source ?: return
        val v = screen ?: return
        if (feed == Feed.BOARD || frozen || black || v.width == 0) return
        load = scope?.launch {
            try {
                image = page.render(activity.contentResolver,maxOf(v.width,v.height).coerceAtMost(4096),pages=pages)
                v.invalidate()
            } catch (e: Exception) {
                if (isActive) Toast.makeText(activity,"投屏资料读取失败，请重新选择",Toast.LENGTH_SHORT).show()
            }
        }
    }
    fun show(mode: Feed, target: Display? = displays.firstOrNull()) {
        if (scope == null) scope = MainScope()
        if (frozen || target == null || !target.isValid || target.displayId == Display.DEFAULT_DISPLAY) return
        feed = mode
        if (!live) {
            try {
                val dialog = Presentation(activity,target)
                output = dialog
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
                dialog.setCancelable(false)
                dialog.window!!.apply {
                    addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                }
                screen = Audience(dialog.context)
                dialog.setContentView(screen!!)
                dialog.setOnDismissListener { if (output === dialog) disconnect() }
                dialog.show()
                dialog.window!!.setLayout(-1,-1)
                live = true
                attachFrames()
            } catch (e: RuntimeException) {
                disconnect()
                Toast.makeText(activity,"无法打开副屏，请检查连接",Toast.LENGTH_SHORT).show()
                return
            }
        }
        refresh()
        panel = false
    }
    private inner class Audience(context: android.content.Context): View(context) {
        private val frame = RenderNode("Audience")
        override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int) {
            resolution = "$w × $h"
            refresh()
        }
        override fun onDraw(c: Canvas) {
            c.drawColor(Color.BLACK)
            if (black) return
            if (!c.isHardwareAccelerated) {
                if (!frozen) paintScene(c)
                return
            }
            if (!frozen) {
                frame.setPosition(0,0,width,height)
                val recording = frame.beginRecording()
                try { paintScene(recording) } finally { frame.endRecording() }
            }
            if (frame.hasDisplayList()) c.drawRenderNode(frame)
        }
        private fun paintScene(c:Canvas) {
            c.drawColor(0xff121212.toInt())
            val split = if (feed == Feed.BOTH) width*.45f else 0f
            if (feed != Feed.BOARD) image?.let { b ->
                val w = if (split > 0) split-6 else width.toFloat()
                val k = minOf(w/b.width,height.toFloat()/b.height)
                val x = (w-k*b.width)/2
                val y = (height-k*b.height)/2
                c.drawBitmap(b,null,RectF(x,y,w-x,height-y),Paint(Paint.FILTER_BITMAP_FLAG))
            }
            if (feed != Feed.SOURCE) {
                c.save()
                c.clipRect(split,0f,width.toFloat(),height.toFloat())
                c.translate(split,0f)
                board.drawAudience(c,width-split,height.toFloat(),policy)
                c.restore()
            }
        }
    }
}
