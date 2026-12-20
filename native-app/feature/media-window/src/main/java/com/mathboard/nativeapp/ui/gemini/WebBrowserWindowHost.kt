package com.mathboard.nativeapp.ui.gemini

import android.graphics.Bitmap
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.storage.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

private class DeckShelf(context: android.content.Context) {
    val packages = CoursePackages(File(context.filesDir, "course_decks"))
    private val prefs = SettingsRepository(context).general
    var current by mutableStateOf<CourseDeck?>(null)
    var browsing by mutableStateOf(true)
    var address by mutableStateOf("")
    var busy by mutableStateOf(false)
    var entries by mutableStateOf(load())
    private fun load(): List<CourseDeck> {
        val list = runCatching { JSONArray(prefs.getString("courseBookmarks", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull {
            val pair = list.optJSONArray(it) ?: return@mapNotNull null
            runCatching { CourseDeck.parse(pair.getString(0), pair.getString(1)) }.getOrNull()
        }
    }
    fun toggle(deck: CourseDeck) {
        entries = if (deck in entries) entries - deck else listOf(deck) + entries
        val json = JSONArray()
        entries.forEach { json.put(JSONArray().put(it.address).put(it.title)) }
        prefs.edit().putString("courseBookmarks", json.toString()).apply()
    }
    fun open(deck: CourseDeck) {
        address = if (deck.offline) "" else deck.address
        current = entries.find { it.address == deck.address } ?: deck
        browsing = false
    }
}

@Composable
private fun DeckButton(icon: ImageVector, name: String, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.size(40.dp)) {
        Icon(icon, name, Modifier.size(21.dp))
    }
}

@Composable
private fun DeckLibrary(shelf: DeckShelf) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun error(message: String?) = Toast.makeText(context, message ?: "无法打开课件", Toast.LENGTH_LONG).show()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            shelf.busy = true
            try {
                val deck = withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Slidev"
                    requireNotNull(resolver.openInputStream(uri)).use { shelf.packages.install(it, name) }
                }
                shelf.toggle(deck)
                shelf.open(deck)
            } catch (e: Exception) {
                error(e.message)
            } finally { shelf.busy = false }
        }
    }
    var deleting by remember { mutableStateOf<CourseDeck?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedTextField(shelf.address, { shelf.address = it }, Modifier.fillMaxWidth(),
                label = { Text("在线链接或局域网地址") }, singleLine = true, shape = GeminiTokens.FieldShape,
                placeholder = { Text("http://192.168.1.10:3030") })
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton({ picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                    enabled = !shelf.busy) { Text(if (shelf.busy) "导入中…" else "导入 dist.zip") }
                Button({
                    runCatching { CourseDeck.parse(shelf.address) }.onSuccess(shelf::open).onFailure { error(it.message) }
                }, enabled = shelf.address.isNotBlank() && !shelf.busy) { Text("打开课件") }
            }
        }
        item {
            Text("课件书签", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (shelf.entries.isEmpty()) Text("打开网页后点星标收藏。导入的离线课件会自动保存在这里。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(shelf.entries, key = { it.address }) { deck ->
            Surface(onClick = { shelf.open(deck) }, shape = GeminiTokens.CardShape,
                color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(deck.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!deck.offline) Text(deck.address, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DeckButton(Icons.Rounded.Delete, "移除") { deleting = deck }
                }
            }
        }
    }
    deleting?.let { deck ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(if (deck.offline) "删除本机离线课件？" else "移除书签？") },
            confirmButton = { TextButton({
                deleting = null
                if (shelf.current?.address == deck.address) shelf.current = null
                shelf.toggle(deck)
                if (deck.offline) scope.launch(Dispatchers.IO) { runCatching { shelf.packages.delete(deck) } }
            }) { Text("移除") } }, dismissButton = { TextButton({ deleting = null }) { Text("取消") } })
    }
}

@Composable
private fun DeckPlayer(deck: CourseDeck, shelf: DeckShelf, insert: (Bitmap) -> Unit) {
    val context = LocalContext.current
    val latestInsert by rememberUpdatedState(insert)
    val engine = remember { CourseBrowser(deck, shelf.packages) { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } }
    val web = remember { engine.create(context) }
    var cleanPresentation by remember { mutableStateOf(true) }
    DisposableEffect(web) {
        onDispose { web.stopLoading(); web.destroy(); engine.close() }
    }
    Column(Modifier.fillMaxSize()) {
        AndroidView({ web }, Modifier.fillMaxWidth().weight(1f))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton({ web.slideKey("ArrowLeft") }) { Text("上一步") }
            TextButton({ web.slideKey("ArrowRight") }) { Text("下一步") }
            TextButton({ web.slideKey("KeyO") }) { Text("页码概览") }
            FilledTonalButton({ web.snapshot { latestInsert(it) } }) { Text("截屏插入画布") }
            FilterChip(
                selected = cleanPresentation,
                onClick = {
                    cleanPresentation = !cleanPresentation
                    engine.setCleanPresentation(web, cleanPresentation)
                },
                label = { Text("纯净演示") },
                leadingIcon = if (cleanPresentation) {
                    { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                } else null
            )
            if (!deck.offline) {
                val saved = shelf.entries.any { it.address == deck.address }
                DeckButton(if (saved) Icons.Rounded.Star else Icons.Rounded.StarOutline, "收藏课件") {
                    val old = shelf.entries.find { it.address == deck.address }
                    shelf.toggle(old ?: deck.copy(title = web.title?.take(90) ?: deck.title))
                }
            }
            DeckButton(Icons.Rounded.Refresh, "刷新") { web.reload() }
        }
    }
}

@Composable
private fun Modifier.deckDrag(action: (Float, Float) -> Unit): Modifier {
    val current by rememberUpdatedState(action)
    return pointerInput(Unit) {
        detectDragGestures { change, d -> change.consume(); current(d.x / density, d.y / density) }
    }
}

@Composable
fun WebBrowserWindowHost(onFullscreen: (Boolean) -> Unit, onInsert: (Bitmap) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val shelf = remember { DeckShelf(context) }
    var bounds by remember { mutableStateOf(WindowLayoutStore.load(context, "course", AiWindowMode.DOCKED_RIGHT, 550f, 640f, 460f)) }
    var minimized by remember { mutableStateOf(false) }
    val full = bounds.mode == AiWindowMode.FULLSCREEN
    val dock = bounds.mode == AiWindowMode.DOCKED_RIGHT
    fun mode(next: AiWindowMode) { bounds = bounds.copy(mode = next) }
    LaunchedEffect(full, minimized) { onFullscreen(full && !minimized) }
    DisposableEffect(Unit) {
        onDispose {
            with(bounds) { WindowLayoutStore.save(context, "course", mode, dockedWidthDp, floatingWidthDp,
                floatingHeightDp, floatingOffsetX, floatingOffsetY, bubbleOffsetX, bubbleOffsetY) }
            onFullscreen(false)
        }
    }
    BackHandler(!minimized) {
        when {
            shelf.browsing && shelf.current != null -> shelf.browsing = false
            full -> mode(AiWindowMode.FLOATING)
            else -> minimized = true
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        val w = maxWidth.value
        val h = maxHeight.value
        val (x, y, width, height, cap) = deckBounds(bounds, w, h)
        val move by rememberUpdatedState<(Float, Float) -> Unit> { dx, dy ->
            if (!dock && !full) bounds = bounds.copy(floatingOffsetX = (x + dx).coerceIn(0f, w - width),
                floatingOffsetY = (y + dy).coerceIn(0f, h - height))
        }
        val resize by rememberUpdatedState<(Float, Float) -> Unit> { dx, dy ->
            bounds = if (dock) bounds.copy(dockedWidthDp = (width - dx).coerceIn(340f, w.coerceAtLeast(340f)))
                else bounds.copy(floatingWidthDp = (width + dx).coerceIn(minOf(w, 360f), w),
                    floatingHeightDp = (height + dy).coerceIn(minOf(280f, cap), cap))
        }
        Box(Modifier.offset(x.dp, y.dp).size(width.dp, height.dp)
            .then(if (minimized) Modifier.offset((w + 32f).dp) else Modifier)) {
            MediaWindowFrame(dock) {
                Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                    DeckHeader(shelf, dock, full, move, ::mode, { minimized = true }, onClose)
                    Box(Modifier.weight(1f)) {
                        shelf.current?.let { deck ->
                            key(deck) {
                                Box(Modifier.offset(if (shelf.browsing) (w + 32f).dp else 0.dp)) {
                                    DeckPlayer(deck, shelf, onInsert)
                                }
                            }
                        }
                        if (shelf.browsing) DeckLibrary(shelf)
                    }
                }
            }
            if (!full) Box(Modifier.align(if (dock) Alignment.CenterStart else Alignment.BottomEnd)
                .size(if (dock) 14.dp else 26.dp, if (dock) 80.dp else 26.dp).deckDrag { dx, dy -> resize(dx, dy) },
                contentAlignment = Alignment.Center) {
                if (dock) Box(Modifier.size(4.dp, 52.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                else Icon(Icons.Rounded.SouthEast, "调整课件大小", Modifier.size(15.dp))
            }
        }
        if (minimized) Surface({ minimized = false }, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 100.dp),
            shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, shadowElevation = 4.dp) {
            Text("课件", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

private data class Placement(val x: Float, val y: Float, val width: Float, val height: Float, val cap: Float)

private fun deckBounds(bounds: WindowLayoutStore.SavedBounds, w: Float, h: Float): Placement {
    val full = bounds.mode == AiWindowMode.FULLSCREEN
    val dock = bounds.mode == AiWindowMode.DOCKED_RIGHT
    val cap = if (full || h < 420) h else h - 146f
    val width = when {
        full -> w
        dock -> bounds.dockedWidthDp.coerceIn(360f, maxOf(360f, w * .75f)).coerceAtMost(w)
        else -> bounds.floatingWidthDp.coerceIn(minOf(360f, w), w)
    }
    val height = if (full || dock) cap else bounds.floatingHeightDp.coerceIn(minOf(280f, cap), cap)
    val x = if (dock || full || bounds.floatingOffsetX < 0) w - width
        else bounds.floatingOffsetX.coerceIn(0f, w - width)
    val y = if (cap == h) 0f else if (dock) 62f else bounds.floatingOffsetY.coerceIn(62f, 62f + (cap - height))
    return Placement(x, y, width, height, cap)
}

@Composable
private fun DeckHeader(
    shelf: DeckShelf, dock: Boolean, full: Boolean, move: (Float, Float) -> Unit,
    mode: (AiWindowMode) -> Unit, minimize: () -> Unit, onClose: () -> Unit
) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (shelf.browsing) "教学课件" else shelf.current?.title.orEmpty(),
            Modifier.weight(1f).fillMaxHeight().deckDrag { dx, dy -> move(dx, dy) }.padding(start = 10.dp, top = 12.dp),
            maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
        DeckButton(Icons.Rounded.FolderOpen, "课件库") { if (shelf.current != null) shelf.browsing = !shelf.browsing }
        DeckButton(if (dock) Icons.Rounded.OpenInNew else Icons.Rounded.ViewSidebar, "切换停靠") {
            mode(if (dock) AiWindowMode.FLOATING else AiWindowMode.DOCKED_RIGHT)
        }
        DeckButton(if (full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "切换全屏") {
            mode(if (full) AiWindowMode.FLOATING else AiWindowMode.FULLSCREEN)
        }
        DeckButton(Icons.Rounded.Remove, "最小化课件") { minimize() }
        DeckButton(Icons.Rounded.Close, "关闭课件") { onClose() }
    }
}
