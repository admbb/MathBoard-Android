package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal fun calculateArithmetic(expression: String): String =
    java.math.BigDecimal.valueOf(ScientificCalcEngine.evaluate(expression).value)
        .stripTrailingZeros()
        .toPlainString()

internal class CalculatorInputs {
    var tab by mutableIntStateOf(0)
    var input by mutableStateOf(TextFieldValue())
    var angle by mutableStateOf(AngleUnit.DEG)
    var ans by mutableStateOf<CalcResult?>(null)
    var confirmed by mutableStateOf<CalcResult?>(null)
    var decimal by mutableStateOf(false)
    var pending by mutableStateOf(false)
    var keyboard by mutableStateOf(false)
    val history = mutableStateListOf<Pair<String, CalcResult>>()
    var kind by mutableIntStateOf(0)
    val equations = listOf(3, 6, 12).map { List(it) { "" }.toMutableStateList() }
    var data by mutableStateOf("")
    val table = mutableStateListOf("x^2", "-5", "5", "1")

    fun edit(next: TextFieldValue) {
        pending = false
        input = next
        confirmed = null
        decimal = false
    }

    fun type(key: String) {
        val prev = input
        val range = prev.selection
        val prefix =
            if (confirmed != null && key in listOf("+", "−", "×", "÷", "^", "^2", "!")) "Ans"
            else if (confirmed != null && key != "⌫") "" else prev.text.take(range.min)
        val suffix = if (confirmed != null && key != "⌫") "" else prev.text.drop(range.max)
        val before =
            when (key) {
                "C" -> ""
                "⌫" -> if (range.collapsed) prefix.dropLast(1) else prefix
                else -> prefix + key
            }
        edit(TextFieldValue(before + if (key == "C") "" else suffix, TextRange(before.length)))
    }

    fun confirm(result: CalcResult) {
        ans = result
        confirmed = result
        history.add(0, input.text to result)
        if (history.size > 20) history.removeAt(20)
    }
}

@Composable
private fun <T> compute(key: Any, block: () -> T): Result<T>? {
    var output by remember(key) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(key) {
        delay(20)
        output = withContext(Dispatchers.Default) { runCatching(block) }
    }
    return output
}

@Composable
internal fun CalculatorSheet(s: CalculatorInputs, insert: (String) -> Unit, extraHeight: Float) {
    val add = insert
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        GeminiSegmentedTabs(listOf("计算", "方程", "统计", "数表"), s.tab, { s.tab = it })
    }
    Spacer(Modifier.height(8.dp))
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (s.tab == 0) Arithmetic(s, add, extraHeight) else Analysis(s, add)
        Spacer(Modifier.height(5.dp))
    }
}

@Composable
private fun Arithmetic(s: CalculatorInputs, add: (String) -> Unit, extraHeight: Float) {
    val expr = s.input.text
    val palette = MaterialTheme.colorScheme
    val unit = s.angle
    val ans = s.ans
    val evaluation =
        compute(Triple(expr, unit, ans)) { ScientificCalcEngine.evaluate(expr, unit, ans) }
    val result = s.confirmed ?: evaluation?.getOrNull()
    LaunchedEffect(evaluation, s.pending) {
        if (s.pending && evaluation != null) {
            s.pending = false
            result?.let(s::confirm)
        }
    }
    val reverse =
        if (result != null && result.rational == null && !result.exactDisplay.contains("√"))
            ScientificCalcEngine.fraction(result.value)
        else null
    val alternate =
        reverse?.takeUnless { it.integer }?.toString() ?: result?.approxDisplay.orEmpty()
    Surface(shape = GeminiTokens.CardShape, color = palette.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Column(
                Modifier.fillMaxWidth()
                    .height((34f + extraHeight).dp)
                    .verticalScroll(rememberScrollState())
            ) {
                for ((text, r) in s.history) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text,
                            Modifier.weight(1f).clickable {
                                s.edit(TextFieldValue(text, TextRange(text.length)))
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = palette.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Text(
                            " = " + r.exactDisplay,
                            Modifier.widthIn(max = 155.dp).clickable {
                                s.ans = r
                                s.edit(TextFieldValue("Ans", TextRange(3)))
                            },
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = palette.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (s.history.isEmpty())
                    Text(
                        "长按科学键可选择更多函数",
                        color = palette.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (
                    expr.contains("C(") ||
                        expr.contains("gcd(") ||
                        expr.contains("lcm(") ||
                        expr.contains("nPr(")
                ) {
                    TextButton(
                        { s.type(",") },
                        Modifier.size(32.dp),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(",", fontSize = 22.sp)
                    }
                }
                key(s.keyboard) {
                    androidx.compose.foundation.text.BasicTextField(
                        s.input,
                        { next -> if (next.text == expr) s.input = next else s.edit(next) },
                        Modifier.weight(1f).heightIn(min = 30.dp),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(showKeyboardOnFocus = s.keyboard),
                        textStyle =
                            MaterialTheme.typography.titleMedium.copy(color = palette.onSurface),
                        decorationBox = { field ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (expr.isEmpty()) Text("输入算式", color = palette.outline)
                                field()
                            }
                        },
                    )
                }
                IconButton({ s.keyboard = !s.keyboard }, Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Keyboard,
                        "切换系统键盘",
                        tint = if (s.keyboard) palette.primary else palette.outline,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().height(38.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (result != null) {
                    val flip = s.decimal && alternate.isNotBlank()
                    Text(
                        if (flip) alternate else result.exactDisplay,
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.primary,
                    )
                    Text(
                        if (flip) result.exactDisplay else alternate,
                        Modifier.widthIn(max = 130.dp).horizontalScroll(rememberScrollState()),
                        color = palette.onSurfaceVariant,
                        fontSize = 14.sp,
                    )
                } else if (expr.isNotBlank())
                    Text(
                        evaluation?.exceptionOrNull()?.message.orEmpty(),
                        color = palette.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val pad = PaddingValues(horizontal = 3.dp)
        OutlinedButton(
            { s.decimal = !s.decimal },
            Modifier.weight(1f),
            enabled = alternate.isNotBlank(),
            contentPadding = pad,
        ) {
            Text("S⇔D")
        }
        OutlinedButton(
            {
                s.angle = if (unit == AngleUnit.DEG) AngleUnit.RAD else AngleUnit.DEG
                s.edit(s.input)
            },
            Modifier.weight(1f),
            contentPadding = pad,
        ) {
            Text(unit.name)
        }
        OutlinedButton(
            { s.type("Ans") },
            Modifier.weight(.85f),
            enabled = ans != null,
            contentPadding = pad,
        ) {
            Text("Ans")
        }
        Button(
            { result?.let { add(ScientificCalcEngine.formatToLatex(expr, it)) } },
            Modifier.weight(1.85f),
            enabled = result != null,
            contentPadding = pad,
        ) {
            Text("+ 插入画布")
        }
    }
    for ((index, line) in
        listOf(
                "x² xʸ √ π sin",
                "cos tan ln nCr GCD",
                "7 8 9 ÷ ⌫",
                "4 5 6 × (",
                "1 2 3 − )",
                "C 0 . + =",
            )
            .withIndex()) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            for (label in line.split(" ")) {
                CalcKey(label, index < 2, Modifier.weight(1f)) { token ->
                    if (token != "=") s.type(token)
                    else if (result != null) s.confirm(result)
                    else if (evaluation == null) s.pending = true
                }
            }
        }
    }
}

private val keyValues =
    mapOf(
        "x²" to "^2",
        "xʸ" to "^",
        "√" to "sqrt(",
        "sin" to "sin(",
        "cos" to "cos(",
        "tan" to "tan(",
        "ln" to "ln(",
        "nCr" to "C(",
        "GCD" to "gcd(",
    )
private val alternatives =
    mapOf(
        "π" to listOf("e"),
        "nCr" to listOf("nPr(", "!"),
        "GCD" to listOf("lcm(", "factor("),
        "sin" to listOf("asin("),
        "cos" to listOf("acos("),
        "tan" to listOf("atan("),
        "." to listOf(","),
    )

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalcKey(label: String, science: Boolean, modifier: Modifier, send: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val alt = alternatives[label]
    val p = MaterialTheme.colorScheme
    val (bg, fg) =
        when {
            label == "=" -> p.primary to p.onPrimary
            label == "C" -> p.errorContainer to p.onErrorContainer
            science -> p.tertiaryContainer.copy(alpha = .55f) to p.onTertiaryContainer
            label.first().isDigit() || label == "." -> p.surfaceContainerHigh to p.onSurface
            else -> p.secondaryContainer to p.onSecondaryContainer
        }
    Box(modifier) {
        Surface(shape = GeminiTokens.FieldShape, color = bg, contentColor = fg) {
            Box(
                Modifier.fillMaxWidth()
                    .height(if (science) 37.dp else 44.dp)
                    .combinedClickable(
                        onClick = { send(keyValues[label] ?: label) },
                        onLongClick =
                            if (alt == null) null
                            else {
                                { menu = true }
                            },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = if (science) 16.sp else 20.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (label == ".")
                    Text(
                        ",",
                        Modifier.align(Alignment.TopEnd).padding(end = 8.dp),
                        fontSize = 12.sp,
                    )
            }
        }
        if (alt != null)
            DropdownMenu(menu, { menu = false }) {
                alt.forEach { value ->
                    DropdownMenuItem(
                        { Text(value) },
                        {
                            menu = false
                            send(value)
                        },
                    )
                }
            }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    multi: Boolean = false,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        change,
        modifier,
        label = { Text(label, maxLines = 1) },
        shape = GeminiTokens.FieldShape,
        singleLine = !multi,
        minLines = if (multi) 3 else 1,
        maxLines = if (multi) 5 else 1,
    )
}

@Composable
private fun Analysis(s: CalculatorInputs, add: (String) -> Unit) {
    val report: Result<CalcReport>?
    when (s.tab) {
        1 -> {
            GeminiSegmentedTabs(listOf("一元二次", "二元一次", "三元一次"), s.kind, { s.kind = it })
            val kind = s.kind
            val fields = s.equations[kind]
            val values = fields.toList()
            val n = kind + 1
            Text(
                if (kind == 0) "ax² + bx + c = 0"
                else if (kind == 1) "ax + by = d" else "ax + by + cz = d",
                style = MaterialTheme.typography.titleMedium,
            )
            val labels =
                when (kind) {
                    0 -> "abc"
                    1 -> "abd"
                    else -> "abcd"
                }
            repeat(n) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEachIndexed { col, ch ->
                        val index = row * labels.length + col
                        Field(ch.toString(), fields[index], Modifier.weight(1f)) {
                            fields[index] = it
                        }
                    }
                }
            }
            report =
                compute(kind to values) {
                    if (kind == 0) ScientificCalcEngine.quadratic(values)
                    else ScientificCalcEngine.linear(values, n)
                }
        }
        2 -> {
            val data = s.data
            val count = remember(data) { data.split(Regex("[\\s,，]+")).count { it.isNotBlank() } }
            Surface(
                shape = GeminiTokens.CardShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Text("已录入 $count 个数", Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
            }
            Field("空格、逗号或换行分隔", data, Modifier.fillMaxWidth(), true) { s.data = it }
            report = compute(data) { ScientificCalcEngine.statistics(data) }
        }
        else -> {
            val values = s.table.toList()
            Field("f(x) · 弧度制", values[0], Modifier.fillMaxWidth()) { s.table[0] = it }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("起点", "终点", "步长").forEachIndexed { i, label ->
                    Field(label, values[i + 1], Modifier.weight(1f)) { s.table[i + 1] = it }
                }
            }
            report =
                compute(values) {
                    ScientificCalcEngine.table(values[0], values[1], values[2], values[3])
                }
        }
    }
    val result = report?.getOrNull()
    if (result == null) {
        Text(report?.exceptionOrNull()?.message.orEmpty(), color = MaterialTheme.colorScheme.error)
        return
    }
    Button(
        {
            // NativeMathRenderer handles paired scripts but not array environments.
            val tex =
                if (s.tab != 3) result.latex.replace(",\\quad ", ",")
                else
                    "{\\quad}^{x}_{f(x)}\\quad " +
                        result.rows.take(10).joinToString("") { (x, y) ->
                            "{\\quad}^{" +
                                Rational.parse(x).tex() +
                                "}_{" +
                                (if (y == "未定义") "\\text{未定义}" else y) +
                                "}"
                        }
            add(tex)
        },
        Modifier.fillMaxWidth(),
    ) {
        Text(if (s.tab == 3 && result.rows.size > 10) "+ 插入前 10 行" else "+ 插入画布")
    }
    GeminiSectionCard {
        if (s.tab == 3)
            Row {
                Text("x", Modifier.weight(1f))
                Text("f(x)")
            }
        for ((label, value) in result.rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    label,
                    Modifier.widthIn(max = 145.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    value,
                    Modifier.horizontalScroll(rememberScrollState()),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
