package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.math.*
import kotlinx.coroutines.delay

@Composable
internal fun Slot(text: String, active: Boolean, mod: Modifier, select: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var blink by remember { mutableStateOf(true) }
    LaunchedEffect(active) {
        while (active) {
            delay(520)
            blink = !blink
        }
    }
    Surface(
        onClick = select,
        modifier = mod.height(44.dp),
        shape = GeminiTokens.FieldShape,
        color = if (active) c.primaryContainer.copy(alpha = .35f) else c.surfaceContainerLow,
        border =
            BorderStroke(if (active) 2.dp else 1.dp, if (active) c.primary else c.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CalcMathText(
                CalcLatexFormatter.tex(text),
                Modifier.weight(1f).fillMaxHeight(),
                17,
                right = true,
            )
            if (active && blink) Box(Modifier.size(2.dp, 20.dp).background(c.primary))
        }
    }
}

@Composable
internal fun CalcEquationSolverPanel(s: CalculatorInputs, add: (String) -> Unit) {
    val seed = remember {
        runCatching { EquationSolverEngine.coefficients(s.initialEquation) }.getOrNull()
    }
    var kind by remember {
        mutableIntStateOf(if (seed?.size == 6) 1 else if (s.initialEquation.isNotEmpty()) 3 else 1)
    }
    var free by remember { mutableStateOf(s.initialEquation) }
    val sets = remember { listOf(4, 6, 3).map { List(it) { "" }.toMutableStateList() } }
    LaunchedEffect(Unit) { if (seed?.size == 6) seed.forEachIndexed { i, t -> sets[1][i] = t } }
    var focus by remember { mutableIntStateOf(0) }
    var solved by remember { mutableStateOf(s.initialEquation.isNotBlank()) }
    GeminiSegmentedTabs(
        listOf("一元一次", "二元一次", "一元二次", "自由方程"),
        kind,
        {
            kind = it
            focus = 0
            solved = false
        },
        Modifier.horizontalScroll(rememberScrollState()),
    )
    val fields = sets.getOrNull(kind)
    val values = fields?.toList() ?: listOf(free)
    val preview = compute(kind to values) { EquationSolverEngine.solve(kind, values, s.stage >= 2) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (kind == 3) "含括号或分数的一次方程" else "点选蓝框填写系数", Modifier.weight(1f), fontSize = 13.sp)
        TextButton({
            val v = EquationSolverEngine.random(kind)
            if (fields == null) free = v.first() else v.forEachIndexed { i, t -> fields[i] = t }
            solved = false
            focus = 0
        }) {
            Text("随机出一题")
        }
    }
    if (fields != null) {
        val labels =
            when (kind) {
                0 -> listOf("x +", "=", "x +", "")
                1 -> listOf("x +", "y =", "")
                else -> listOf("x² +", "x +", "= 0")
            }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (kind == 1) Text("{", fontSize = 62.sp, fontWeight = FontWeight.Light)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(if (kind == 1) 2 else 1) { i ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        labels.forEachIndexed { j, label ->
                            val k = i * labels.size + j
                            Slot(fields[k], focus == k, Modifier.weight(1f)) { focus = k }
                            if (label != "") Text(label, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    } else
        OutlinedTextField(
            free,
            {
                free = it
                solved = false
            },
            Modifier.fillMaxWidth(),
            shape = GeminiTokens.FieldShape,
        )
    val lesson = preview?.getOrNull()
    LessonView(
        if (solved) lesson else null,
        add,
        if (solved) preview?.exceptionOrNull()?.message else null,
        lesson?.lhs.orEmpty(),
    )
    if (fields != null)
        KeyGrid("◀ ▶ a/b ± 7 8 9 ⌫ 4 5 6 AC 1 2 3 下一项 0 . -".split(" ") + "求解 =", 4, 33) { k ->
            val t = fields[focus]
            solved = k == "求解 ="
            when (k) {
                "◀" -> focus = (focus + fields.lastIndex) % fields.size
                "▶",
                "下一项" -> focus = (focus + 1) % fields.size
                "AC" -> {
                    fields.indices.forEach { fields[it] = "" }
                    focus = 0
                }
                "求解 =" -> Unit
                else ->
                    fields[focus] =
                        when (k) {
                            "⌫" -> t.dropLast(1)
                            "a/b" -> "$t/"
                            "±" -> if (t.startsWith('-')) t.drop(1) else "-$t"
                            else -> t + k
                        }
            }
        }
    else
        KeyGrid(
            "x + − × ÷ 7 8 9 ( ) 4 5 6 = ⌫ 1 2 3 0 AC".split(" ") +
                listOf(".", "/", "y", "^", "求解 ="),
            5,
            35,
        ) { k ->
            solved = k == "求解 ="
            free =
                when (k) {
                    "AC" -> ""
                    "⌫" -> free.dropLast(1)
                    "求解 =" -> free
                    else -> free + k
                }
        }
}
