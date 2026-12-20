package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.math.*
import com.mathboard.nativeapp.storage.SettingsRepository
import kotlinx.coroutines.*

fun calculateArithmetic(expression: String) =
    java.math.BigDecimal.valueOf(ScientificCalcEngine.evaluate(expression).value)
        .stripTrailingZeros()
        .toPlainString()

internal data class Record(val id: Int, val raw: String, val result: Lesson)

internal class CalculatorInputs {
    var stage by mutableIntStateOf(1)
    var panel by mutableStateOf("")
    var input by mutableStateOf(TextFieldValue())
    var keyboard by mutableStateOf(false)
    var calc by mutableStateOf(false)
    var focus by mutableStateOf("")
    var params = mutableStateMapOf<String, String>()
    var committed by mutableStateOf(false)
    var submit by mutableStateOf(false)
    var operation by mutableStateOf("")
    var angle by mutableStateOf(AngleUnit.DEG)
    val history = mutableStateListOf<Record>()
    var number = 0
    val table = mutableStateListOf("x^2", "-5", "5", "1")
    var initialEquation by mutableStateOf("")

    fun reset() {
        committed = false
        submit = false
    }

    fun fill(raw: String) {
        reset()
        calc = false
        focus = ""
        params.clear()
        input = TextFieldValue(raw, TextRange(raw.length))
    }

    fun key(k: String) {
        if (k == "=") {
            submit = true
            keyboard = false
            return
        }
        if (k == "AC") {
            fill("")
            return
        }
        if (calc && focus.isNotEmpty()) {
            val t = params[focus].orEmpty()
            params[focus] =
                when {
                    k == "⌫" -> t.dropLast(1)
                    k.startsWith("#") -> k
                    else -> t + k
                }
            reset()
            return
        }
        if (committed && k != "⌫") {
            val last = history.firstOrNull()
            fill(
                if (last?.result?.reference != null && k in listOf("+", "−", "×", "÷", "^", "!"))
                    "#${last.id}"
                else ""
            )
        }
        val sel = input.selection
        val left = input.text.take(sel.min)
        val p =
            when (k) {
                "⌫" -> if (sel.collapsed) left.dropLast(1) else left
                else -> left + k
            }
        fill(p + input.text.drop(sel.max))
        input = input.copy(selection = TextRange(p.length))
    }
}

@Composable
internal fun <T> compute(key: Any, block: () -> T): Result<T>? {
    var value by remember(key) { mutableStateOf<Result<T>?>(null) }
    LaunchedEffect(key) {
        delay(45)
        value = withContext(Dispatchers.Default) { runCatching(block) }
    }
    return value
}

@Composable
internal fun KeyGrid(
    keys: List<String>,
    cols: Int,
    height: Int = 42,
    active: String = "",
    send: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    keys.chunked(cols).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            line.forEach { k ->
                val main = k == "=" || k == "求解 ="
                val bg =
                    when {
                        main -> c.primary
                        k == "AC" -> c.errorContainer
                        k.first().isDigit() || k == "." -> c.surfaceContainerHigh
                        else -> c.primaryContainer
                    }
                Surface(
                    onClick = { send(k) },
                    modifier = Modifier.weight(1f).height(height.dp),
                    shape = GeminiTokens.FieldShape,
                    color = bg,
                    border = if (k == active) BorderStroke(2.dp, c.primary) else null,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            k,
                            fontSize = if (k.length > 2) 13.sp else 17.sp,
                            maxLines = 1,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LessonView(
    r: Lesson?,
    add: (String) -> Unit,
    error: String? = null,
    question: String = "",
    identity: Any? = r,
) {
    val c = MaterialTheme.colorScheme
    var expanded by remember(identity) { mutableStateOf(false) }
    var index by remember(identity) { mutableIntStateOf(0) }
    if (expanded)
        Surface(shape = GeminiTokens.CardShape, color = c.primaryContainer.copy(alpha = .45f)) {
            Column(Modifier.padding(10.dp)) {
                r?.steps?.forEach {
                    CalcMathText(
                        it,
                        Modifier.fillMaxWidth()
                            .height(if (it.contains("\\begin")) 100.dp else 40.dp),
                        16,
                    )
                }
            }
        }
    Row(
        Modifier.fillMaxWidth()
            .height(
                if (r?.answer?.contains("matrix}") == true) 108.dp
                else if (r?.answer?.contains("cases}") == true) 76.dp else 52.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (r != null) {
            if (r.verified != null)
                Surface(
                    shape = CircleShape,
                    color = if (r.verified == true) GeminiTokens.StatusGreen else c.error,
                ) {
                    Text(
                        (if (r.verified == true) "✓ " else "✗ ") + r.answer,
                        Modifier.padding(10.dp),
                        color = androidx.compose.ui.graphics.Color.White,
                    )
                }
            else
                CalcMathText(
                    r.forms.getOrNull(index) ?: r.answer,
                    Modifier.weight(1f).fillMaxHeight(),
                    26,
                    c.primary,
                )
            if (r.secondary.isNotBlank())
                CalcMathText(
                    if (index == 0) r.secondary else r.answer,
                    Modifier.fillMaxWidth(.4f).fillMaxHeight(),
                    15,
                    c.onSurfaceVariant,
                    right = true,
                )
        } else
            Text(
                error ?: "等待输入",
                color = if (error == null) c.onSurfaceVariant else c.error,
                fontSize = 13.sp,
                maxLines = 2,
            )
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton({ index = (index + 1) % r!!.forms.size }, enabled = (r?.forms?.size ?: 0) > 1) {
            Text("S↔D")
        }
        TextButton(
            { expanded = !expanded },
            enabled = r?.steps?.isNotEmpty() == true,
            contentPadding = PaddingValues(4.dp),
        ) {
            Text(if (expanded) "收起步骤" else "展开步骤")
        }
        Button(
            { add(r?.board(expanded, index) ?: question) },
            Modifier.weight(1f),
            enabled = r != null || question.isNotBlank(),
            contentPadding = PaddingValues(4.dp),
        ) {
            Text("插入板书")
        }
    }
}

@Composable
internal fun CalculatorSheet(
    s: CalculatorInputs,
    insert: (String) -> Unit,
    extraHeight: Float,
    state: CalculatorWindowState,
) {
    val ctx = LocalContext.current
    val prefs = remember { SettingsRepository(ctx).general }
    fun stage(i: Int) {
        s.stage = i
        s.panel = ""
        s.angle = if (i < 2) AngleUnit.DEG else AngleUnit.RAD
        s.reset()
        s.calc = false
        s.focus = ""
    }
    LaunchedEffect(Unit) { stage(prefs.getInt("calculator_stage", 1).coerceIn(0, 3)) }
    LaunchedEffect(state.calculatorSeed) {
        val seed = state.calculatorSeed ?: return@LaunchedEffect
        state.calculatorSeed = null
        s.panel = ""
        s.fill(seed)
        s.keyboard = false
        if ('=' in seed) {
            s.initialEquation = seed
            s.panel = "方程"
        } else s.submit = true
    }
    val add = insert
    if (s.panel.isEmpty())
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GeminiSegmentedTabs(
                listOf("小学", "初中", "高中", "大学"),
                s.stage,
                {
                    stage(it)
                    prefs.edit().putInt("calculator_stage", it).apply()
                },
            )
        }
    else
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({
                s.panel = ""
                s.initialEquation = ""
            }) {
                Text("‹ 返回")
            }
            Text(if (s.panel == "方程") "方程求解" else s.panel, fontWeight = FontWeight.SemiBold)
        }
    Spacer(Modifier.height(6.dp))
    key(s.panel) {
        Column(
            Modifier.fillMaxSize()
                .then(
                    if (s.panel.isEmpty()) Modifier
                    else Modifier.verticalScroll(rememberScrollState())
                ),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            when (s.panel) {
                "" -> MainKeys(s, add, extraHeight)
                "方程" -> CalcEquationSolverPanel(s, add)
                "矩阵" -> MatrixPanel(s, add)
                "TABLE" -> CalcTableMode(s, state, add)
                else -> SpecialPanel(s, state, add)
            }
        }
    }
}

@Composable
private fun ColumnScope.MainKeys(s: CalculatorInputs, add: (String) -> Unit, extra: Float) {
    val raw = s.input.text
    val args = if (s.calc) s.params.toMap() else emptyMap()
    val refs = s.history.mapNotNull { h -> h.result.reference?.let { h.id to it } }.toMap()
    val angle = s.angle
    val stage = s.stage
    val output =
        compute(listOf(raw, args, stage, angle, s.calc)) {
            require(raw.isNotBlank()) { "请输入算式" }
            TeachingCalcEngine.calculate(raw, stage, refs, args, angle)
        }
    val r = output?.getOrNull()
    LaunchedEffect(s.submit, output) {
        if (s.submit && output != null) {
            if (r != null) {
                s.history.add(0, Record(++s.number, raw, r))
                if (s.history.size > 30) s.history.removeAt(30)
                s.committed = true
            }
            s.submit = false
        }
    }
    val c = MaterialTheme.colorScheme
    val display = rememberScrollState()
    LaunchedEffect(display.maxValue) { display.scrollTo(display.maxValue) }
    Column(Modifier.weight(1f).verticalScroll(display)) {
        Surface(shape = GeminiTokens.CardShape, color = c.surfaceContainer) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
                if (s.history.isNotEmpty())
                    Column(Modifier.heightIn(max = 56.dp).verticalScroll(rememberScrollState())) {
                        s.history.forEach { h ->
                            Row(
                                Modifier.height(28.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CalcMathText(
                                    h.result.lhs,
                                    Modifier.weight(1f).fillMaxHeight().clickable { s.fill(h.raw) },
                                    14,
                                    c.onSurfaceVariant,
                                )
                                CalcMathText(
                                    h.result.relation + h.result.answer,
                                    Modifier.weight(1f).fillMaxHeight(),
                                    14,
                                    when (h.result.verified) {
                                        true -> GeminiTokens.StatusGreen
                                        false -> c.error
                                        else -> c.onSurfaceVariant
                                    },
                                    right = true,
                                )
                                if (h.result.reference != null)
                                    Text(
                                        "#${h.id}",
                                        Modifier.padding(start = 6.dp)
                                            .clip(CircleShape)
                                            .background(c.primaryContainer)
                                            .clickable { s.key("#${h.id}") }
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                        color = c.onPrimaryContainer,
                                        fontSize = 12.sp,
                                    )
                            }
                        }
                    }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CalcMathText(
                        if (raw.isEmpty()) "0" else CalcLatexFormatter.tex(raw),
                        Modifier.weight(1f).height(45.dp),
                        20,
                        scroll = true,
                    )
                    IconButton({ s.keyboard = !s.keyboard }, Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Keyboard, "键盘输入")
                    }
                }
                if (s.keyboard)
                    OutlinedTextField(
                        s.input,
                        {
                            s.input = it
                            s.reset()
                            s.calc = false
                            s.focus = ""
                        },
                        Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = GeminiTokens.FieldShape,
                    )
                val chips =
                    Regex("#(\\d+)")
                        .findAll(raw)
                        .mapNotNull { m ->
                            refs[m.groupValues[1].toIntOrNull()]?.let { "${m.value} · $it" }
                        }
                        .distinct()
                        .toList()
                if (chips.isNotEmpty())
                    Text(
                        chips.joinToString("  "),
                        Modifier.clip(CircleShape).background(c.primaryContainer).padding(6.dp),
                        fontSize = 12.sp,
                        color = c.onPrimaryContainer,
                    )
                if (s.calc) {
                    Text("CALC 代入求值", color = c.primary, fontSize = 13.sp)
                    val names = CalcEvalAndVerifyModule.variables(raw)
                    if (names.isEmpty()) Text("先输入含 x、y 等变量的算式", fontSize = 12.sp)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        names.forEach { v ->
                            Slot(
                                "$v = " +
                                    s.params[v].orEmpty().let { value ->
                                        val ref =
                                            value.removePrefix("#").toIntOrNull()?.takeIf {
                                                value.startsWith("#")
                                            }
                                        if (ref != null && ref in refs) "$value · ${refs[ref]}"
                                        else value
                                    },
                                s.focus == v,
                                Modifier.width(102.dp),
                            ) {
                                s.focus = v
                            }
                        }
                    }
                }
            }
        }
        LessonView(
            r,
            add,
            if (s.calc && CalcEvalAndVerifyModule.variables(raw).any { args[it].isNullOrBlank() })
                "请填写参数"
            else if (raw.isNotEmpty() && output?.isFailure == true)
                output.exceptionOrNull()?.message ?: "请检查算式"
            else null,
            identity = listOf(raw, args, stage, angle),
        )
    }
    val keyboard =
        when (stage) {
            0 -> "a/b ÷R 质因 GCD 7 8 9 ÷ 4 5 6 × 1 2 3 − 0 . ⌫ + AC ( ) ="
            1 -> "CALC ?= 方程 √ °′″ x y ^ ( ) 7 8 9 ÷ ⌫ 4 5 6 × a/b 1 2 3 − AC 0 . π + ="
            2 -> "CALC ?= 方程 TABLE ∑ x y ^ nCr √ 7 8 9 ÷ ⌫ 4 5 6 × ( 1 2 3 − ) 0 . AC + ="
            else -> "矩阵 A⁻¹ det RREF ∑ d/dx ∫ lim x ^ 7 8 9 ÷ ⌫ 4 5 6 × ( 1 2 3 − ) 0 . AC + ="
        }
    fun press(k: String) {
        when (k) {
            "方程",
            "TABLE" -> {
                s.panel = k
                s.keyboard = false
            }
            "矩阵",
            "A⁻¹",
            "det",
            "RREF" -> {
                s.operation = if (k == "矩阵") "A⁻¹" else k
                s.panel = "矩阵"
            }
            "CALC" -> {
                s.keyboard = false
                s.calc = !s.calc
                s.focus =
                    if (s.calc) CalcEvalAndVerifyModule.variables(raw).firstOrNull().orEmpty()
                    else ""
                s.params.clear()
                s.reset()
            }
            "随机出一题" -> s.fill(TeachingCalcEngine.fractionQuestion())
            "统计",
            "三元一次" -> s.panel = k
            "DEG",
            "RAD" -> s.angle = if (angle == AngleUnit.DEG) AngleUnit.RAD else AngleUnit.DEG
            in HighSchoolCalcModule.presets -> {
                s.operation = k
                s.panel = "专项计算"
            }
            else ->
                s.key(
                    when (k) {
                        "a/b" -> "/"
                        "√" -> "sqrt("
                        "质因" -> "factor("
                        "°′″" -> "°"
                        "GCD",
                        "LCM",
                        "nCr",
                        "nPr",
                        "sin",
                        "cos",
                        "tan",
                        "ln",
                        "asin",
                        "acos",
                        "atan" -> "$k("
                        else -> k
                    }
                )
        }
    }
    val extras =
        when (stage) {
            0 -> "随机出一题 , LCM"
            1 -> "$angle , sin cos tan ' \" ! 统计 三元一次 TABLE asin acos atan ln"
            2 -> "$angle , π sin cos tan ln ! nPr 复数+ 向量模 二项概率 Φ 统计 三元一次"
            else -> "π , sin cos tan ln ! TABLE 泰勒 回归 统计 三元一次"
        }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        extras.split(' ').forEach { k ->
            Surface(onClick = { press(k) }, shape = CircleShape, color = c.surfaceContainerHigh) {
                Text(
                    k,
                    Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    fontSize = 13.sp,
                    color = c.onSurfaceVariant,
                )
            }
        }
    }
    KeyGrid(
        keyboard.split(' '),
        if (stage == 0) 4 else 5,
        if (s.calc) 35 else (36 + (extra / 10).toInt()).coerceIn(29, 44),
        if (s.calc) "CALC" else "",
        ::press,
    )
}
