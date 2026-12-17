package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.canvas.FunctionPlot
import com.mathboard.nativeapp.math.GraphAction
import com.mathboard.nativeapp.math.GraphCalculation
import com.mathboard.nativeapp.math.GraphResult
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.rust.RustMathCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun RustCalcSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val editing = state.graphToEdit
    val base = remember(editing) { editing ?: GraphCard(x = 110f, y = 140f,
        expressions = listOf("x^2 - 2x - 3"), width = 760f, height = 460f, yMin = -5.0, yMax = 7.0) }
    var input by remember { mutableStateOf(base.expressions.joinToString(", ")) }
    var limits by remember { mutableStateOf(listOf(base.xMin, base.xMax, base.yMin, base.yMax).map(Double::toString)) }
    var a by remember { mutableStateOf("0") }
    var b by remember { mutableStateOf("3") }
    var selected by remember(input) { mutableIntStateOf(0) }
    var preview by remember(input, limits) { mutableStateOf<Result<GraphCard>?>(null) }
    val validated = preview?.getOrNull()
    var command by remember(validated, selected, a, b) { mutableStateOf<GraphAction?>(null) }
    var result by remember(validated, selected, a, b, command) { mutableStateOf<GraphResult?>(null) }

    val card = validated?.copy(markers = result?.markers ?: validated.markers)
    LaunchedEffect(input, limits) {
        delay(140)
        preview = withContext(Dispatchers.Default) {
            runCatching {
                val ranges = GraphCalculation.bounds(limits)
                val expressions = GraphCalculation.expressions(input)
                val graph = base.copy(expressions = expressions, xMin = ranges[0], xMax = ranges[1],
                    yMin = ranges[2], yMax = ranges[3], title = "函数图像",
                    markers = if (expressions == base.expressions && ranges[0] == base.xMin &&
                        ranges[1] == base.xMax) base.markers else emptyList())
                expressions.forEachIndexed { i, expr ->
                    try {
                        RustMathCore.calculate(expr, RustMathCore.Operation.VALIDATE)
                        check(FunctionPlot.sample(expr, graph) != null) { "曲线采样失败" }
                    } catch (e: IllegalArgumentException) {
                        throw IllegalArgumentException("第 ${i + 1} 条曲线 · ${e.message}")
                    }
                }
                graph
            }
        }
    }
    LaunchedEffect(validated, command, selected, a, b) {
        val op = command ?: return@LaunchedEffect
        if (card == null) return@LaunchedEffect
        result = withContext(Dispatchers.Default) {
            runCatching { GraphCalculation.evaluate(card, selected, op, a, b) }
                .getOrElse { GraphResult(it.message ?: "请检查输入") }
        }
    }
    val spacing = Arrangement.spacedBy(8.dp)
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = spacing) {
        Text(if (editing == null) "Rust 符号计算与函数绘图" else "编辑函数图像",
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("函数或方程 · 多条用逗号分隔") })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = spacing) {
            listOf("多项式" to "(x-1)^3-3x", "交点" to "x^2-1, x+1", "三角函数" to "sin(x), cos(x)",
                "渐近线" to "1/x, tan(x)", "根式" to "sqrt(x), -sqrt(x)").forEach { (title, expr) ->
                AssistChip(onClick = { input = expr }, label = { Text(title) })
            }
        }
        if (card != null) {
            Canvas(Modifier.fillMaxWidth().height(228.dp)) {
                drawIntoCanvas {
                    val native = it.nativeCanvas
                    native.save()
                    native.scale(density, density)
                    FunctionPlot.draw(native, card.copy(x = 0f, y = 0f, width = size.width / density,
                        height = size.height / density), state.isDarkUi)
                    native.restore()
                }
            }
        } else {
            Box(Modifier.fillMaxWidth().height(228.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text(preview?.exceptionOrNull()?.message ?: "正在绘图…", color = MaterialTheme.colorScheme.error)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            listOf("x 最小", "x 最大", "y 最小", "y 最大").forEachIndexed { i, name ->
                OutlinedTextField(limits[i], { v -> limits = limits.toMutableList().also { it[i] = v } },
                    Modifier.weight(1f), label = { Text(name) }, singleLine = true)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = spacing) {
            Button(enabled = card != null, onClick = {
                card?.let(actions::onSaveGraph)
                state.activeSheet = null
            }) { Text(if (editing == null) "插入函数图像" else "保存图像") }
            OutlinedButton(enabled = card != null, onClick = {
                card?.let { actions.onSendLatexToGeoGebra(it.expressions[selected]) }
                state.activeSheet = null
            }) { Text("发到 GeoGebra") }
            TextButton(onClick = { limits = listOf("-6", "6", "-5", "7") }) { Text("重置范围") }
        }
        HorizontalDivider()
        if (card != null && card.expressions.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = spacing) {
                card.expressions.forEachIndexed { i, s ->
                    FilterChip(selected == i, { selected = i }, label = { Text("${'f'+i}(x) = $s") })
                }
            }
        }
        Text("三角函数用弧度，log 为常用对数。方程按左边减右边绘图。零点与交点在当前 x 范围内数值搜索，交点取所选曲线与下一条。", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = spacing) {
            OutlinedTextField(a, { a = it }, Modifier.weight(1f), label = { Text("求值点 / 积分下限 a") }, singleLine = true)
            OutlinedTextField(b, { b = it }, Modifier.weight(1f), label = { Text("积分上限 b") }, singleLine = true)
        }
        GraphAction.entries.chunked(5).forEach { group ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = spacing) {
                group.forEach { op ->
                    FilterChip(selected = command == op, enabled = card != null &&
                        (op != GraphAction.CROSS || card.expressions.size > 1),
                        onClick = { command = op }, label = { Text(op.label) })
                }
            }
        }
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth()) {
            SelectionContainer {
                Text(result?.text ?: if (command != null) "计算中…" else "选择计算项目，原函数支持 32 次以内的多项式。",
                    Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = spacing) {
            result?.latex?.let { latex ->
                Button(onClick = { actions.onInsertFormulaBlocks(latex); state.activeSheet = null }) { Text("插入结果为公式") }
            }
            result?.curve?.let { expr ->
                OutlinedButton(enabled = card != null && card.expressions.size < 6 && expr !in card.expressions,
                    onClick = { input += ", $expr" }) { Text("叠加到图像") }
            }
        }
    }
}
