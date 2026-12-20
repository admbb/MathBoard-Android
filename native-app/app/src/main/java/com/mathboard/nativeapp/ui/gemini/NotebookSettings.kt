package com.mathboard.nativeapp.ui.gemini

import android.graphics.Bitmap
import android.graphics.Canvas as DrawingCanvas
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ArtworkPreview(key: String, label: String, modifier: Modifier) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, key) {
        value = withContext(Dispatchers.IO) { NotebookArtwork(context).load(key, 150) }
    }
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        image?.let { Image(it.asImageBitmap(), label, Modifier.fillMaxSize()) }
    }
}

@Composable
internal fun PagePreview(page: NotePage, theme: PaperTheme, index: Int) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, page.id, page.artwork, theme) {
        val bg = withContext(Dispatchers.IO) {
            NativePdfEngine(context, NotebookRepository(context)).background(page, 160, 226)
        }
        val bitmap = Bitmap.createBitmap(160, 226, Bitmap.Config.ARGB_8888)
        val c = DrawingCanvas(bitmap)
        c.scale(160f / MathBoardCanvasView.A4_WIDTH, 226f / MathBoardCanvasView.A4_HEIGHT)
        MathBoardCanvasView.renderPageToCanvas(c, page, theme, bg, true)
        value = bitmap
    }
    Box(Modifier.height(150.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))) {
        image?.let { Image(it.asImageBitmap(), "第 ${index + 1} 页", Modifier.fillMaxSize()) }
    }
}

@Composable
internal fun NotebookSettings(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val design = state.design
    val colors = MaterialTheme.colorScheme
    @Composable
    fun toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 15.sp)
            Switch(checked, onChange)
        }
    }
    @Composable
    fun gallery(cover: Boolean) {
        val options = if (cover) BookCover.entries.map { it.name to it.label }
            else PaperStyle.entries.map { it.name to it.label }
        val all = options + design.imports.mapIndexed { i, key -> key to "自定义 ${i + 1}" }
        val selected = if (cover) design.cover else design.template ?: design.style.name
        val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(selected) {
            val i = all.indexOfFirst { it.first == selected }
            if (i >= 0 && scroll.layoutInfo.visibleItemsInfo.none { it.index == i }) scroll.scrollToItem(i)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (cover) "笔记本封面" else "新增页模板", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { actions.onImportArtwork(cover) }, enabled = !state.importingArt) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                Text("导入图片或单页 PDF")
            }
        }
        LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(all, key = { it.first }) { (key, label) ->
                val chosen = key == selected
                val style = PaperStyle.entries.find { it.name == key }
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .background(if (chosen) colors.primaryContainer else colors.surfaceContainer)
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) colors.primary else colors.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable {
                            actions.onDesignChange(when {
                                cover -> design.copy(cover = key)
                                style != null -> design.copy(style = style, template = null, useTemplate = true)
                                else -> design.copy(template = key, useTemplate = true)
                            })
                        }.padding(7.dp)) {
                    val frame = Modifier.size(58.dp, 82.dp)
                    if (style == null) ArtworkPreview(key, label, frame)
                    else {
                        val preview = remember(style, state.paperTheme) {
                            val bitmap = Bitmap.createBitmap(160, 226, Bitmap.Config.ARGB_8888)
                            val canvas = DrawingCanvas(bitmap)
                            canvas.scale(160f / 1240, 226f / 1754)
                            MathBoardCanvasView.renderPageToCanvas(canvas, NotePage(paperStyle = style), state.paperTheme, null, true)
                            bitmap.asImageBitmap()
                        }
                        Image(preview, null, frame.clip(RoundedCornerShape(5.dp)))
                    }
                    Text(label, fontSize = 12.sp, color = if (chosen) colors.onPrimaryContainer else colors.onSurface)
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(GeminiTokens.SheetHorizontalPadding, 8.dp, GeminiTokens.SheetHorizontalPadding, 20.dp)) {
        if (!state.insertWide) Text("A4 笔记本设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(state.docTitle, color = colors.onSurfaceVariant, fontSize = 13.sp, maxLines = 1)
        if (state.importingArt) LinearProgressIndicator(Modifier.fillMaxWidth())
        toggle("末页上拉松手新增一页", design.pullToAdd) {
            actions.onDesignChange(design.copy(pullToAdd = it))
        }
        HorizontalDivider()
        gallery(false)
        if (!state.pageIsPdf && !(design.coverPage && state.pageIndex == 0)) {
            TextButton(onClick = {
                actions.onApplyTemplate()
                state.activeSheet = null
            }) { Text("将所选模板应用到当前页") }
        }
        toggle("新增页默认使用此模板", design.useTemplate) {
            actions.onDesignChange(design.copy(useTemplate = it))
        }
        HorizontalDivider()
        gallery(true)
        toggle("同时作为笔记本首页", design.coverPage) {
            actions.onDesignChange(design.copy(coverPage = it))
        }
        Text("关闭后，有批注或书签的封面将保留为普通页。", color = colors.onSurfaceVariant, fontSize = 12.sp)
    }
}
