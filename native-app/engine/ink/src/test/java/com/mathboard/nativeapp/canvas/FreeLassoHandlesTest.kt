package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test

class FreeLassoHandlesTest {
    @Test fun diamondHandlesStayOnLineAndMoveTogether() {
        val loop = listOf(StrokePoint(0f,40f),StrokePoint(100f,0f),StrokePoint(200f,40f),StrokePoint(100f,80f))
        val h = FreeLassoHandles()
        h.update(loop)
        assertArrayEquals(floatArrayOf(50f,150f,50f,150f),h.x,.001f)
        assertArrayEquals(floatArrayOf(20f,20f,60f,60f),h.y,.001f)
        for (i in 0..3) assertEquals(i,h.hit(h.x[i],h.y[i],1f))
        assertEquals(-1,h.hit(100f,40f,1f))
        h.invalidate()
        h.update(loop.map { it.copy(x=it.x+4f) })
        assertEquals(54f,h.x.first(),.001f)
    }
}
