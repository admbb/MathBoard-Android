package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Custom Notability / Apple-Pencil-inspired vector icons for Pen, Pencil, Highlighter,
 * Eraser, and Laser Pointer — reflecting live ink color and unmistakably distinguishable at a glance.
 */

@Composable
fun FountainPenIcon(
    inkColor: Color,
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = w * 0.075f

        rotate(degrees = 45f, pivot = Offset(w * 0.5f, h * 0.5f)) {
            // Barrel (colored with current ink)
            drawRoundRect(
                color = inkColor.copy(alpha = 0.22f),
                topLeft = Offset(w * 0.34f, h * 0.08f),
                size = Size(w * 0.32f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.34f, h * 0.08f),
                size = Size(w * 0.32f, h * 0.34f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = Stroke(width = strokeW)
            )
            // Collar band
            drawLine(
                color = inkColor,
                start = Offset(w * 0.32f, h * 0.44f),
                end = Offset(w * 0.68f, h * 0.44f),
                strokeWidth = strokeW * 1.4f,
                cap = StrokeCap.Round
            )
            // Classic fountain nib diamond
            val nib = Path().apply {
                moveTo(w * 0.36f, h * 0.46f)
                lineTo(w * 0.64f, h * 0.46f)
                lineTo(w * 0.70f, h * 0.64f)
                lineTo(w * 0.50f, h * 0.93f)
                lineTo(w * 0.30f, h * 0.64f)
                close()
            }
            drawPath(nib, color = tint.copy(alpha = 0.12f))
            drawPath(nib, color = tint, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            // Nib slit + breather hole
            drawLine(
                color = inkColor,
                start = Offset(w * 0.50f, h * 0.91f),
                end = Offset(w * 0.50f, h * 0.66f),
                strokeWidth = strokeW * 0.85f,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = inkColor,
                radius = w * 0.055f,
                center = Offset(w * 0.50f, h * 0.63f)
            )
        }
    }
}

@Composable
fun WoodPencilIcon(
    inkColor: Color,
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = w * 0.075f

        rotate(degrees = 45f, pivot = Offset(w * 0.5f, h * 0.5f)) {
            // Top eraser cap
            drawRoundRect(
                color = Color(0xFFF4A6B8),
                topLeft = Offset(w * 0.35f, h * 0.07f),
                size = Size(w * 0.30f, h * 0.13f),
                cornerRadius = CornerRadius(w * 0.07f, w * 0.07f)
            )
            // Hex body
            drawRect(
                color = inkColor.copy(alpha = 0.25f),
                topLeft = Offset(w * 0.35f, h * 0.21f),
                size = Size(w * 0.30f, h * 0.44f)
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.35f, h * 0.07f),
                size = Size(w * 0.30f, h * 0.58f),
                cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
                style = Stroke(width = strokeW)
            )
            // Ferrule line & center flute
            drawLine(tint, Offset(w * 0.35f, h * 0.21f), Offset(w * 0.65f, h * 0.21f), strokeW)
            drawLine(tint.copy(alpha = 0.55f), Offset(w * 0.50f, h * 0.21f), Offset(w * 0.50f, h * 0.65f), strokeW * 0.7f)

            // Sharpened wood cone
            val cone = Path().apply {
                moveTo(w * 0.35f, h * 0.65f)
                lineTo(w * 0.65f, h * 0.65f)
                lineTo(w * 0.50f, h * 0.94f)
                close()
            }
            drawPath(cone, color = Color(0xFFEBD2B0))
            drawPath(cone, color = tint, style = Stroke(width = strokeW, join = StrokeJoin.Round))

            // Graphite tip
            val tip = Path().apply {
                moveTo(w * 0.44f, h * 0.82f)
                lineTo(w * 0.56f, h * 0.82f)
                lineTo(w * 0.50f, h * 0.94f)
                close()
            }
            drawPath(tip, color = inkColor)
        }
    }
}

@Composable
fun HighlighterPenIcon(
    inkColor: Color,
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = w * 0.075f

        rotate(degrees = 45f, pivot = Offset(w * 0.5f, h * 0.5f)) {
            // Wide body
            drawRoundRect(
                color = inkColor.copy(alpha = 0.28f),
                topLeft = Offset(w * 0.29f, h * 0.10f),
                size = Size(w * 0.42f, h * 0.46f),
                cornerRadius = CornerRadius(w * 0.09f, w * 0.09f)
            )
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.29f, h * 0.10f),
                size = Size(w * 0.42f, h * 0.46f),
                cornerRadius = CornerRadius(w * 0.09f, w * 0.09f),
                style = Stroke(width = strokeW)
            )
            // Taper neck
            val neck = Path().apply {
                moveTo(w * 0.32f, h * 0.56f)
                lineTo(w * 0.68f, h * 0.56f)
                lineTo(w * 0.61f, h * 0.72f)
                lineTo(w * 0.39f, h * 0.72f)
                close()
            }
            drawPath(neck, color = tint, style = Stroke(width = strokeW, join = StrokeJoin.Round))
            // Chisel tip (angled glowing ink)
            val chisel = Path().apply {
                moveTo(w * 0.40f, h * 0.72f)
                lineTo(w * 0.60f, h * 0.72f)
                lineTo(w * 0.60f, h * 0.84f)
                lineTo(w * 0.40f, h * 0.93f)
                close()
            }
            drawPath(chisel, color = inkColor.copy(alpha = 0.85f))
            drawPath(chisel, color = tint, style = Stroke(width = strokeW * 0.85f, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun EraserToolIcon(
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = w * 0.075f

        // Two-tone tilted block eraser
        rotate(degrees = -38f, pivot = Offset(w * 0.50f, h * 0.50f)) {
            // Pink/coral rubber erasing end
            drawRoundRect(
                color = Color(0xFFF6A5B8),
                topLeft = Offset(w * 0.14f, h * 0.28f),
                size = Size(w * 0.34f, h * 0.44f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            // Blue-slate paper sleeve
            drawRoundRect(
                color = Color(0xFF4F7CAC).copy(alpha = 0.30f),
                topLeft = Offset(w * 0.44f, h * 0.28f),
                size = Size(w * 0.42f, h * 0.44f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f)
            )
            // Crisp outer border + sleeve divider
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.14f, h * 0.28f),
                size = Size(w * 0.72f, h * 0.44f),
                cornerRadius = CornerRadius(w * 0.10f, w * 0.10f),
                style = Stroke(width = strokeW)
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.46f, h * 0.28f),
                end = Offset(w * 0.46f, h * 0.72f),
                strokeWidth = strokeW
            )
        }
        // Subtle sweep baseline
        drawLine(
            color = tint.copy(alpha = 0.65f),
            start = Offset(w * 0.30f, h * 0.88f),
            end = Offset(w * 0.84f, h * 0.88f),
            strokeWidth = strokeW * 0.9f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun LaserPointerIcon(
    laserColor: Color,
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeW = w * 0.075f

        // Glowing laser beam tip at top-left
        val tipCenter = Offset(w * 0.26f, h * 0.26f)
        drawCircle(color = laserColor.copy(alpha = 0.24f), radius = w * 0.22f, center = tipCenter)
        drawCircle(color = laserColor.copy(alpha = 0.55f), radius = w * 0.13f, center = tipCenter)
        drawCircle(color = Color.White, radius = w * 0.055f, center = tipCenter)

        // Stylus/pointer body angled bottom-right -> top-left
        drawLine(
            color = tint,
            start = Offset(w * 0.84f, h * 0.84f),
            end = Offset(w * 0.42f, h * 0.42f),
            strokeWidth = w * 0.18f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = laserColor,
            start = Offset(w * 0.42f, h * 0.42f),
            end = Offset(w * 0.30f, h * 0.30f),
            strokeWidth = strokeW * 1.15f,
            cap = StrokeCap.Round
        )
    }
}
