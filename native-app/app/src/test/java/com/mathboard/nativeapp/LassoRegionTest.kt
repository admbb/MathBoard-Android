package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.LassoRegion
import com.mathboard.nativeapp.model.StrokePoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LassoRegionTest {
    private fun p(x: Float, y: Float) = StrokePoint(x, y)

    @Test fun freeformConcavePolygonUsesActualInteriorAndIncludesBoundary() {
        val region = LassoRegion(
            listOf(p(0f, 0f), p(6f, 0f), p(6f, 2f), p(2f, 2f), p(2f, 6f), p(0f, 6f)),
            rectangular = false
        )

        assertTrue(region.contains(1f, 5f))
        assertFalse(region.contains(5f, 5f)) // Inside the bounding box, outside the L.
        assertTrue(region.contains(6f, 1f)) // Boundary is included.
        assertTrue(region.intersectsBox(1f, 4f, 7f, 6f)) // Box edge crosses the polygon.
        assertFalse(region.intersectsBox(3f, 3f, 5f, 5f)) // Wholly in the concavity.
    }

    @Test fun repeatedClosingPointAndPolygonEdgesRemainIncluded() {
        val region = LassoRegion(
            listOf(p(1f, 1f), p(5f, 1f), p(5f, 5f), p(1f, 5f), p(1f, 1f)),
            rectangular = false
        )

        assertTrue(region.contains(1f, 3f))
        assertTrue(region.contains(3f, 1f))
        assertTrue(region.intersectsStroke(listOf(p(-2f, 3f), p(1f, 3f))))
    }

    @Test fun reverseDirectionTwoPointRectangleSelectsInteriorAndEdges() {
        val region = LassoRegion(listOf(p(8f, 7f), p(2f, 3f)), rectangular = true)

        assertTrue(region.contains(4f, 5f))
        assertTrue(region.contains(2f, 5f))
        assertFalse(region.contains(1f, 5f))
        assertTrue(region.intersectsBox(7f, 6f, 9f, 8f))
    }

    @Test fun sparseStrokeSegmentCrossingRegionCountsAsIntersection() {
        val region = LassoRegion(
            listOf(p(2f, 2f), p(6f, 2f), p(6f, 6f), p(2f, 6f)),
            rectangular = false
        )

        assertTrue(region.intersectsStroke(listOf(p(0f, 4f), p(8f, 4f))))
        assertFalse(region.intersectsStroke(listOf(p(-3f, -1f), p(-1f, -3f))))
    }

    @Test fun cardOverlappingOnlyAtCornerStillIntersects() {
        val region = LassoRegion(
            listOf(p(0f, 0f), p(4f, 0f), p(4f, 4f), p(0f, 4f)),
            rectangular = false
        )

        assertTrue(region.intersectsBox(4f, 4f, 7f, 7f))
        assertFalse(region.intersectsBox(5f, 5f, 7f, 7f))
    }
}
