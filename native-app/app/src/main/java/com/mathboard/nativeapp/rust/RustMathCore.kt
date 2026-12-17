package com.mathboard.nativeapp.rust

import com.mathboard.nativeapp.math.MathExpressionEngine
import com.mathboard.nativeapp.model.StrokePoint
import kotlin.math.abs

/**
 * JNI bridge to the compiled arm64-v8a Rust native core (libmathboard_core.so).
 * Provides zero-GC stroke smoothing/auto-straightening, fast eraser hit-testing,
 * LaTeX-to-GeoGebra conversion, symbolic differentiation, Simpson integration,
 * root solving, and curve sampling. Falls back gracefully on host JVM unit tests.
 */
object RustMathCore {

    val isNativeLoaded: Boolean = try {
        System.loadLibrary("mathboard_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: Throwable) {
        false
    }

    @JvmStatic private external fun nativeEngineInfo(): String
    @JvmStatic private external fun nativeSmoothStroke(points: FloatArray, autoStraighten: Boolean): FloatArray
    @JvmStatic private external fun nativeHitTestStroke(xyPoints: FloatArray, ex: Float, ey: Float, radius: Float): Boolean
    @JvmStatic private external fun nativeLatexToGeoGebra(latex: String): String
    @JvmStatic private external fun nativeDerivative(expr: String): String
    @JvmStatic private external fun nativeDefiniteIntegral(expr: String, a: Double, b: Double): Double
    @JvmStatic private external fun nativeSolveRoots(equation: String): String
    @JvmStatic private external fun nativeSampleCurve(expr: String, xMin: Double, xMax: Double, samples: Int): DoubleArray?

    fun engineInfo(): String = if (isNativeLoaded) {
        runCatching { nativeEngineInfo() }.getOrDefault("MathBoard Rust Core (fallback)")
    } else {
        "MathBoard JVM Fallback Core"
    }

    fun smoothStroke(points: List<StrokePoint>, autoStraighten: Boolean): List<StrokePoint> {
        if (points.size < 3) return points
        if (!isNativeLoaded) return points
        val packed = FloatArray(points.size * 3)
        for (i in points.indices) {
            packed[i * 3] = points[i].x
            packed[i * 3 + 1] = points[i].y
            packed[i * 3 + 2] = points[i].pressure
        }
        val res = runCatching { nativeSmoothStroke(packed, autoStraighten) }.getOrNull() ?: return points
        val count = res.size / 3
        if (count < 2) return points
        return List(count) { i ->
            StrokePoint(x = res[i * 3], y = res[i * 3 + 1], pressure = res[i * 3 + 2])
        }
    }

    fun hitTestStroke(points: List<StrokePoint>, ex: Float, ey: Float, radius: Float): Boolean {
        if (points.isEmpty()) return false
        if (isNativeLoaded) {
            val xy = FloatArray(points.size * 2)
            for (i in points.indices) {
                xy[i * 2] = points[i].x
                xy[i * 2 + 1] = points[i].y
            }
            return runCatching { nativeHitTestStroke(xy, ex, ey, radius) }.getOrDefault(false)
        }
        val r2 = radius * radius
        return points.any { p ->
            val dx = p.x - ex
            val dy = p.y - ey
            dx * dx + dy * dy <= r2
        }
    }

    fun latexToGeoGebra(latex: String): Result<List<String>> {
        if (isNativeLoaded) {
            val raw = runCatching { nativeLatexToGeoGebra(latex) }.getOrDefault("ERR:JNI")
            if (!raw.startsWith("ERR:") && raw.isNotBlank()) {
                return Result.success(raw.lines().filter { it.isNotBlank() })
            }
            if (raw.startsWith("ERR:")) {
                return Result.failure(IllegalArgumentException(raw.removePrefix("ERR:")))
            }
        }
        // Fallback minimal conversion
        val cleaned = latex.trim().replace("$", "").replace("\\sin", "sin").replace("\\cos", "cos")
        return if (cleaned.isNotEmpty()) {
            Result.success(listOf(if (cleaned.contains("=")) cleaned else "f(x)=$cleaned"))
        } else {
            Result.failure(IllegalArgumentException("公式为空"))
        }
    }

    fun derivative(expr: String): Result<String> {
        if (isNativeLoaded) {
            val res = runCatching { nativeDerivative(expr) }.getOrNull()
            if (res != null && !res.startsWith("ERR:")) return Result.success(res)
        }
        return runCatching {
            val ast = MathExpressionEngine.parse(expr)
            MathExpressionEngine.formatExpr(MathExpressionEngine.derivative(ast, "x"))
        }
    }

    fun definiteIntegral(expr: String, a: Double, b: Double): Result<Double> {
        if (isNativeLoaded) {
            val v = runCatching { nativeDefiniteIntegral(expr, a, b) }.getOrDefault(Double.NaN)
            if (v.isFinite()) return Result.success(v)
        }
        return runCatching {
            val ast = MathExpressionEngine.parse(expr)
            MathExpressionEngine.definiteIntegral(ast, a, b)
        }
    }

    fun solveRoots(equation: String): Result<List<Double>> {
        if (isNativeLoaded) {
            val res = runCatching { nativeSolveRoots(equation) }.getOrNull()
            if (res != null && !res.startsWith("ERR:")) {
                val list = res.split(",").mapNotNull { it.trim().toDoubleOrNull() }
                return Result.success(list)
            }
        }
        return runCatching { MathExpressionEngine.solveRoots(equation) }
    }

    fun sampleCurve(expr: String, xMin: Double, xMax: Double, samples: Int): DoubleArray? {
        if (isNativeLoaded) {
            val arr = runCatching { nativeSampleCurve(expr, xMin, xMax, samples) }.getOrNull()
            if (arr != null && arr.size == samples) return arr
        }
        val ast = runCatching { MathExpressionEngine.parse(expr) }.getOrNull() ?: return null
        return DoubleArray(samples) { i ->
            val x = xMin + (xMax - xMin) * i / (samples - 1).coerceAtLeast(1)
            val y = MathExpressionEngine.evaluate(ast, x)
            if (y.isFinite() && abs(y) < 1e6) y else Double.NaN
        }
    }
}
