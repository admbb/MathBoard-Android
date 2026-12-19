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

    enum class Operation(val code: Int) {
        VALIDATE(0), VALUE(1), EXPAND(2), DERIVATIVE(3), SECOND(4), ROOTS(5), INTEGRAL(6),
        LATEX(7), PRIMITIVE(8), TANGENT(9), DEGREES(10), EXTREMA(11)
    }

    @JvmStatic private external fun nativeCalculate(expr: String, op: Int, a: Double, b: Double): String

    fun calculate(expr: String, operation: Operation, a: Double = 0.0, b: Double = 0.0): String {
        check(isNativeLoaded) { "未加载 Rust 数学库，请检查安装包架构" }
        val result = nativeCalculate(expr, operation.code, a, b)
        require(!result.startsWith("ERR:")) { result.removePrefix("ERR:") }
        return result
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

    fun smoothStroke(points: MutableList<StrokePoint>, autoStraighten: Boolean): MutableList<StrokePoint> {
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
        return MutableList(count) { i ->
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
            return runCatching { calculate(expr, Operation.DERIVATIVE) }
        }
        return runCatching {
            val ast = MathExpressionEngine.parse(expr)
            MathExpressionEngine.formatExpr(MathExpressionEngine.derivative(ast, "x"))
        }
    }

    fun definiteIntegral(expr: String, a: Double, b: Double): Result<Double> {
        if (isNativeLoaded) {
            return runCatching { calculate(expr, Operation.INTEGRAL, a, b).toDouble() }
        }
        return runCatching {
            val ast = MathExpressionEngine.parse(expr)
            MathExpressionEngine.definiteIntegral(ast, a, b)
        }
    }

    fun solveRoots(equation: String): Result<List<Double>> {
        if (isNativeLoaded) {
            return runCatching {
                val res = nativeSolveRoots(equation)
                require(!res.startsWith("ERR:")) { res.removePrefix("ERR:") }
                res.split(",").mapNotNull { it.trim().toDoubleOrNull() }
            }
        }
        return runCatching { MathExpressionEngine.solveRoots(equation) }
    }

    fun sampleCurve(expr: String, xMin: Double, xMax: Double, samples: Int): DoubleArray? {
        if (isNativeLoaded) {
            val arr = runCatching { nativeSampleCurve(expr, xMin, xMax, samples) }.getOrNull()
            return arr?.takeIf { it.size == samples }
        }
        val ast = runCatching { MathExpressionEngine.parse(expr) }.getOrNull() ?: return null
        return DoubleArray(samples) { i ->
            val x = xMin + (xMax - xMin) * i / (samples - 1).coerceAtLeast(1)
            val y = MathExpressionEngine.evaluate(ast, x)
            if (y.isFinite() && abs(y) < 1e6) y else Double.NaN
        }
    }
}
