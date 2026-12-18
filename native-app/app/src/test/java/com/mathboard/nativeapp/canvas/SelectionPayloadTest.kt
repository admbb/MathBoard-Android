package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Test

class SelectionPayloadTest {
    @Test fun pasteClampsAndRegeneratesIdentitiesWithoutMutatingSource() {
        val page = NotePage()
        val point = StrokePoint(10f, 20f)
        page.strokes.add(InkStroke(tool = ToolType.PEN, color = 0, width = 2f, points = mutableListOf(point)))
        page.geogebras.add(GeoGebraCard(x=10f, y=20f, width=100f, height=100f, title="g", ggbFileName="key"))
        val payload = SelectionPayload.fromPage(page, SelectionPayload.Bounds(10f, 20f, 110f, 120f))
        page.strokes[0].points.clear()
        val pasted = payload.place(0f, 0f, 200f, 200f)
        assertEquals(0f, pasted.geogebras.single().x, 0.001f)
        assertEquals(0f, pasted.geogebras.single().y, 0.001f)
        assertEquals(0f, pasted.strokes.single().points.single().x, 0.001f)
        assertNotEquals(page.geogebras.single().id, pasted.geogebras.single().id)
        assertNotEquals(pasted.geogebras.single().id, payload.place(0f, 0f).geogebras.single().id)
        assertEquals("key", pasted.geogebras.single().ggbFileName)
    }
}
