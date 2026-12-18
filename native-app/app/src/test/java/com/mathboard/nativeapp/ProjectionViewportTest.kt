package com.mathboard.nativeapp

import com.mathboard.nativeapp.feature.presentation.*
import org.junit.Assert.*
import org.junit.Test

class ProjectionViewportTest {
    @Test fun pageFitDoesNotFollowPresenter() {
        val t = projectionTransform(600f, 800f, 1920f, 1080f, ViewportPolicy.LOCK_FULL_PAGE, 50f, 80f, 3f)
        assertEquals(1.35f, t.scale, .001f)
        assertEquals(555f, t.translateX, .001f)
        assertEquals(0f, t.translateY, .001f)
    }
    @Test fun widthAndFollowUseDocumentCentre() {
        val width = projectionTransform(600f, 800f, 1200f, 800f, ViewportPolicy.FIT_WIDTH, 10f, 250f)
        assertEquals(2f, width.scale, .001f)
        assertEquals(-100f, width.translateY, .001f)
        val follow = projectionTransform(600f, 800f, 1200f, 800f, ViewportPolicy.FOLLOW_PRESENTER, 100f, 200f, 2f)
        assertEquals(400f, follow.translateX, .001f)
        assertEquals(0f, follow.translateY, .001f)
    }
}
