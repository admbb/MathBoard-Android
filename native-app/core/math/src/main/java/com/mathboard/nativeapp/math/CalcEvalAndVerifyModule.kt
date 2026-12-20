package com.mathboard.nativeapp.math

import kotlin.math.*
import kotlin.random.Random

object CalcEvalAndVerifyModule {
    fun variables(s: String) =
        Regex("[a-zA-Z]+")
            .findAll(s)
            .map { it.value }
            .filter { it.all { c -> c in "xyzabctn" } && it != "tan" }
            .flatMap { it.toList() }
            .map { it.toString() }
            .distinct()
            .toList()

    fun substitute(raw: String, args: Map<String, String>): String {
        if (args.isEmpty()) return raw
        val s =
            Regex("[a-zA-Z]+").replace(raw) { m ->
                if (m.value == "tan" || m.value.any { it.toString() !in args }) m.value
                else m.value.toList().joinToString("*") { "(" + args.getValue(it.toString()) + ")" }
            }
        return s.replace(Regex("""(?<=[0-9)])(?=\()"""), "*")
    }

    fun verify(raw: String, unit: AngleUnit = AngleUnit.RAD): Lesson {
        val parts = raw.split("?=")
        require(parts.size == 2) { "请输入左右两式" }
        val vars = variables(raw)
        var valid = 0
        val target = if (vars.isEmpty()) 1 else 12
        val random = Random(raw.hashCode())
        val lhs = CalcLatexFormatter.tex(raw)
        repeat(if (target == 1) 1 else 240) {
            val values = vars.associateWith { random.nextInt(-120, 121).toString() + "/10" }
            val pair =
                runCatching {
                        parts.map {
                            ScientificCalcEngine.evaluate(
                                CalcLatexFormatter.clean(substitute(it, values)),
                                unit,
                            )
                        }
                    }
                    .getOrNull() ?: return@repeat
            val (a, b) = pair
            if (!a.value.isFinite() || !b.value.isFinite()) return@repeat
            val equal =
                if (a.rational != null && b.rational != null) a.rational == b.rational
                else abs(a.value - b.value) <= 1e-11
            if (!equal)
                return Lesson(
                    lhs,
                    "不等",
                    steps =
                        listOf(
                            values.entries.joinToString(),
                            "左=" + a.answerTex + ", 右=" + b.answerTex,
                        ),
                    verified = false,
                    relation = " ⇒ ",
                )
            if (++valid == target)
                return Lesson(
                    lhs,
                    if (target == 1) if (a.rational != null && b.rational != null) "相等" else "数值相等"
                    else "抽样吻合",
                    if (target == 1) "" else "12 组，非证明",
                    verified = true,
                    relation = " ⇒ ",
                )
        }
        error("有效取值不足，请检查定义域或表达式")
    }
}
