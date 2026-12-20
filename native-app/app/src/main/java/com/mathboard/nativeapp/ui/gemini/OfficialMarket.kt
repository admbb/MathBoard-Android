package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mathboard.nativeapp.storage.*
import kotlinx.coroutines.*

@Composable
internal fun ColumnScope.OfficialMarket(
    store: ExcalidrawLibStore, search: String, mirror: Boolean, changeMirror: (Boolean) -> Unit,
    busy: Boolean, install: (OfficialLibrary) -> Unit
) {
    var rows by remember { mutableStateOf(emptyList<OfficialLibrary>()) }
    var selected by remember { mutableStateOf<OfficialLibrary?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var offline by remember { mutableStateOf(false) }
    LaunchedEffect(mirror, refresh) {
        loading = true
        offline = false
        if (rows.isEmpty()) rows = withContext(Dispatchers.IO) { store.cachedCatalog() }
        try {
            rows = withContext(Dispatchers.IO) { store.catalog(mirror) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            offline = true
        } finally {
            loading = false
        }
    }
    val matches = remember(rows, search) {
        val term = search.trim()
        rows.filter { it.name.contains(term, true) || it.description.contains(term, true) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (offline) "离线 · 缓存 " + matches.size + " 个库" else "官方库 · " + matches.size,
            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Text("镜像", style = MaterialTheme.typography.labelLarge)
        Switch(mirror, changeMirror, Modifier.padding(horizontal = 8.dp))
        TextButton(enabled = !loading, onClick = { refresh++ }) { Text("刷新") }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (!loading && matches.isEmpty()) Text(if (offline) "目录不可用，请切换镜像或刷新" else "没有匹配的元件库")
    LazyVerticalGrid(GridCells.Adaptive(205.dp), Modifier.weight(1f),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(matches, key = { it.source }) { item ->
            Surface(shape = GeminiTokens.CardShape, border = GeminiTokens.FrameBorder,
                color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.padding(10.dp)) {
                    key(item.preview, item.updated, mirror, refresh) {
                        LibraryImage(store, item, mirror, false, Modifier.fillMaxWidth().aspectRatio(1.42f)
                            .clickable(onClickLabel = "放大预览") { selected = item })
                    }
                    Text(item.name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.description, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ selected = item }) { Text("查看大图") }
                        FilledTonalButton({ install(item) }, enabled = !busy) { Text("安装") }
                    }
                }
            }
        }
    }
    selected?.let { item ->
        Dialog({ selected = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(.9f), shape = GeminiTokens.SheetShape) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GeminiSectionTitle(item.name, Modifier.weight(1f))
                        TextButton({ selected = null }) { Text("关闭") }
                    }
                    LibraryImage(store, item, mirror, true, Modifier.weight(1f).fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.description, Modifier.weight(1f).padding(end = 12.dp), maxLines = 3,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        Button({ selected = null; install(item) }, enabled = !busy) { Text("安装到本地") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryImage(store: ExcalidrawLibStore, item: OfficialLibrary, mirror: Boolean, full: Boolean, modifier: Modifier) {
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var image by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(retry) {
        loading = true
        try {
            if (item.preview != null) image = store.previews.load(item, mirror, full).asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            image = null
        } finally {
            loading = false
        }
    }
    Box(modifier.clip(GeminiTokens.FieldShape).background(Color.White), contentAlignment = Alignment.Center) {
        val bitmap = image
        when {
            bitmap != null -> {
                var zoom by remember { mutableFloatStateOf(1f) }
                var shift by remember { mutableStateOf(Offset.Zero) }
                val gestures = if (!full) Modifier else Modifier.pointerInput(Unit) {
                    detectTransformGestures { _, pan, scale, _ ->
                        zoom = (zoom * scale).coerceIn(1f, 6f)
                        val dx = size.width * (zoom - 1) / 2
                        val dy = size.height * (zoom - 1) / 2
                        shift = Offset((shift.x + pan.x).coerceIn(-dx, dx), (shift.y + pan.y).coerceIn(-dy, dy))
                    }
                }
                Image(bitmap, item.name + " 官方预览", Modifier.fillMaxSize().then(gestures).padding(6.dp)
                    .graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y })
            }
            loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            item.preview == null -> Text("官方暂未提供预览", color = Color.DarkGray)
            else -> FilledTonalButton({ retry++ }) { Text("重试加载图片") }
        }
    }
}
