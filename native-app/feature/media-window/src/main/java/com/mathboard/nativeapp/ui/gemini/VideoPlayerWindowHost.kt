package com.mathboard.nativeapp.ui.gemini

import com.mathboard.nativeapp.ui.gemini.MediaWindowState as GeminiWorkspaceState
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.network.VideoCoverResolver
import kotlin.math.roundToInt

/**
 * Gemini-style Multi-Mode Floating Video Player Window with persistent layout bounds.
 * Fixes Bilibili playback via third-party cookies, desktop UA, scheme hijack blocking,
 * iframe wrapper with bilibili.com base URL, and 1-tap Player/Webpage toggle.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VideoPlayerWindowHost(
    state: GeminiWorkspaceState,
    video: VideoCard,
    onInsertNoteCard: (String) -> Unit,
    onCaptureSnapshotToCanvas: (Bitmap) -> Unit,
    onOpenExternal: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val embedSpec = remember(video.id, video.sourceUrl, video.timestampNote) {
        VideoCoverResolver.buildEmbedSpec(video.sourceUrl, video.timestampNote)
    }
    val isLocalVideo = remember(video.sourceUrl) {
        video.sourceUrl.startsWith("content://") || video.sourceUrl.startsWith("file://")
    }
    val playerLabel = if (embedSpec.useIframeWrapper && embedSpec.platformLabel == "抖音")
        "抖音播放器" else embedSpec.platformLabel
    var useWebFallback by remember(video.id, embedSpec.embedUrl) { mutableStateOf(false) }

    val saved = remember {
        WindowLayoutStore.load(
            context = context,
            key = "video",
            defaultMode = AiWindowMode.FLOATING,
            defaultDockedW = 500f,
            defaultFloatW = 560f,
            defaultFloatH = 400f
        )
    }

    var dockedWidthDp by remember { mutableFloatStateOf(saved.dockedWidthDp) }
    var floatingWidthDp by remember { mutableFloatStateOf(saved.floatingWidthDp) }
    var floatingHeightDp by remember { mutableFloatStateOf(saved.floatingHeightDp) }
    var floatingOffsetX by remember { mutableFloatStateOf(saved.floatingOffsetX) }
    var floatingOffsetY by remember { mutableFloatStateOf(saved.floatingOffsetY) }
    var bubbleOffsetX by remember { mutableFloatStateOf(saved.bubbleOffsetX) }
    var bubbleOffsetY by remember { mutableFloatStateOf(saved.bubbleOffsetY) }
    var lastExpandedMode by remember {
        mutableStateOf(if (saved.mode == AiWindowMode.MINIMIZED) AiWindowMode.FLOATING else saved.mode)
    }

    LaunchedEffect(Unit) {
        if (state.videoWindowMode == AiWindowMode.FLOATING && saved.mode != AiWindowMode.MINIMIZED) {
            state.videoWindowMode = saved.mode
        }
    }

    fun persistBounds() {
        WindowLayoutStore.save(
            context = context,
            key = "video",
            mode = state.videoWindowMode,
            dockedWidthDp = dockedWidthDp,
            floatingWidthDp = floatingWidthDp,
            floatingHeightDp = floatingHeightDp,
            floatingOffsetX = floatingOffsetX,
            floatingOffsetY = floatingOffsetY,
            bubbleOffsetX = bubbleOffsetX,
            bubbleOffsetY = bubbleOffsetY
        )
    }

    fun loadVideoIntoWebView(wv: WebView, fallbackWeb: Boolean) {
        if (fallbackWeb && !embedSpec.webFallbackUrl.isNullOrBlank()) {
            wv.loadUrl(embedSpec.webFallbackUrl)
            return
        }
        if (embedSpec.isDirectVideo) {
            val safeUrl = embedSpec.embedUrl.replace("\"", "&quot;")
            val html = """
                <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"/>
                <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;display:flex;align-items:center;justify-content:center;}
                video{width:100%;height:100%;object-fit:contain;}</style></head>
                <body><video src="$safeUrl" controls autoplay playsinline></video></body></html>
            """.trimIndent()
            wv.loadDataWithBaseURL("https://localhost/", html, "text/html", "utf-8", null)
        } else if (embedSpec.useIframeWrapper) {
            val safeUrl = embedSpec.embedUrl.replace("\"", "&quot;")
            val html = """
                <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"/>
                <style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}
                iframe{width:100%;height:100%;border:0;display:block;}</style></head>
                <body><iframe src="$safeUrl" scrolling="no" allowfullscreen="true"
                  allow="autoplay; fullscreen; encrypted-media; picture-in-picture"
                  sandbox="allow-same-origin allow-scripts allow-forms allow-presentation"></iframe>
                ${if (embedSpec.referer == "https://open.douyin.com/") DOUYIN_FIT else ""}</body></html>
            """.trimIndent()
            wv.loadDataWithBaseURL(embedSpec.referer ?: "https://www.bilibili.com/", html, "text/html", "utf-8", null)
        } else {
            val headers = buildMap {
                embedSpec.referer?.let { put("Referer", it) }
            }
            wv.loadUrl(embedSpec.embedUrl, headers)
        }
    }

    val localVideoContainer = remember(video.id, isLocalVideo) {
        if (!isLocalVideo) null
        else FrameLayout(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            val vv = VideoView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
                val mc = MediaController(context)
                mc.setAnchorView(this)
                setMediaController(mc)
                setVideoURI(Uri.parse(video.sourceUrl))
                setOnPreparedListener { mp ->
                    mp.isLooping = false
                    start()
                }
            }
            tag = vv
            addView(vv)
        }
    }

    val playerWebView = remember(video.id, embedSpec.embedUrl, isLocalVideo) {
        if (isLocalVideo) null
        else WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // Desktop Chrome UA prevents Bilibili from blocking playback with "Open in App" wall
            settings.userAgentString =
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                    // Block bilibili://, intent://, market:// app-hijack redirects inside embedded player
                    if (scheme != "http" && scheme != "https") return true
                    // App-initiated loadDataWithBaseURL/loadUrl calls do not enter this callback.
                    return request?.isForMainFrame == true && embedSpec.useIframeWrapper && !useWebFallback
                }
            }
            loadVideoIntoWebView(this, useWebFallback)
        }
    }

    DisposableEffect(playerWebView, localVideoContainer) {
        onDispose {
            persistBounds()
            localVideoContainer?.let { container ->
                (container.tag as? VideoView)?.stopPlayback()
                (container.parent as? ViewGroup)?.removeView(container)
            }
            playerWebView?.let { wv ->
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
    }

    val handleModeChange: (AiWindowMode) -> Unit = { newMode ->
        if (state.videoWindowMode != AiWindowMode.MINIMIZED) {
            lastExpandedMode = state.videoWindowMode
        }
        state.videoWindowMode = newMode
        persistBounds()
    }

    val captureCurrentFrame: () -> Unit = {
        if (isLocalVideo) {
            val vv = localVideoContainer?.tag as? VideoView
            val posUs = ((vv?.currentPosition ?: 0).coerceAtLeast(0) * 1000L)
            val mmr = MediaMetadataRetriever()
            runCatching {
                mmr.setDataSource(context, Uri.parse(video.sourceUrl))
                val frame = mmr.getFrameAtTime(posUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: mmr.getFrameAtTime(0L)
                if (frame != null) onCaptureSnapshotToCanvas(frame)
            }.also { runCatching { mmr.release() } }
        } else {
            val wv = playerWebView
            if (wv != null && wv.width > 20 && wv.height > 20) {
                val bmp = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.ARGB_8888)
                val c = AndroidCanvas(bmp)
                wv.draw(c)
                onCaptureSnapshotToCanvas(bmp)
            }
        }
    }

    val togglePlayerSource: () -> Unit = {
        val wv = playerWebView
        if (wv != null) {
            useWebFallback = !useWebFallback
            loadVideoIntoWebView(wv, useWebFallback)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }

        when (state.videoWindowMode) {
            AiWindowMode.DOCKED_RIGHT -> {
                val maxAllowedDockDp = (maxWidth.value * 0.68f).coerceAtLeast(360f)
                val panelWidth = dockedWidthDp.coerceIn(340f, maxAllowedDockDp).dp

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(top = 62.dp, bottom = 84.dp, end = 12.dp)
                        .width(panelWidth)
                        .fillMaxHeight()
                ) {
                    MediaWindowFrame(docked = true) {
                        VideoWindowContent(
                            video = video,
                            platformLabel = if (useWebFallback) "网页版" else playerLabel,
                            hasWebFallback = !embedSpec.webFallbackUrl.isNullOrBlank(),
                            useWebFallback = useWebFallback,
                            playerWebView = playerWebView,
                            localVideoContainer = localVideoContainer,
                            windowMode = AiWindowMode.DOCKED_RIGHT,
                            onChangeWindowMode = handleModeChange,
                            onToggleWebFallback = togglePlayerSource,
                            onInsertNote = { onInsertNoteCard("[视频笔记 ${video.timestampNote}] ${video.title}") },
                            onCaptureFrame = captureCurrentFrame,
                            onOpenExternal = { onOpenExternal(video.sourceUrl) },
                            onClose = { persistBounds(); onClose() }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(16.dp)
                            .height(72.dp)
                            .pointerInput(maxAllowedDockDp) {
                                detectDragGestures(
                                    onDragEnd = { persistBounds() }
                                ) { change, dragAmount ->
                                    change.consume()
                                    val deltaDp = dragAmount.x / density.density
                                    dockedWidthDp = (dockedWidthDp - deltaDp).coerceIn(340f, maxAllowedDockDp)
                                }
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 3.dp)
                                .width(4.dp)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f))
                        )
                    }
                }
            }

            AiWindowMode.FLOATING -> {
                val maxWinW = (maxWidth.value - 24f).coerceAtLeast(340f)
                val maxWinH = (maxHeight.value - 64f).coerceAtLeast(260f)
                val curW = floatingWidthDp.coerceIn(340f, maxWinW)
                val curH = floatingHeightDp.coerceIn(260f, maxWinH)
                val curWpx = with(density) { curW.dp.toPx() }
                val curHpx = with(density) { curH.dp.toPx() }

                val initX = with(density) { 24.dp.toPx() }
                val initY = with(density) { 78.dp.toPx() }
                if (floatingOffsetX < 0f) floatingOffsetX = initX
                if (floatingOffsetY < 0f) floatingOffsetY = initY

                val clampedX = floatingOffsetX.coerceIn(8f, (maxWpx - curWpx - 8f).coerceAtLeast(8f))
                val clampedY = floatingOffsetY.coerceIn(28f, (maxHpx - curHpx - 16f).coerceAtLeast(28f))

                val dragModifier = Modifier.pointerInput(maxWpx, maxHpx, curWpx, curHpx) {
                    detectDragGestures(
                        onDragEnd = { persistBounds() }
                    ) { change, dragAmount ->
                        change.consume()
                        floatingOffsetX = (floatingOffsetX + dragAmount.x)
                            .coerceIn(8f, (maxWpx - curWpx - 8f).coerceAtLeast(8f))
                        floatingOffsetY = (floatingOffsetY + dragAmount.y)
                            .coerceIn(28f, (maxHpx - curHpx - 16f).coerceAtLeast(28f))
                    }
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                        .size(width = curW.dp, height = curH.dp)
                ) {
                    MediaWindowFrame(docked = false) {
                        VideoWindowContent(
                            video = video,
                            platformLabel = if (useWebFallback) "网页版" else playerLabel,
                            hasWebFallback = !embedSpec.webFallbackUrl.isNullOrBlank(),
                            useWebFallback = useWebFallback,
                            playerWebView = playerWebView,
                            localVideoContainer = localVideoContainer,
                            windowMode = AiWindowMode.FLOATING,
                            onChangeWindowMode = handleModeChange,
                            dragHandleModifier = dragModifier,
                            onToggleWebFallback = togglePlayerSource,
                            onInsertNote = { onInsertNoteCard("[视频笔记 ${video.timestampNote}] ${video.title}") },
                            onCaptureFrame = captureCurrentFrame,
                            onOpenExternal = { onOpenExternal(video.sourceUrl) },
                            onClose = { persistBounds(); onClose() }
                        )
                    }

                    val gripColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(32.dp)
                            .pointerInput(maxWinW, maxWinH) {
                                detectDragGestures(
                                    onDragEnd = { persistBounds() }
                                ) { change, dragAmount ->
                                    change.consume()
                                    floatingWidthDp = (floatingWidthDp + dragAmount.x / density.density)
                                        .coerceIn(340f, maxWinW)
                                    floatingHeightDp = (floatingHeightDp + dragAmount.y / density.density)
                                        .coerceIn(260f, maxWinH)
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                            val w = size.width
                            val h = size.height
                            drawLine(gripColor, Offset(w * 0.25f, h), Offset(w, h * 0.25f), 3.2f, StrokeCap.Round)
                            drawLine(gripColor, Offset(w * 0.62f, h), Offset(w, h * 0.62f), 3.2f, StrokeCap.Round)
                        }
                    }
                }
            }

            AiWindowMode.MINIMIZED -> {
                val bubbleSizeDp = 58.dp
                val bubblePx = with(density) { bubbleSizeDp.toPx() }
                if (bubbleOffsetX < 0f) {
                    bubbleOffsetX = with(density) { 18.dp.toPx() }
                }
                if (bubbleOffsetY < 0f) {
                    bubbleOffsetY = (maxHpx * 0.36f).coerceIn(80f, (maxHpx - bubblePx - 100f).coerceAtLeast(80f))
                }
                val bx = bubbleOffsetX.coerceIn(10f, (maxWpx - bubblePx - 10f).coerceAtLeast(10f))
                val by = bubbleOffsetY.coerceIn(48f, (maxHpx - bubblePx - 48f).coerceAtLeast(48f))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = GeminiTokens.FrameBorder,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .offset { IntOffset(bx.roundToInt(), by.roundToInt()) }
                        .size(bubbleSizeDp)
                        .pointerInput(maxWpx, maxHpx) {
                            detectDragGestures(
                                onDragEnd = { persistBounds() }
                            ) { change, dragAmount ->
                                change.consume()
                                bubbleOffsetX = (bubbleOffsetX + dragAmount.x)
                                    .coerceIn(10f, (maxWpx - bubblePx - 10f).coerceAtLeast(10f))
                                bubbleOffsetY = (bubbleOffsetY + dragAmount.y)
                                    .coerceIn(48f, (maxHpx - bubblePx - 48f).coerceAtLeast(48f))
                            }
                        }
                        .clickable {
                            state.videoWindowMode = if (lastExpandedMode == AiWindowMode.MINIMIZED) {
                                AiWindowMode.FLOATING
                            } else {
                                lastExpandedMode
                            }
                            persistBounds()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "展开视频播放器",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            AiWindowMode.FULLSCREEN -> {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    VideoWindowContent(
                        video = video,
                        platformLabel = if (useWebFallback) "网页版" else playerLabel,
                        hasWebFallback = !embedSpec.webFallbackUrl.isNullOrBlank(),
                        useWebFallback = useWebFallback,
                        playerWebView = playerWebView,
                        localVideoContainer = localVideoContainer,
                        windowMode = AiWindowMode.FULLSCREEN,
                        onChangeWindowMode = handleModeChange,
                        onToggleWebFallback = togglePlayerSource,
                        onInsertNote = { onInsertNoteCard("[视频笔记 ${video.timestampNote}] ${video.title}") },
                        onCaptureFrame = captureCurrentFrame,
                        onOpenExternal = { onOpenExternal(video.sourceUrl) },
                        onClose = { persistBounds(); onClose() }
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoWindowContent(
    video: VideoCard,
    platformLabel: String,
    hasWebFallback: Boolean,
    useWebFallback: Boolean,
    playerWebView: WebView?,
    localVideoContainer: FrameLayout?,
    windowMode: AiWindowMode,
    onChangeWindowMode: (AiWindowMode) -> Unit,
    dragHandleModifier: Modifier = Modifier,
    onToggleWebFallback: () -> Unit,
    onInsertNote: () -> Unit,
    onCaptureFrame: () -> Unit,
    onOpenExternal: () -> Unit,
    onClose: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(dragHandleModifier)
        ) {
            if (windowMode == AiWindowMode.FLOATING) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.PlayCircleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = video.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        text = platformLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
                IconButton(
                    onClick = {
                        onChangeWindowMode(
                            if (windowMode == AiWindowMode.FLOATING) AiWindowMode.DOCKED_RIGHT else AiWindowMode.FLOATING
                        )
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        if (windowMode == AiWindowMode.FLOATING) Icons.Rounded.ViewSidebar else Icons.Rounded.PictureInPictureAlt,
                        contentDescription = "切换停靠/悬浮",
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = { onChangeWindowMode(AiWindowMode.MINIMIZED) },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(Icons.Rounded.Minimize, contentDescription = "最小化", modifier = Modifier.size(17.dp))
                }
                IconButton(
                    onClick = {
                        onChangeWindowMode(
                            if (windowMode == AiWindowMode.FULLSCREEN) AiWindowMode.FLOATING else AiWindowMode.FULLSCREEN
                        )
                    },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        if (windowMode == AiWindowMode.FULLSCREEN) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = "全屏",
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(17.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VideoActionChip(Icons.Rounded.EditNote, "插入视频笔记", primary = true, onClick = onInsertNote)
            VideoActionChip(Icons.Rounded.AddPhotoAlternate, "截屏入画布", onClick = onCaptureFrame)
            if (hasWebFallback) {
                VideoActionChip(
                    Icons.Rounded.Language,
                    if (useWebFallback) "切回播放器" else "切网页版",
                    onClick = onToggleWebFallback
                )
            }
            VideoActionChip(Icons.Rounded.OpenInNew, "外部打开", onClick = onOpenExternal)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        AndroidView(
            factory = {
                val target: android.view.View = localVideoContainer ?: playerWebView!!
                (target.parent as? ViewGroup)?.removeView(target)
                target
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun VideoActionChip(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
                color = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// The official player can render a fixed portrait surface inside a landscape window.
// Resize the iframe only. Leave the player's controls and content untouched.
private const val DOUYIN_FIT = """
<script>
(() => {
  const frame = document.querySelector('iframe');
  const fit = video => {
    const box = video.getBoundingClientRect();
    if (!box.width || !box.height || !innerWidth || !innerHeight) return;
    const scale = Math.min(innerWidth / box.width, innerHeight / box.height);
    const x = (innerWidth - box.width * scale) / 2;
    const y = (innerHeight - box.height * scale) / 2;
    Object.assign(frame.style, {
      width: box.width + 'px', height: box.height + 'px',
      transformOrigin: '0 0', transform: 'translate(' + x + 'px,' + y + 'px) scale(' + scale + ')'
    });
  };
  frame.addEventListener('load', () => {
    const doc = frame.contentDocument;
    if (!doc) return;
    const bind = () => {
      const video = doc.querySelector('video');
      if (!video) return;
      observer.disconnect();
      new ResizeObserver(() => fit(video)).observe(video);
      window.addEventListener('resize', () => fit(video));
      fit(video);
    };
    const observer = new MutationObserver(bind);
    observer.observe(doc, {childList:true, subtree:true});
    bind();
  });
})();
</script>
"""
