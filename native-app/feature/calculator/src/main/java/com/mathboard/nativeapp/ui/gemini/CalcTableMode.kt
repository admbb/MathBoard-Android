package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.math.*


@Composable
internal fun CalcTableMode(
    s: CalculatorInputs,
    state: CalculatorWindowState,
    add: (String) -> Unit,
) {
    val v = s.table.toList()
    Field("函数 f(x) 或数列 a(n)", v[0], Modifier.fillMaxWidth()) { s.table[0] = it }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("起点", "终点", "步长").forEachIndexed { i, k ->
            Field(k, v[i + 1], Modifier.weight(1f)) { s.table[i + 1] = it }
        }
    }
    val expr = v[0].replace(Regex("""(?<![a-z])n(?![a-z])"""), "x")
    val out =
        compute(v) {
            ScientificCalcEngine.table(expr, v[1], v[2], v[3]).rows.map { (x, y) ->
                val exact =
                    runCatching {
                            ScientificCalcEngine.evaluate(
                                    CalcEvalAndVerifyModule.substitute(expr, mapOf("x" to x)),
                                    AngleUnit.RAD,
                                )
                                .answerTex
                        }
                        .getOrNull()
                listOf(Rational.parse(x).tex(), exact ?: y, y)
            }
        }
    val rows = out?.getOrNull()
    if (rows == null) Text(out?.exceptionOrNull()?.message.orEmpty())
    else {
        Row {
            TextButton({ state.plotCalc(expr) }) { Text("发送绘图") }
            Button({
                add(
                    "f(x)=" +
                        CalcLatexFormatter.tex(expr) +
                        "\\\\" +
                        rows.take(10).chunked(5).joinToString("\\\\") { part ->
                            "\\begin{bmatrix}" +
                                part.joinToString("\\\\") { it.take(2).joinToString("&") } +
                                "\\end{bmatrix}"
                        }
                )
            }) {
                Text("插入前 10 行")
            }
        }
        Row { listOf("x", "f(x)", "近似值").forEach { Text(it, Modifier.weight(1f)) } }
        rows.forEach { row ->
            Row { row.forEach { CalcMathText(it, Modifier.weight(1f).height(36.dp), 15) } }
        }
    }
}
