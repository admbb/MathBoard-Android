package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.ToolType

/** Resolves a temporary stylus eraser without changing the user's selected tool. */
internal object CanvasGestureRouter {
    fun effectiveTool(selected: ToolType, sideErase: Boolean, erasingInProgress: Boolean, isDown: Boolean): ToolType =
        if (sideErase || (erasingInProgress && !isDown)) ToolType.ERASER else selected
}
