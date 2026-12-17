package com.mathboard.nativeapp.ink

import android.view.MotionEvent

/**
 * Hardware Palm Rejection & Passive Wacom EMR S Pen Side-Button Controller (SM-X620).
 */
class PalmRejectionController(
    private val postStylusGraceMs: Long = 380L
) {
    @Volatile
    var stylusOnlyWriting: Boolean = true

    @Volatile
    var isStylusHovering: Boolean = false
        private set

    @Volatile
    var isStylusDown: Boolean = false
        private set

    @Volatile
    var lastStylusTimestampMs: Long = 0L
        private set

    fun onHoverEvent(action: Int, toolType: Int, eventTimeMs: Long): Boolean {
        if (!isStylusTool(toolType)) return false
        when (action) {
            MotionEvent.ACTION_HOVER_ENTER,
            MotionEvent.ACTION_HOVER_MOVE -> {
                isStylusHovering = true
                lastStylusTimestampMs = eventTimeMs
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                isStylusHovering = false
                lastStylusTimestampMs = eventTimeMs
            }
        }
        return true
    }

    fun onStylusTouchState(actionMasked: Int, eventTimeMs: Long) {
        when (actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_MOVE -> {
                isStylusDown = true
                lastStylusTimestampMs = eventTimeMs
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                isStylusDown = false
                lastStylusTimestampMs = eventTimeMs
            }
        }
    }

    /**
     * Returns true if single-finger touch should be blocked as accidental palm contact.
     * Two-finger gestures (pointerCount >= 2) are ALWAYS allowed for smooth pinch-zoom / pan.
     */
    fun shouldRejectFingerDraw(
        toolType: Int,
        pointerCount: Int,
        eventTimeMs: Long,
        touchMajorPx: Float = 0f
    ): Boolean {
        if (toolType != MotionEvent.TOOL_TYPE_FINGER) return false
        if (pointerCount >= 2) return false
        if (stylusOnlyWriting) return true
        if (isStylusHovering || isStylusDown) return true
        if (lastStylusTimestampMs > 0L && (eventTimeMs - lastStylusTimestampMs) in 0..postStylusGraceMs) {
            return true
        }
        if (touchMajorPx > 40f) return true
        return false
    }

    companion object {
        fun isStylusTool(toolType: Int): Boolean {
            return toolType == MotionEvent.TOOL_TYPE_STYLUS ||
                toolType == MotionEvent.TOOL_TYPE_ERASER
        }

        fun isSideButtonErase(buttonState: Int, toolType: Int): Boolean {
            return toolType == MotionEvent.TOOL_TYPE_ERASER ||
                (buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        }
    }
}
