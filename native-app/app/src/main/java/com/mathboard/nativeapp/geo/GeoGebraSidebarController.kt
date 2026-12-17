package com.mathboard.nativeapp.geo

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import com.mathboard.nativeapp.rust.RustMathCore
import com.mathboard.nativeapp.ui.NotabilityModals
import com.mathboard.nativeapp.ui.NotabilityTokens
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 100% Offline Bundled GeoGebra Split Sidebar for SM-X620 (13.1" landscape).
 * Serves the official GeoGebra 5.4 HTML5/web3d engine directly from APK assets via
 * androidx.webkit.WebViewAssetLoader (zero network dependency, 2D + 3D + Graphing + Classic).
 * Isolated from the 100% pure native Kotlin + Rust canvas: lazily initialized on demand.
 */
class GeoGebraSidebarController(
    private val context: Context,
    private val onInsertPngToCanvas: (base64Png: String) -> Unit,
    private val onRequestImportGgb: () -> Unit,
    private val onRequestExportGgb: (base64Ggb: String) -> Unit,
    private val onOpenOfflineGeoFallback: () -> Unit
) {

    data class BuiltinTemplate(val key: String, val name: String, val category: String, val mode: String)
    data class CustomTemplate(val id: String, val name: String, val mode: String, val b64: String)

    private val builtinTemplates = listOf(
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

    private val templateStoreFile = File(context.filesDir, "mathboard_ggb_templates.json")
    private var panelContainer: LinearLayout? = null
    private var webViewContainer: FrameLayout? = null
    private var webView: WebView? = null
    private var isExpandedFull: Boolean = false
    private var currentMode: String = "graphing"
    private var pendingCustomTemplateName: String? = null
    var darkTheme: Boolean = false

    private val assetLoader: WebViewAssetLoader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    val isVisible: Boolean
        get() = panelContainer?.visibility == View.VISIBLE

    fun attachTo(root: FrameLayout) {
        if (panelContainer != null) return
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                setStroke(dp(1), Color.parseColor("#D1D5DB"))
            }
            elevation = dp(12).toFloat()
            layoutParams = FrameLayout.LayoutParams(
                computeSidebarWidth(),
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.END
            )
        }

        // Top compact iOS-style pill toolbar
        val barScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#F5F6F8"))
        }
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

        bar.addView(makeBtn("插入画布", primary = true) {
            evalJs("window.MathBoardGeo && window.MathBoardGeo.exportPngToCanvas()")
        })
        bar.addView(makeBtn("模板库") { showTemplatesDialog() })
        bar.addView(makeBtn("切换模式") { showModeDialog() })
        bar.addView(makeBtn("导入.ggb") { onRequestImportGgb() })
        bar.addView(makeBtn("导出.ggb") {
            evalJs("window.MathBoardGeo && window.MathBoardGeo.exportGgbBase64('ggb_export')")
        })
        bar.addView(makeBtn("存为模板") { promptSaveCustomTemplate() })
        bar.addView(makeBtn("原生几何") { onOpenOfflineGeoFallback() })
        bar.addView(makeBtn("全屏/分屏") { toggleFullWidth() })
        bar.addView(makeBtn("关闭") { hide() })

        barScroll.addView(bar)
        panel.addView(barScroll)

        // Hairline divider
        panel.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
            setBackgroundColor(Color.parseColor("#E5E7EB"))
        })

        val webWrap = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        panel.addView(webWrap)

        panelContainer = panel
        webViewContainer = webWrap
        root.addView(panel)
    }

    fun applyTopBottomInsets(topInset: Int, bottomInset: Int) {
        panelContainer?.setPadding(0, topInset, 0, bottomInset)
    }

    fun show() {
        ensureWebViewInitialized()
        panelContainer?.visibility = View.VISIBLE
        panelContainer?.bringToFront()
        updatePanelWidth()
    }

    fun hide() {
        panelContainer?.visibility = View.GONE
    }

    fun toggle() {
        if (isVisible) hide() else show()
    }

    fun sendLatexToGeoGebra(latex: String) {
        val converted = RustMathCore.latexToGeoGebra(latex)
        converted.onSuccess { cmds ->
            show()
            val joined = JSONObject.quote(cmds.joinToString("\n"))
            evalJs("window.MathBoardGeo && window.MathBoardGeo.evalCommands($joined)")
            Toast.makeText(context, "已通过 Rust 引擎转换并发送到离线 GeoGebra", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(context, "公式转换失败：${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun loadGgbBytes(bytes: ByteArray) {
        show()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        evalJs("window.MathBoardGeo && window.MathBoardGeo.loadGgbBase64(${JSONObject.quote(b64)})")
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebViewInitialized() {
        if (webView != null) return
        val wv = WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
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
            }
            addJavascriptInterface(JsBridge(), "MathBoardGeoBridge")
            loadUrl("https://appassets.androidplatform.net/assets/geogebra/geogebra_host.html")
        }
        webView = wv
        webViewContainer?.addView(wv)
    }

    private fun evalJs(js: String) {
        webView?.post { webView?.evaluateJavascript(js, null) }
    }

    private fun toggleFullWidth() {
        isExpandedFull = !isExpandedFull
        updatePanelWidth()
    }

    private fun computeSidebarWidth(): Int {
        val screenW = context.resources.displayMetrics.widthPixels
        return if (isExpandedFull) screenW else (screenW * 0.48f).toInt().coerceAtLeast(dp(380))
    }

    private fun updatePanelWidth() {
        val panel = panelContainer ?: return
        val lp = panel.layoutParams as FrameLayout.LayoutParams
        lp.width = computeSidebarWidth()
        panel.layoutParams = lp
    }

    private fun showModeDialog() {
        val modes = listOf(
            Triple("graphing", "函数绘图", "2D 函数图像、滑块参数、极值与积分"),
            Triple("geometry", "平面几何", "尺规作图、动点轨迹、圆与多边形"),
            Triple("3d", "三维立体 3D", "空间向量、立体几何、旋转体与截面"),
            Triple("classic", "经典全功能 Classic", "代数区 + 2D/3D + 表格 + 概率完整套")
        )
        NotabilityModals.showSelectionSheet(
            context = context,
            dark = darkTheme,
            title = "切换离线 GeoGebra 模式",
            subtitle = "全部 4 种引擎均已内置离线运行，无需联网",
            items = modes.map { (key, title, desc) ->
                NotabilityModals.SelectionItem(
                    title = title,
                    subtitle = desc,
                    badge = key.uppercase(),
                    selected = key == currentMode
                )
            }
        ) { which ->
            currentMode = modes[which].first
            evalJs("window.MathBoardGeo && window.MathBoardGeo.setMode(${JSONObject.quote(currentMode)})")
        }
    }

    private fun showTemplatesDialog() {
        val custom = loadCustomTemplates()
        val items = mutableListOf<NotabilityModals.SelectionItem>()
        builtinTemplates.forEach {
            items.add(NotabilityModals.SelectionItem(title = it.name, subtitle = "模式：${it.mode}", badge = it.category))
        }
        custom.forEach {
            items.add(NotabilityModals.SelectionItem(title = it.name, subtitle = "我的本地模板", badge = "★ 自建"))
        }

        NotabilityModals.showSelectionSheet(
            context = context,
            dark = darkTheme,
            title = "GeoGebra 教学模板库",
            subtitle = "内置 9 套高频 K-12 教学模板 + 我的模板 ${custom.size} 套",
            items = items
        ) { which ->
            if (which < builtinTemplates.size) {
                val tpl = builtinTemplates[which]
                currentMode = tpl.mode
                evalJs(
                    "window.MathBoardGeo && window.MathBoardGeo.loadBuiltinTemplate(${JSONObject.quote(tpl.key)}, ${JSONObject.quote(tpl.mode)})"
                )
            } else {
                val ct = custom[which - builtinTemplates.size]
                evalJs("window.MathBoardGeo && window.MathBoardGeo.loadGgbBase64(${JSONObject.quote(ct.b64)})")
            }
        }
    }

    private fun promptSaveCustomTemplate() {
        lateinit var input: android.widget.EditText
        NotabilityModals.showModal(
            context = context,
            dark = darkTheme,
            title = "保存为本地模板",
            subtitle = "下次可在模板库一键调用当前 GeoGebra 构造",
            widthDp = 420,
            bodyBuilder = { _, body ->
                input = NotabilityModals.createStyledInput(context, darkTheme, "例如：圆锥曲线切线动态模板", minLinesCount = 1)
                body.addView(input)
            },
            actionsBuilder = { dialog, bar ->
                bar.addView(NotabilityModals.createSecondaryButton(context, darkTheme, "取消") { dialog.dismiss() })
                bar.addView(NotabilityModals.createPrimaryButton(context, "保存模板") {
                    val name = input.text.toString().trim()
                    if (name.isNotEmpty()) {
                        pendingCustomTemplateName = name
                        evalJs("window.MathBoardGeo && window.MathBoardGeo.exportGgbBase64('ggb_save_tpl')")
                        dialog.dismiss()
                    }
                })
            }
        )
    }

    private fun loadCustomTemplates(): List<CustomTemplate> {
        if (!templateStoreFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(templateStoreFile.readText())
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CustomTemplate(o.getString("id"), o.getString("name"), o.optString("mode", "graphing"), o.getString("b64"))
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCustomTemplateRecord(name: String, b64: String) {
        val list = loadCustomTemplates().toMutableList()
        list.add(0, CustomTemplate(UUID.randomUUID().toString(), name, currentMode, b64))
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("mode", it.mode).put("b64", it.b64))
        }
        templateStoreFile.writeText(arr.toString())
    }

    private inner class JsBridge {
        @JavascriptInterface
        fun onEvent(type: String, payload: String) {
            panelContainer?.post {
                when (type) {
                    "png" -> {
                        onInsertPngToCanvas(payload)
                        Toast.makeText(context, "已将高清 GeoGebra 图像插入原生画布", Toast.LENGTH_SHORT).show()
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
                    "error" -> Toast.makeText(context, payload, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun makeBtn(label: String, primary: Boolean = false, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, if (primary) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(if (primary) Color.WHITE else Color.parseColor("#1C1C1E"))
            setPadding(dp(11), dp(6), dp(11), dp(6))
            background = NotabilityTokens.pillBg(
                fill = if (primary) Color.parseColor("#0071EC") else Color.WHITE,
                stroke = if (primary) Color.TRANSPARENT else Color.parseColor("#D1D5DB"),
                radiusPx = dp(13).toFloat(),
                strokePx = if (primary) 0 else dp(1).coerceAtLeast(1)
            )
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            setOnClickListener { onClick() }
        }
    }

    private fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()
}
