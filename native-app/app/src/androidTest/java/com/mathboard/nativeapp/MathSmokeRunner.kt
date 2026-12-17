package com.mathboard.nativeapp

import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import com.mathboard.nativeapp.canvas.FunctionPlot
import com.mathboard.nativeapp.math.GraphAction
import com.mathboard.nativeapp.math.GraphCalculation
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.rust.RustMathCore
import java.io.File
import kotlin.math.abs

/** Run with adb shell am instrument -w com.mathboard.nativeapp.debug.test/com.mathboard.nativeapp.MathSmokeRunner */
class MathSmokeRunner : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = runCatching {
            check(RustMathCore.isNativeLoaded)
            val card = GraphCard(x = 0f, y = 0f, width = 760f, height = 460f,
                expressions = GraphCalculation.expressions("y=x^2-1, g(x)=x+1"), yMax = 7.0)
            fun compute(op: GraphAction) = GraphCalculation.evaluate(card, 0, op, "2", "3")
            check(compute(GraphAction.CROSS).text == "(x, y) ≈ (-1, 0), (2, 3)") { compute(GraphAction.CROSS).text }
            check(compute(GraphAction.DERIVATIVE).curve == "2*x")
            check(compute(GraphAction.TANGENT).curve == "4*x - 5")
            check(compute(GraphAction.SECOND).curve == "2")
            check(compute(GraphAction.INTEGRAL).latex!!.contains("5.33333"))
            check(RustMathCore.definiteIntegral("1/x", -1.0, 1.0).isFailure)
            check(RustMathCore.solveRoots("1/(x-0.123)").getOrThrow().isEmpty())
            check(abs(FunctionPlot.sample("cos(x)", card)!![500] - 1.0) < 1e-9)
            check(RustMathCore.derivative("错误(").isFailure)
            listOf(card.copy(markers = compute(GraphAction.CROSS).markers), card.copy(expressions = listOf("tan(x)", "1/x"))).forEachIndexed { i, g ->
                val bitmap = Bitmap.createBitmap(1520, 920, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.scale(2f, 2f)
                FunctionPlot.draw(canvas, g, i == 1)
                File(targetContext.cacheDir, "plot$i.png").outputStream().use {
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
            RustMathCore.engineInfo() + " OK"
        }
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            Bundle().apply { putString("stream", result.getOrElse { it.stackTraceToString() }) })
    }
}
