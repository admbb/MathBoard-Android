package com.mathboard.nativeapp.geo

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import com.mathboard.nativeapp.rust.RustMathCore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 100% Offline Bundled GeoGebra 5.4 Engine Controller.
 * Owns a single persistent WebView served via WebViewAssetLoader so switching between
 * Docked / Floating / Minimized / Fullscreen modes in GeoGebraWindowHost NEVER reloads
 * GeoGebra or loses user constructions.
 */
class GeoGebraSidebarController(
    private val context: Context,
    private val onInsertPngToCanvas: (base64Png: String) -> Unit,
    private val onRequestImportGgb: () -> Unit,
    private val onRequestExportGgb: (base64Ggb: String) -> Unit,
    private val onOpenOfflineGeoFallback: () -> Unit,
    private val onRequestOpenWindow: () -> Unit = {},
    val editing: androidx.compose.runtime.MutableState<com.mathboard.nativeapp.model.GeoGebraCard?> = androidx.compose.runtime.mutableStateOf(null),
    private val onModeChanged: (String) -> Unit = {}
) {

    data class BuiltinTemplate(val key: String, val name: String, val category: String, val mode: String)
    data class CustomTemplate(val id: String, val name: String, val mode: String, val b64: String)

    val builtinTemplates = listOf(
        BuiltinTemplate("parabola", "二次函数动参数", "函数", "graphing"),
        BuiltinTemplate("trig", "三角函数振幅周期", "函数", "graphing"),
        BuiltinTemplate("tangent", "切线与导数动态演示", "微积分", "graphing"),
        BuiltinTemplate("area", "定积分曲边梯形面积", "微积分", "graphing"),
        BuiltinTemplate("circle", "单位圆与动点", "平几", "geometry"),
        BuiltinTemplate("triangle", "三角形动态构造", "平几", "geometry"),
        BuiltinTemplate("ellipse", "椭圆焦点与动点轨迹", "解几", "graphing"),
        BuiltinTemplate("solid", "空间正方体模型", "立几 3D", "3d"),
        BuiltinTemplate("cone", "空间圆锥模型", "立几 3D", "3d")
    )

    val modes = listOf(
        Triple("graphing", "函数绘图", "2D 函数图像、滑块参数、极值与积分"),
        Triple("geometry", "平面几何", "尺规作图、动点轨迹、圆与多边形"),
        Triple("3d", "三维立体 3D", "空间向量、立体几何、旋转体与截面"),
        Triple("classic", "经典全功能", "代数区 + 2D/3D + 表格 + 概率完整套")
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val templateStoreFile = File(context.filesDir, "mathboard_ggb_templates.json")
    private var webView: WebView? = null
    private var pendingCustomTemplateName: String? = null
    private val pendingJsQueue = mutableListOf<String>()
    private var pageReady = false

    var currentMode: String = "graphing"
        private set
    var darkTheme: Boolean = false

    private val assetLoader: WebViewAssetLoader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(): WebView {
        val existing = webView
        if (existing != null) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        val wv = WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    return assetLoader.shouldInterceptRequest(request.url)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pageReady = true
                    flushPendingJs()
                }
            }
            addJavascriptInterface(JsBridge(), "MathBoardGeoBridge")
            loadUrl("https://appassets.androidplatform.net/assets/geogebra/geogebra_host.html")
        }
        webView = wv
        return wv
    }

    fun exportPngToCanvas() {
        evalJs("window.MathBoardGeo && window.MathBoardGeo.exportPngToCanvas()")
    }

    fun exportGgb() {
        evalJs("window.MathBoardGeo && window.MathBoardGeo.exportGgbBase64('ggb_export')")
    }

    var cardRequest: (Boolean) -> Unit = {}
    var cardResponse: ((String, String) -> Unit)? = null
    private var session = 0L
    private var exportId = 0L
    var onPreview: (com.mathboard.nativeapp.model.GeoGebraCard, String) -> Unit = { _, _ -> }

    fun exitCard() {
        session++
        exportId++
        editing.value = null
        cardResponse = null
    }

    fun openCard(card: com.mathboard.nativeapp.model.GeoGebraCard, bytes: ByteArray) {
        session++
        exportId++
        editing.value = card
        onRequestOpenWindow()
        currentMode = card.appMode
        onModeChanged(currentMode)
        val data = Base64.encodeToString(bytes, Base64.NO_WRAP)
        evalJs("window.MathBoardGeo.loadGgbWithMode(${JSONObject.quote(currentMode)},'$data',${if (card.previewBase64.isBlank()) session else 0})")
    }

    fun exportCard(update: Boolean) {
        val tag = if (update) "ggb_card_update" else "ggb_card_insert"
        evalJs("window.MathBoardGeo.exportGgbAndPreview('${tag}_${++exportId}')")
    }

    fun requestImportGgb() {
        onRequestImportGgb()
    }

    fun openNativeGeoFallback() {
        onOpenOfflineGeoFallback()
    }

    fun setMode(mode: String) {
        exitCard()
        currentMode = mode
        onModeChanged(mode)
        evalJs("window.MathBoardGeo && window.MathBoardGeo.setMode(${JSONObject.quote(mode)})")
    }

    fun loadBuiltinTemplate(tpl: BuiltinTemplate) {
        exitCard()
        currentMode = tpl.mode
        onModeChanged(tpl.mode)
        evalJs(
            "window.MathBoardGeo && window.MathBoardGeo.loadBuiltinTemplate(${JSONObject.quote(tpl.key)}, ${JSONObject.quote(tpl.mode)})"
        )
    }

    fun loadCustomTemplate(tpl: CustomTemplate) {
        exitCard()
        currentMode = tpl.mode
        onModeChanged(tpl.mode)
        evalJs("window.MathBoardGeo && window.MathBoardGeo.loadGgbWithMode(${JSONObject.quote(tpl.mode)}, ${JSONObject.quote(tpl.b64)})")
    }

    fun saveCustomTemplate(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        pendingCustomTemplateName = clean
        evalJs("window.MathBoardGeo && window.MathBoardGeo.exportGgbBase64('ggb_save_tpl')")
    }

    fun deleteCustomTemplate(id: String): List<CustomTemplate> {
        val list = loadCustomTemplates().filterNot { it.id == id }
        writeCustomTemplates(list)
        return list
    }

    fun sendLatexToGeoGebra(latex: String) {
        val converted = RustMathCore.latexToGeoGebra(latex)
        converted.onSuccess { cmds ->
            onRequestOpenWindow()
            val joined = JSONObject.quote(cmds.joinToString("\n"))
            evalJs("window.MathBoardGeo && window.MathBoardGeo.evalCommands($joined)")
            Toast.makeText(context, "已转换并发送到离线 GeoGebra", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(context, "公式转换失败：${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun loadGgbBytes(bytes: ByteArray, mode: String) {
        exitCard()
        currentMode = mode
        onModeChanged(mode)
        onRequestOpenWindow()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        evalJs("window.MathBoardGeo && window.MathBoardGeo.loadGgbWithMode(${JSONObject.quote(mode)}, ${JSONObject.quote(b64)})")
    }

    fun loadCustomTemplates(): List<CustomTemplate> {
        if (!templateStoreFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(templateStoreFile.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CustomTemplate(
                    o.getString("id"),
                    o.getString("name"),
                    o.optString("mode", "graphing"),
                    o.getString("b64")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCustomTemplateRecord(name: String, b64: String) {
        val list = loadCustomTemplates().toMutableList()
        list.add(0, CustomTemplate(UUID.randomUUID().toString(), name, currentMode, b64))
        writeCustomTemplates(list)
    }

    private fun writeCustomTemplates(list: List<CustomTemplate>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("mode", it.mode).put("b64", it.b64))
        }
        templateStoreFile.writeText(arr.toString())
    }

    private fun evalJs(js: String) {
        mainHandler.post {
            val wv = webView
            if (wv == null || !pageReady) {
                pendingJsQueue.add(js)
                if (wv == null) getOrCreateWebView()
            } else {
                wv.evaluateJavascript(js, null)
            }
        }
    }

    private fun flushPendingJs() {
        val wv = webView ?: return
        if (pendingJsQueue.isEmpty()) return
        val copy = pendingJsQueue.toList()
        pendingJsQueue.clear()
        copy.forEach { js ->
            wv.evaluateJavascript(js, null)
        }
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun onEvent(type: String, payload: String) {
            mainHandler.post {
                when (type) {
                    "ggb_card_update_$exportId", "ggb_card_insert_$exportId" ->
                        cardResponse?.invoke(type.substringBeforeLast('_'),payload)
                    "card_preview_$session" -> editing.value?.let { onPreview(it,payload) }
                    "png" -> {
                        onInsertPngToCanvas(payload)
                        Toast.makeText(context, "已将高清 GeoGebra 图像插入画布", Toast.LENGTH_SHORT).show()
                    }
                    "ggb_export" -> {
                        if (payload.isNotBlank()) onRequestExportGgb(payload)
                    }
                    "ggb_save_tpl" -> {
                        val name = pendingCustomTemplateName ?: "自定义模板"
                        pendingCustomTemplateName = null
                        if (payload.isNotBlank()) {
                            saveCustomTemplateRecord(name, payload)
                            Toast.makeText(context, "已保存模板：$name", Toast.LENGTH_SHORT).show()
                        }
                    }
                    "toast" -> Toast.makeText(context, payload, Toast.LENGTH_SHORT).show()
                    "error" -> { cardResponse = null; Toast.makeText(context, payload, Toast.LENGTH_LONG).show() }
                }
            }
        }
    }
}
