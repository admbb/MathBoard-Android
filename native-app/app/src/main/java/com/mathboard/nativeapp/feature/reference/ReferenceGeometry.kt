package com.mathboard.nativeapp.feature.reference

import kotlin.math.max
import kotlin.math.min

/** Coordinates are relative to the unrotated source page or image, not its preview. */
internal data class NormalizedRegion(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    companion object {
        fun fromPoints(x1: Float, y1: Float, x2: Float, y2: Float): NormalizedRegion {
            require(listOf(x1, y1, x2, y2).all { it.isFinite() })
            val result = NormalizedRegion(min(x1, x2).coerceIn(0f, 1f), min(y1, y2).coerceIn(0f, 1f),
                max(x1, x2).coerceIn(0f, 1f), max(y1, y2).coerceIn(0f, 1f))
            require(result.right > result.left && result.bottom > result.top) { "选区为空" }
            return result
        }
    }
}

/** Numeric runs are compared by magnitude without parsing arbitrarily large numbers. */
internal object NaturalFilenameComparator : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0; var j = 0
        while (i < a.length && j < b.length) {
            if (a[i] in '0'..'9' && b[j] in '0'..'9') {
                val aEnd = a.indexOfFirstFrom(i) { it !in '0'..'9' }
                val bEnd = b.indexOfFirstFrom(j) { it !in '0'..'9' }
                val an = a.substring(i, aEnd).trimStart('0').ifEmpty { "0" }
                val bn = b.substring(j, bEnd).trimStart('0').ifEmpty { "0" }
                if (an.length != bn.length) return an.length.compareTo(bn.length)
                val cmp = an.compareTo(bn)
                if (cmp != 0) return cmp
                i = aEnd; j = bEnd
            } else {
                val cmp = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                if (cmp != 0) return cmp
                i++; j++
            }
        }
        return (a.length - i).compareTo(b.length - j).takeIf { it != 0 } ?: a.compareTo(b)
    }
    private inline fun String.indexOfFirstFrom(start: Int, predicate: (Char) -> Boolean): Int {
        for (i in start until length) if (predicate(this[i])) return i
        return length
    }
}
