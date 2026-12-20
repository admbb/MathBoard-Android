package com.mathboard.nativeapp.math

typealias Matrix = List<List<Rational>>

object ExactMatrixEngine {
    fun tex(a: Matrix, decimal: Boolean = false) =
        "\\begin{bmatrix}" +
            a.joinToString("\\\\") { r ->
                r.joinToString("&") { if (decimal) approx(it.decimal()) else it.tex() }
            } +
            "\\end{bmatrix}"

    private fun grid(n: Int, f: (Int, Int) -> Rational) = List(n) { i -> List(n) { j -> f(i, j) } }

    private fun minor(a: Matrix, i: Int, j: Int) =
        a.filterIndexed { k, _ -> k != i }.map { it.filterIndexed { k, _ -> k != j } }

    fun det(a: Matrix): Rational {
        if (a.size == 1) return a[0][0]
        return a.indices.fold(zero) { s, j ->
            s + a[0][j] * det(minor(a, 0, j)) * if (j % 2 == 0) one else -one
        }
    }

    fun solve(a: Matrix, op: String, b: Matrix = a, k: Rational = one): Lesson {
        val n = a.size
        require(n in 2..4 && a.all { it.size == n })
        val id = grid(n) { i, j -> if (i == j) one else zero }
        fun mul(x: Matrix, y: Matrix) =
            grid(n) { i, j -> a.indices.fold(zero) { s, t -> s + x[i][t] * y[t][j] } }
        val rows = a.mapIndexed { i, r -> (r + id[i]).toMutableList() }.toMutableList()
        val steps = mutableListOf<String>()
        fun note(s: String) {
            steps.add(s + " " + tex(rows.map { if (op == "A⁻¹") it else it.take(n) }))
        }
        var rank = 0
        for (j in a.indices) {
            val i = (rank until n).firstOrNull { rows[it][j] != zero } ?: continue
            if (i != rank) {
                java.util.Collections.swap(rows, i, rank)
                note("R${i+1}↔R${rank+1}")
            }
            val p = rows[rank][j]
            if (p != one) {
                rows[rank].indices.forEach { rows[rank][it] = rows[rank][it] / p }
                note("R${rank+1}÷($p)")
            }
            for (t in a.indices) if (t != rank) {
                val q = rows[t][j]
                if (q != zero) {
                    rows[t].indices.forEach { rows[t][it] = rows[t][it] - q * rows[rank][it] }
                    note("R${t+1}−($q)R${rank+1}")
                }
            }
            rank++
        }
        val d = det(a)
        val info = "det=" + d.tex() + ", rank=$rank"
        val lhs =
            "A=" +
                tex(a) +
                "  " +
                op +
                (if (op.endsWith("B")) ", B=" + tex(b)
                else if (op.contains('k')) ", k=" + k.tex() else "")
        val m =
            when (op) {
                "det",
                "rank" ->
                    return Lesson(lhs, if (op == "det") d.tex() else rank.toString(), info, steps)
                "A⁻¹" -> {
                    require(rank == n) { "奇异矩阵不可逆" }
                    rows.map { it.drop(n) }
                }
                "RREF" -> rows.map { it.take(n) }
                "A+B" -> grid(n) { i, j -> a[i][j] + b[i][j] }
                "A−B" -> grid(n) { i, j -> a[i][j] - b[i][j] }
                "A×B" -> mul(a, b)
                "kA" -> grid(n) { i, j -> a[i][j] * k }
                "A^k" -> {
                    require(k.integer && k >= zero && k <= Rational(32)) { "幂次限 0 至 32" }
                    (1..k.numerator.toInt()).fold(id) { x, _ -> mul(x, a) }
                }
                "转置" -> grid(n) { i, j -> a[j][i] }
                "伴随" ->
                    grid(n) { i, j -> det(minor(a, j, i)) * if ((i + j) % 2 == 0) one else -one }
                else -> error("请选择矩阵操作")
            }
        return Lesson(
            lhs,
            tex(m),
            info,
            if (op == "A⁻¹" || op == "RREF") steps else emptyList(),
            forms = listOf(tex(m), tex(m, true)),
        )
    }
}
