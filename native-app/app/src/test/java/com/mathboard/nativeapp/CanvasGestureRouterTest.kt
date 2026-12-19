package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.CanvasGestureRouter
import com.mathboard.nativeapp.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasGestureRouterTest {
    @Test fun temporaryEraserPersistsOnlyUntilStrokeEnds() {
        assertEquals(ToolType.ERASER, CanvasGestureRouter.effectiveTool(ToolType.PEN, true, false, true))
        assertEquals(ToolType.ERASER, CanvasGestureRouter.effectiveTool(ToolType.PEN, false, true, false))
        assertEquals(ToolType.PEN, CanvasGestureRouter.effectiveTool(ToolType.PEN, false, true, true))
        assertEquals(ToolType.LASSO, CanvasGestureRouter.effectiveTool(ToolType.LASSO, false, false, false))
    }
}
