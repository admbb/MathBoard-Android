package com.mathboard.nativeapp.ui.gemini

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.webkit.*
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.core.readBytes
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.net.URLConnection

private fun missing() = WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
    emptyMap(), ByteArrayInputStream(byteArrayOf()))

internal class CourseBrowser(
    private val deck: CourseDeck, packages: CoursePackages,
    private val report: (String) -> Unit
) : WebViewClient() {
    private val assets = if (!deck.offline) null else WebViewAssetLoader.Builder()
        .setDomain(Uri.parse(deck.origin).host.orEmpty())
        .addPathHandler("/") { path ->
            val file = packages.resource(deck, path) ?: return@addPathHandler missing()
            val mime = when (file.extension.lowercase()) {
                "js", "mjs" -> "text/javascript"
                "css" -> "text/css"
                "wasm" -> "application/wasm"
                "svg" -> "image/svg+xml"
                "woff2" -> "font/woff2"
                "json" -> "application/json"
                else -> URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
            }
            WebResourceResponse(mime, null, 200, "OK", mapOf(
                "Content-Security-Policy" to "default-src 'self' 'unsafe-inline' 'unsafe-eval' blob: data:; object-src 'none'; base-uri 'self'",
                "Referrer-Policy" to "no-referrer"
            ), file.inputStream())
        }.build()

    // Only the selected private IPv4 origin is proxied. Keep global cleartext traffic disabled.
    private val client = if (!deck.lan) null else HttpClient(CIO) {
        followRedirects = false
        install(HttpTimeout) { connectTimeoutMillis = 5000; socketTimeoutMillis = 15000; requestTimeoutMillis = 30000 }
    }

    fun close() { client?.close() }

    private fun allowed(url: Uri) = url.scheme == "https" &&
        if (deck.origin.isEmpty()) url.host?.endsWith(".invalid") == false
        else url.toString().startsWith(deck.origin + "/")

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = !allowed(request.url)

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (!allowed(url)) return missing()
        if (deck.origin.isEmpty()) return null
        if (request.method != "GET") return missing()
        return runCatching {
            assets?.shouldInterceptRequest(url) ?: local(url)
        }.getOrElse { missing() }
    }

    private fun local(url: Uri): WebResourceResponse {
        val http = client ?: return missing()
        val target = "http://" + Uri.parse(deck.address).authority + url.toString().removePrefix(deck.origin)
        return runBlocking {
            http.prepareGet(target).execute { response ->
                if (response.status.value != 200) return@execute missing()
                // Do not buffer an unbounded response from a classroom server.
                val limit = 24L * 1024 * 1024
                val packet = response.bodyAsChannel().readRemaining(limit + 1)
                if (packet.remaining > limit) {
                    packet.release()
                    return@execute missing()
                }
                val type = response.headers["Content-Type"]?.substringBefore(';') ?: "application/octet-stream"
                WebResourceResponse(type, null, 200, "OK", mapOf("Cache-Control" to "no-store"),
                    ByteArrayInputStream(packet.readBytes()))
            }
        }
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) report("无法打开课件，请检查链接和网络")
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, error: WebResourceResponse) {
        if (request.isForMainFrame) report("课件加载失败，请检查地址或重新导入")
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun create(context: Context) = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.javaScriptCanOpenWindowsAutomatically = false
        webViewClient = this@CourseBrowser
        loadUrl(deck.url)
    }
}

internal fun WebView.slideKey(code: String) {
    val key = if (code == "KeyO") "o" else code
    evaluateJavascript("""
        (function(){
          const opts={key:'$key',code:'$code',bubbles:true,cancelable:true};
          document.body.dispatchEvent(new KeyboardEvent('keydown',opts));
          setTimeout(()=>document.body.dispatchEvent(new KeyboardEvent('keyup',opts)),45);
        })()
    """.trimIndent(), null)
}

internal fun WebView.snapshot(insert: (Bitmap) -> Unit) {
    // Exclude Slidev letterboxing and controls when a full stage is visible.
    evaluateJavascript("""
        (function(){
          for (const el of document.querySelectorAll('.slidev-slide-content')) {
            const r = el.getBoundingClientRect();
            if (r.width > innerWidth*.45 && r.height > innerHeight*.2 &&
                r.left >= -1 && r.top >= -1 && r.right <= innerWidth+1 && r.bottom <= innerHeight+1)
              return [r.left/innerWidth, r.top/innerHeight, r.right/innerWidth, r.bottom/innerHeight];
          }
          return null;
        })()
    """.trimIndent()) { raw ->
        if (!isAttachedToWindow) return@evaluateJavascript
        val crop = runCatching {
            val coords = org.json.JSONArray(raw)
            fun edge(i: Int) = coords.getDouble(i).coerceIn(0.0, 1.0).toFloat()
            RectF(edge(0)*width, edge(1)*height, edge(2)*width, edge(3)*height)
        }.getOrNull()?.takeIf { it.width() >= 32 && it.height() >= 32 }
        captureRegion(crop ?: RectF(0f, 0f, width.toFloat(), height.toFloat()), insert)
    }
}

private fun WebView.captureRegion(region: RectF, insert: (Bitmap) -> Unit) {
    if (width < 1 || height < 1) return
    var bitmap: Bitmap? = null
    try {
        val scale = minOf(2f, 2560f / maxOf(region.width(), region.height()))
        val image = Bitmap.createBitmap((region.width() * scale).toInt(), (region.height() * scale).toInt(), Bitmap.Config.ARGB_8888)
        bitmap = image
        val canvas = Canvas(image)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.scale(scale, scale)
        canvas.translate(-scrollX - region.left, -scrollY - region.top)
        draw(canvas)
        insert(image)
        bitmap = null
    } catch (_: OutOfMemoryError) {
        Toast.makeText(context, "内存不足，请缩小窗口后重试", Toast.LENGTH_SHORT).show()
    } catch (_: RuntimeException) {
        Toast.makeText(context, "此页面暂时无法截取", Toast.LENGTH_SHORT).show()
    } finally { bitmap?.recycle() }
}
