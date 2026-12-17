package com.mathboard.nativeapp

import android.view.MotionEvent
import com.mathboard.nativeapp.ink.PalmRejectionController
import com.mathboard.nativeapp.math.MathExpressionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEngineAndPalmTest {

    @Test
    fun parseAndEvaluateWithImplicitMultiplication() {
        val expr = MathExpressionEngine.parse("2x^2 + 3x - 5")
        assertEquals(9.0, MathExpressionEngine.evaluate(expr, 2.0), 1e-6)
        assertEquals(-5.0, MathExpressionEngine.evaluate(expr, 0.0), 1e-6)
    }

    @Test
    fun symbolicDerivativeSimplifiesPolynomial() {
        val expr = MathExpressionEngine.parse("x^3 + 2x")
        val deriv = MathExpressionEngine.derivative(expr, "x")
        assertEquals(14.0, MathExpressionEngine.evaluate(deriv, 2.0), 1e-6)
        assertEquals(2.0, MathExpressionEngine.evaluate(deriv, 0.0), 1e-6)
    }

    @Test
    fun definiteIntegralSimpsonAccuracy() {
        val expr = MathExpressionEngine.parse("x^2")
        val integral = MathExpressionEngine.definiteIntegral(expr, 0.0, 3.0)
        assertEquals(9.0, integral, 1e-5)
    }

    @Test
    fun solveRootsFindsQuadraticSolutions() {
        val roots = MathExpressionEngine.solveRoots("x^2 - 4 = 0")
        assertEquals(2, roots.size)
        assertEquals(-2.0, roots[0], 1e-4)
        assertEquals(2.0, roots[1], 1e-4)
    }

    @Test
    fun palmRejectionBlocksSingleFingerAllowsTwoFingerPinch() {
        val ctrl = PalmRejectionController(postStylusGraceMs = 380L)
        ctrl.stylusOnlyWriting = false

        // S Pen enters hover
        ctrl.onHoverEvent(MotionEvent.ACTION_HOVER_ENTER, MotionEvent.TOOL_TYPE_STYLUS, 1000L)
        // Single-finger palm contact during hover must be rejected
        assertTrue(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 1, eventTimeMs = 1050L))
        // Two-finger pinch zoom must always pass through
        assertFalse(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 2, eventTimeMs = 1050L))

        // S Pen exits hover; within 380ms grace period single-finger still rejected
        ctrl.onHoverEvent(MotionEvent.ACTION_HOVER_EXIT, MotionEvent.TOOL_TYPE_STYLUS, 1100L)
        assertTrue(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 1, eventTimeMs = 1300L))
        // After grace period, single-finger allowed when stylusOnlyWriting = false
        assertFalse(ctrl.shouldRejectFingerDraw(MotionEvent.TOOL_TYPE_FINGER, pointerCount = 1, eventTimeMs = 1600L))

        // Stylus side-button detection
        assertTrue(PalmRejectionController.isSideButtonErase(MotionEvent.BUTTON_STYLUS_PRIMARY, MotionEvent.TOOL_TYPE_STYLUS))
        assertFalse(PalmRejectionController.isSideButtonErase(0, MotionEvent.TOOL_TYPE_STYLUS))
    }
}
