package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.math.MathExpressionEngine
import java.math.BigDecimal

internal fun calculateArithmetic(expression: String): String {
    require(expression.isNotBlank()) { "请输入算式" }
    val parsed = MathExpressionEngine.parse(expression)
    fun hasVariable(e: MathExpressionEngine.Expr): Boolean = when (e) {
        is MathExpressionEngine.Expr.Var -> true
        is MathExpressionEngine.Expr.Num -> false
        is MathExpressionEngine.Expr.Neg -> hasVariable(e.e)
        is MathExpressionEngine.Expr.Bin -> hasVariable(e.l) || hasVariable(e.r)
        is MathExpressionEngine.Expr.Call -> hasVariable(e.arg)
    }
    require(!hasVariable(parsed)) { "算式中不能包含未知数" }
    val value = MathExpressionEngine.evaluate(parsed)
    require(value.isFinite()) { "结果无定义" }
    return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
}

@Composable
internal fun CalculatorSheet() {
    var expression by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    fun calculate() {
        result = runCatching {
            calculateArithmetic(expression)
        }.getOrElse { it.message ?: "无法计算，请检查算式" }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("计算器", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(expression, { expression = it; result = "" }, Modifier.fillMaxWidth(),
            label = { Text("算式") }, singleLine = true)
        Text(result.ifBlank { "输入算式后计算" }, style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary)
        listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"),
            listOf("1", "2", "3", "−"), listOf("0", ".", "(", ")"),
            listOf("清空", "⌫", "+", "=" )).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    FilledTonalButton(onClick = {
                        when (key) {
                            "清空" -> { expression = ""; result = "" }
                            "⌫" -> { expression = expression.dropLast(1); result = "" }
                            "=" -> calculate()
                            else -> { expression += when (key) { "÷" -> "/"; "×" -> "*"; "−" -> "-"; else -> key }; result = "" }
                        }
                    }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) { Text(key) }
                }
            }
        }
    }
}
