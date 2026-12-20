package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.math.*

@Composable
internal fun Field(
    name: String,
    value: String,
    mod: Modifier = Modifier,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        change,
        mod,
        label = { Text(name, fontSize = 12.sp) },
        shape = GeminiTokens.FieldShape,
        singleLine = true,
    )
}

@Composable
internal fun MatrixPanel(s: CalculatorInputs, add: (String) -> Unit) {
    var n by remember { mutableIntStateOf(2) }
    val data = remember {
        List(2) { List(16) { if (it % 5 == 0) "1" else "0" }.toMutableStateList() }
    }
    val op = s.operation
    var factor by remember { mutableStateOf("2") }
    GeminiSegmentedTabs(listOf("2 × 2", "3 × 3", "4 × 4"), n - 2, { n = it + 2 })
    GeminiSegmentedTabs(
        listOf("A⁻¹", "det", "rank", "RREF", "A+B", "A−B", "A×B", "kA", "A^k", "转置", "伴随"),
        op,
        { s.operation = it },
    )
    val inputs =
        data.take(if (op.endsWith("B")) 2 else 1).map { t ->
            List(n) { i -> List(n) { j -> t[i * 4 + j] } }
        }
    inputs.forEachIndexed { m, grid ->
        grid.forEachIndexed { i, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEachIndexed { j, x ->
                    Field("${if(m==0)"A" else "B"}${i+1}${j+1}", x, Modifier.weight(1f)) {
                        data[m][i * 4 + j] = it
                    }
                }
            }
        }
    }
    if ('k' in op && op != "rank") Field("k", factor) { factor = it }
    val result =
        compute(listOf(inputs, op, factor)) {
            val matrices = inputs.map { it.map { row -> row.map(Rational::parse) } }
            ExactMatrixEngine.solve(
                matrices.first(),
                op,
                matrices.last(),
                if (op in listOf("kA", "A^k")) Rational.parse(factor) else Rational(1),
            )
        }
    LessonView(result?.getOrNull(), add, result?.exceptionOrNull()?.message)
}

@Composable
private fun GeminiSegmentedTabs(options: List<String>, op: String, pick: (String) -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.horizontalScroll(scroll)) {
        GeminiSegmentedTabs(options, options.indexOf(op), { pick(options[it]) })
    }
}

@Composable
internal fun SpecialPanel(s: CalculatorInputs, state: CalculatorWindowState, add: (String) -> Unit) {
    if (s.panel == "统计" || s.panel == "三元一次") {
        val fields = remember { List(12) { "" }.toMutableStateList() }
        if (s.panel == "统计")
            OutlinedTextField(
                fields[0],
                { fields[0] = it },
                Modifier.fillMaxWidth(),
                label = { Text("数据 · 空格或逗号分隔") },
                shape = GeminiTokens.FieldShape,
            )
        else
            repeat(3) { i ->
                Row {
                    "xyzd"
                        .forEachIndexed { j, c ->
                            Field(c.toString(), fields[4 * i + j], Modifier.weight(1f)) {
                                fields[4 * i + j] = it
                            }
                        }
                }
            }
        val v = fields.toList()
        val out =
            compute(v) {
                if (s.panel == "统计") ScientificCalcEngine.statistics(v.first())
                else ScientificCalcEngine.linear(v, 3)
            }
        out?.getOrNull()?.let { r ->
            r.rows.forEach { Text(it.first + "   " + it.second) }
            Button({ add(r.latex) }) { Text("插入板书") }
        } ?: Text(out?.exceptionOrNull()?.message.orEmpty())
        return
    }
    val op = s.operation
    val presets = HighSchoolCalcModule.presets
    var text by remember(op) { mutableStateOf(presets.getValue(op)) }
    GeminiSegmentedTabs(presets.keys.toList(), op) { s.operation = it }
    val tip =
        when (op) {
            "∫",
            "∑",
            "∏" -> "表达式, 起点, 终点"
            "d/dx" -> "表达式 f(x)"
            "lim" -> "表达式, 趋近点"
            "泰勒" -> "函数名, 项数"
            "二项概率" -> "n, p, k"
            "回归" -> "x,y 数对 · 分号分隔"
            "Φ" -> "标准分数 z"
            "转直角" -> "模, 辐角（弧度）"
            else -> "分量用逗号，两组用分号"
        }
    Field("$op · $tip", text, Modifier.fillMaxWidth()) { text = it }
    val out = compute(op to text) { HighSchoolCalcModule.run(op, text) }
    val result = out?.getOrNull()
    LessonView(result, add, if (out?.isFailure == true) "请检查输入 · " + tip else null)
    if (op == "回归" && result != null)
        Button({
            state.plotCalc(
                CalcLatexFormatter.clean(result.answer.removePrefix("y=")).replace("x", "*x")
            )
        }) {
            Text("绘制回归直线")
        }
}
