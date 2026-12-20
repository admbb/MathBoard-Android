package com.mathboard.nativeapp.math

object LatexNormalizer {
    private val fence = Regex("""(?is)^```(?:latex|tex)?\s*(.*?)\s*```$""")
    private val wrappers = listOf("$$" to "$$", "$" to "$", "\\[" to "\\]", "\\(" to "\\)")
    private val symbols = "（）［］【】｛｝，；：＋－＝＜＞".zip("()[][]{},;:+-=<>").toMap()
    private val spacing = Regex("""\s+""")
    private val tight = Regex("""\\(?:(?:left|right|[bB]igg?[lr]?)\s+(?![A-Za-z\s])|(?:begin|end)\s+(?=\{))""")
    private val textStart = Regex("""\\text\s*\{""")

    fun normalize(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.none { it in symbols || it in "\\$×÷≤≥≠" || it.isWhitespace() || it.code == 96 }) return trimmed
        var src = fence.matchEntire(trimmed)?.groupValues?.get(1)?.trim() ?: trimmed
        for ((open, close) in wrappers) {
            if (!src.startsWith(open) || !src.endsWith(close) || src.length < open.length + close.length) continue
            val body = src.substring(open.length, src.length - close.length)
            if (close !in body && !body.endsWith('\\')) src = body.trim()
            break
        }
        if ("\\text" !in src) return math(src).trim()
        return buildString {
            var start = 0
            while (start < src.length) {
                val match = textStart.find(src, start) ?: break
                append(math(src.substring(start, match.range.first)))
                val end = groupEnd(src, match.range.last)
                append(src, match.range.first, end)
                start = end
            }
            append(math(src.substring(start)))
        }.trim()
    }

    private fun math(src: String): String {
        val plain = buildString {
            for (c in src) when (c) {
                '×' -> append("\\times ")
                '÷' -> append("\\div ")
                '≤' -> append("\\leq ")
                '≥' -> append("\\geq ")
                '≠' -> append("\\neq ")
                else -> append(symbols[c] ?: c)
            }
        }
        val joined = tight.replace(plain) { it.value.trimEnd() }
        return spacing.replace(joined, " ").replace("\\left. ", "\\left.").replace(" \\right|", "\\right|")
    }

    fun splitTopLevelLines(src: String) = split(src, "\\\\")
    internal fun columns(src: String) = split(src, "&")
    private val events = Regex("""\\(?:begin|end)\{[a-zA-Z*]+\}|\\.|[{}&]""")

    private fun split(src: String, separator: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var environments = 0
        var start = 0
        for (match in events.findAll(src)) {
            when (val token = match.value) {
                "{" -> depth++
                "}" -> depth = (depth - 1).coerceAtLeast(0)
                separator -> if (depth == 0 && environments == 0) {
                    parts.add(src.substring(start, match.range.first))
                    start = match.range.last + 1
                }
                else -> when {
                    token.startsWith("\\begin{") -> environments++
                    token.startsWith("\\end{") -> environments = (environments - 1).coerceAtLeast(0)
                }
            }
        }
        parts.add(src.substring(start))
        return parts
    }

    internal fun environmentEnd(src: String, start: Int, name: String): Int? {
        var depth = 1
        for (match in events.findAll(src, start)) {
            when (match.value) {
                "\\begin{$name}" -> depth++
                "\\end{$name}" -> if (--depth == 0) return match.range.first
            }
        }
        return null
    }

    internal fun groupEnd(src: String, start: Int): Int {
        var depth = 1
        var i = start + 1
        while (i < src.length) {
            when (src[i++]) {
                '\\' -> if (i < src.length) i++
                '{' -> depth++
                '}' -> if (--depth == 0) return i
            }
        }
        return src.length
    }
}
