package com.mathboard.nativeapp.canvas

import android.view.MotionEvent
import com.mathboard.nativeapp.model.*

import com.mathboard.nativeapp.ink.PalmRejectionController

internal class InputRouter(private val palm: PalmRejectionController) {
    enum class Target { LASSO, PAN, CARD, CONSUME, TOOLS }

    fun route(event: MotionEvent, tool: ToolType, reference: Boolean): Target {
        val type = event.getToolType(0)
        if (reference) {
            val select = tool == ToolType.LASSO &&
                (type != MotionEvent.TOOL_TYPE_FINGER || !palm.stylusOnlyWriting)
            return if (select) Target.LASSO else Target.PAN
        }
        if (PalmRejectionController.isStylusTool(type)) {
            palm.onStylusTouchState(event.actionMasked, event.eventTime)
            return Target.TOOLS
        }
        if (tool == ToolType.POINTER) return Target.CARD
        if (tool == ToolType.HAND) return Target.PAN
        val major = event.getTouchMajor(0)
        if (!palm.shouldRejectFingerDraw(type, event.pointerCount, event.eventTime, major)) return Target.TOOLS
        return if (!palm.isStylusHovering && !palm.isStylusDown && major <= 44f) Target.PAN else Target.CONSUME
    }
}
