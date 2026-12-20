package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.mathboard.nativeapp.canvas.FunctionPlot
import com.mathboard.nativeapp.math.GraphAction
import com.mathboard.nativeapp.math.GraphCalculation
import com.mathboard.nativeapp.model.GraphCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlin.math.hypot

private fun GraphCard.viewport(w: Float, h: Float) = copy(x = 0f, y = 0f, width = w, height = h)

private fun nearestFeature(g: GraphCard, x: Double, y: Double, dx: Double, dy: Double): Pair<Double,Double>? {
    val local = g.copy(xMin = x - dx, xMax = x + dx)
    val visible = g.expressions.indices.filterNot { it in g.hidden }
    val candidates = mutableListOf<Pair<Double,Double>>()
    fun collect(i: Int, action: GraphAction, j: Int? = null) {
        runCatching { GraphCalculation.evaluate(local, i, action, "", "", j) }
            .getOrNull()?.let { candidates.addAll(it.markers) }
    }
    visible.forEachIndexed { k,i ->
        collect(i, GraphAction.ROOTS)
        collect(i, GraphAction.EXTREMA)
        visible.drop(k+1).forEach { j -> collect(i, GraphAction.CROSS, j) }
    }
    fun distance(p: Pair<Double,Double>) = hypot((p.first-x)/dx, (p.second-y)/dy)
    return candidates.filter { it.first in g.xMin..g.xMax && it.second in g.yMin..g.yMax }
        .minByOrNull(::distance)?.takeIf { distance(it) <= 1.0 }
}

@Composable
private fun RangeMenu(card: GraphCard, close: () -> Unit, update: (GraphCard) -> Unit) {
    var values by remember { mutableStateOf(listOf(card.xMin, card.xMax, card.yMin, card.yMax).map(GraphCalculation::number)) }
    val bounds = runCatching { GraphCalculation.bounds(values) }
    DropdownMenu(expanded = true, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        Column(Modifier.width(290.dp).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(2) { col ->
                        val i = 2*row+col
                        OutlinedTextField(values[i], { v -> values = values.toMutableList().also { it[i] = v } },
                            Modifier.weight(1f), shape = GeminiTokens.FieldShape, singleLine = true, label = {
                                Text(listOf("x 最小", "x 最大", "y 最小", "y 最大")[i])
                            })
                    }
                }
            }
            bounds.exceptionOrNull()?.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = close) { Text("取消") }
                Button(enabled = bounds.isSuccess, onClick = {
                    val v = bounds.getOrThrow()
                    update(card.copy(xMin=v[0], xMax=v[1], yMin=v[2], yMax=v[3]))
                    close()
                }) { Text("应用") }
            }
        }
    }
}

@Composable
internal fun GraphViewport(card: GraphCard, dark: Boolean, modifier: Modifier,
                           update: (GraphCard) -> Unit, toggleAngle: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var range by remember { mutableStateOf(false) }
    var miss by remember(card) { mutableStateOf(false) }
    val current by rememberUpdatedState(card)
    val onChange by rememberUpdatedState(update)
    val resetX = if (card.degrees && card.expressions.any { it.contains(Regex("""(?i)(sin|cos|tan)\s*\(""")) }) 360.0 else 6.0
    fun zoom(ratio: Double) = update(GraphCalculation.transform(card,.5,.5,0.0,0.0,ratio))
    Column(modifier) {
        Row(Modifier.align(Alignment.End).horizontalScroll(rememberScrollState()).height(44.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (card.markers.isNotEmpty()) {
                TextButton(onClick = { update(card.copy(markers=emptyList())) }) { Text("清除标注") }
            }
            IconButton(onClick = { update(card.copy(xMin=-resetX,xMax=resetX,yMin=-5.0,yMax=7.0)) }) {
                Icon(Icons.Rounded.RestartAlt, "重置视角")
            }
            IconButton(onClick = { zoom(1.4) }) { Icon(Icons.Rounded.Add, "放大") }
            IconButton(onClick = { zoom(1/1.4) }) { Icon(Icons.Rounded.Remove, "缩小") }
            Box {
                TextButton(onClick = { focus.clearFocus(); range = true }) {
                    Text("范围")
                    Icon(Icons.Rounded.ArrowDropDown,null)
                }
                if (range) RangeMenu(card,{range=false},update)
            }
            FilledTonalButton(onClick = toggleAngle, contentPadding = PaddingValues(horizontal=14.dp)) {
                Text(if (card.degrees) "角度 °" else "弧度")
            }
        }
        Canvas(Modifier.fillMaxWidth().weight(1f)
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, scale, _ ->
                    val g = current
                    val r = FunctionPlot.plotRect(g.viewport(size.width/density, size.height/density))
                    onChange(GraphCalculation.transform(g,
                        ((centroid.x/density-r.left)/r.width()).toDouble(),
                        ((r.bottom-centroid.y/density)/r.height()).toDouble(),
                        (pan.x/density/r.width()).toDouble(), (-pan.y/density/r.height()).toDouble(), scale.toDouble()))
                }
            }.pointerInput(Unit) {
                detectTapGestures { pos ->
                    focus.clearFocus()
                    val g = current
                    val r = FunctionPlot.plotRect(g.viewport(size.width/density,size.height/density))
                    if (!r.contains(pos.x/density,pos.y/density)) return@detectTapGestures
                    val sx = (g.xMax-g.xMin)/r.width()
                    val sy = (g.yMax-g.yMin)/r.height()
                    val x = g.xMin+(pos.x/density-r.left)*sx
                    val y = g.yMin+(r.bottom-pos.y/density)*sy
                    val existing = g.markers.minByOrNull { hypot((it.first-x)/sx,(it.second-y)/sy) }
                        ?.takeIf { hypot((it.first-x)/sx,(it.second-y)/sy) < 16 }
                    if (existing != null) {
                        onChange(g.copy(markers = g.markers - existing))
                    } else {
                        scope.launch {
                            val point = withContext(Dispatchers.Default) { nearestFeature(g,x,y,26*sx,26*sy) }
                            if (current == g) {
                                miss = point == null
                                if (point != null) onChange(g.copy(markers=(g.markers+point).distinct().takeLast(128)))
                            }
                        }
                    }
                }
            }) {
            val c = drawContext.canvas.nativeCanvas
            c.save()
            c.scale(density,density)
            FunctionPlot.draw(c, card.viewport(size.width/density,size.height/density), dark)
            c.restore()
        }
        Text(if (miss) "附近没有特征点，请靠近零点、交点或极值点轻点" else "轻点零点、交点或极值点标注坐标，再点可移除",
            Modifier.padding(top=6.dp).align(Alignment.CenterHorizontally),
            style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
