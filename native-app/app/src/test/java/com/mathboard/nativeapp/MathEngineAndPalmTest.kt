package com.mathboard.nativeapp

import android.view.MotionEvent
import com.mathboard.nativeapp.ink.PalmRejectionController
import com.mathboard.nativeapp.ink.SmartShapeRecognizer
import com.mathboard.nativeapp.math.MathExpressionEngine
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.network.LocalFormulaOcrEngine
import com.mathboard.nativeapp.network.VideoCoverResolver
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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

    @Test
    fun videoResolverNormalizesAndBuildsEmbedPlayers() {
        val rawBili = "bilibili.com/video/BV1dACuz5ENn/?trackid=web_pegasus_0&p=2&t=125"
        assertTrue(VideoCoverResolver.looksLikeVideoInput(rawBili))
        val norm = VideoCoverResolver.normalizeUrl(rawBili)
        assertTrue(norm.startsWith("https://bilibili.com/video/BV1dACuz5ENn/"))

        val biliSpec = VideoCoverResolver.buildEmbedSpec(rawBili, "02:05")
        assertEquals("B站播放器", biliSpec.platformLabel)
        assertTrue(biliSpec.embedUrl.contains("bvid=BV1dACuz5ENn"))
        assertTrue(biliSpec.embedUrl.contains("page=2"))
        assertTrue(biliSpec.embedUrl.contains("t=125"))

        val ytSpec = VideoCoverResolver.buildEmbedSpec("https://youtu.be/dQw4w9WgXcQ?t=45", "00:00")
        assertEquals("YouTube", ytSpec.platformLabel)
        assertTrue(ytSpec.embedUrl.contains("/embed/dQw4w9WgXcQ"))
        assertTrue(ytSpec.embedUrl.contains("start=45"))

        val mp4Spec = VideoCoverResolver.buildEmbedSpec("https://cdn.example.com/lesson.mp4")
        assertTrue(mp4Spec.isDirectVideo)

        assertTrue(VideoCoverResolver.isBlockedHost("127.0.0.1"))
        assertTrue(VideoCoverResolver.isBlockedHost("localhost"))
        assertTrue(VideoCoverResolver.isAllowedCoverHost("https://i0.hdslb.com/bfs/archive/test.jpg"))
        assertFalse(VideoCoverResolver.isAllowedCoverHost("http://i0.hdslb.com/bfs/archive/test.jpg"))
    }

    @Test
    fun smartShapeRecognizerDetectsLineCircleAndRectangle() {
        // 1. Nearly horizontal line
        val linePts = (0..20).map { i -> StrokePoint(100f + i * 15f, 200f + (i % 2) * 1.5f) }
        val lineRes = SmartShapeRecognizer.recognize(linePts)
        assertEquals("直线", lineRes?.kind)
        assertEquals(2, lineRes?.points?.size)

        // 2. Circle
        val circlePts = (0..40).map { i ->
            val t = 2.0 * PI * i / 40.0
            StrokePoint(300f + (80f * cos(t)).toFloat(), 300f + (80f * sin(t)).toFloat())
        }
        val circleRes = SmartShapeRecognizer.recognize(circlePts)
        assertEquals("圆形", circleRes?.kind)

        // 3. Rectangle
        val rectPts = mutableListOf<StrokePoint>()
        for (i in 0..10) rectPts.add(StrokePoint(100f + i * 20f, 100f))
        for (i in 0..10) rectPts.add(StrokePoint(300f, 100f + i * 12f))
        for (i in 0..10) rectPts.add(StrokePoint(300f - i * 20f, 220f))
        for (i in 0..10) rectPts.add(StrokePoint(100f, 220f - i * 12f))
        val rectRes = SmartShapeRecognizer.recognize(rectPts)
        assertEquals("矩形", rectRes?.kind)

        // 4. Local OCR allowlist security
        assertTrue(LocalFormulaOcrEngine.isAllowedHost("hf-mirror.com"))
        assertTrue(LocalFormulaOcrEngine.isAllowedHost("huggingface.co"))
        assertFalse(LocalFormulaOcrEngine.isAllowedHost("evil.example.com"))
    }

    @Test
    fun pix2TextByteLevelDecodeAndLoopGuard() {
        val raw = "\\frac{1}{2}Ġ+Ġx^2Ċ=Ġ0"
        val decoded = LocalFormulaOcrEngine.byteLevelDecode(raw)
        assertEquals("\\frac{1}{2} + x^2\n= 0", decoded)

        assertEquals(
            "\\int_0^1 x^2 dx",
            LocalFormulaOcrEngine.cleanDecodedLatex("  \$\$  \\int_0^1   x^2 dx  \$\$ ")
        )

        val nonLoop = listOf(2L, 10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L, 100L, 110L, 120L, 130L, 140L)
        assertFalse(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(nonLoop))

        val singleLoop = listOf(2L, 10L, 20L, 30L, 40L) + List(10) { 99L }
        assertTrue(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(singleLoop))

        val pairLoop = listOf(2L, 10L, 20L, 30L, 40L, 50L, 60L) + listOf(7L, 8L, 7L, 8L, 7L, 8L, 7L, 8L)
        assertTrue(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(pairLoop))
    }
}
