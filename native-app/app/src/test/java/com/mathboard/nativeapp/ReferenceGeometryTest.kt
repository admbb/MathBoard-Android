package com.mathboard.nativeapp

import com.mathboard.nativeapp.feature.reference.NaturalFilenameComparator
import com.mathboard.nativeapp.feature.reference.NormalizedRegion
import org.junit.Assert.*
import org.junit.Test

class ReferenceGeometryTest {
    @Test fun naturalNumbersSortWithoutOverflow() {
        val names = listOf("题10.png", "题2.png", "题999999999999999999999.png", "题1.png")
        assertEquals(listOf("题1.png", "题2.png", "题10.png", "题999999999999999999999.png"), names.sortedWith(NaturalFilenameComparator))
    }
    @Test fun regionsAreOrderedClippedAndNonEmpty() {
        assertEquals(NormalizedRegion(0f, .2f, .8f, 1f), NormalizedRegion.fromPoints(.8f, 2f, -1f, .2f))
        assertThrows(IllegalArgumentException::class.java) { NormalizedRegion.fromPoints(0f, 0f, 0f, 1f) }
        assertThrows(IllegalArgumentException::class.java) { NormalizedRegion.fromPoints(Float.NaN, 0f, 1f, 1f) }
    }
}
