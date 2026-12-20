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

    private var cleanPresentation = true

    fun setCleanPresentation(view: WebView, enabled: Boolean) {
        cleanPresentation = enabled
        view.evaluateJavascript(if (enabled) CLEAN_PRESENTATION else RESTORE_PRESENTATION, null)
    }

    override fun onPageFinished(view: WebView, url: String) {
        super.onPageFinished(view, url)
        if (cleanPresentation && allowed(Uri.parse(url))) view.evaluateJavascript(CLEAN_PRESENTATION, null)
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

// Only the course WebView runs this script. Never hide an entire Slidev slide just
// because a link, an example or an embedded lesson is hosted on Netlify.
private const val RESTORE_PRESENTATION = "window.__mathBoardRestoreDeck?.()"

private val CLEAN_PRESENTATION = """
    (() => {
      if (!document.body || window.__mathBoardRestoreDeck) return;
      const mark = 'data-mathboard-netlify-badge';
      const candidates = 'a[href*="netlify.com" i], [class*="netlify" i], [id*="netlify" i], iframe[src*="netlify" i]';
      const style = document.createElement('style');
      style.textContent = '[' + mark + ']{display:none!important;pointer-events:none!important}';
      (document.head || document.documentElement).appendChild(style);

      function inspect(el) {
        if (!el || el === document.body || el === document.documentElement ||
            el.hasAttribute(mark) || el.matches('script,style,main,article,.slidev-slide-content,#app')) return;
        const tag = [el.id, el.getAttribute('class'), el.getAttribute('title'), el.getAttribute('aria-label')].join(' ');
        const url = el.matches('iframe,a') ? (el.href || el.src) : '';
        const widget = /netlify[-_ ]*(?:badge|drawer|toolbar|preview|widget|deploy|logo)/i;
        const official = /^https?:\/\/(?:[\w-]+\.)*netlify\.com(?:[/:]|$)/i.test(url);
        const frame = el.matches('iframe') && (official || widget.test(url) || /toolbar\.netlify\.app\//i.test(url));
        if (widget.test(tag) || frame || (el.matches('a') && official &&
            el.querySelector('img[alt*="netlify" i],img[src*="netlify" i],svg[aria-label*="netlify" i]'))) {
          el.setAttribute(mark, '');
          return;
        }
        if (el.matches('iframe')) return;
        const position = getComputedStyle(el).position;
        if (position !== 'fixed' && position !== 'absolute') return;
        const text = el.textContent.trim();
        if (text.length > 100 || (!/powered\s+by\s+netlify/i.test(text) && !el.matches(candidates))) return;
        const rect = el.getBoundingClientRect();
        if (rect.width <= 360 && rect.height <= 100 && !el.querySelector('canvas,video,iframe,button,input,.slidev-slide-content')) {
          el.setAttribute(mark, '');
        }
      }

      function checkText(node) {
        if (!/powered|netlify/i.test(node.data)) return;
        let el = node.parentElement;
        for (let i = 0; el && el !== document.body && i < 5; i++, el = el.parentElement) {
          inspect(el);
          if (el.hasAttribute(mark)) break;
        }
      }

      function scan(node) {
        if (node.nodeType === Node.TEXT_NODE) return checkText(node);
        if (node.nodeType !== Node.ELEMENT_NODE) return;
        if (node.matches(candidates)) inspect(node);
        node.querySelectorAll(candidates).forEach(inspect);
        const texts = document.createTreeWalker(node, NodeFilter.SHOW_TEXT);
        while (texts.nextNode()) checkText(texts.currentNode);
      }

      const observer = new MutationObserver(records => {
        for (const change of records) {
          if (change.type === 'childList') change.addedNodes.forEach(scan);
          else if (change.type === 'characterData') checkText(change.target);
          else if (change.target.matches(candidates) ||
                   (change.target.childElementCount < 4 && /powered\s+by\s+netlify/i.test(change.target.textContent))) {
            inspect(change.target);
          }
        }
      });
      scan(document.body);
      observer.observe(document.body, {
        childList:true, subtree:true, characterData:true, attributes:true,
        attributeFilter:['href','src','id','class','style']
      });
      window.__mathBoardRestoreDeck = () => {
        observer.disconnect();
        style.remove();
        document.querySelectorAll('[' + mark + ']').forEach(el => el.removeAttribute(mark));
        delete window.__mathBoardRestoreDeck;
      };
    })()
""".trimIndent()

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
