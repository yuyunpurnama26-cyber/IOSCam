package com.example.ui.icons

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Custom crisp SVG-grade iOS Camera icons rendered directly via Canvas paths.
 * Clean monochrome & gold only — zero emojis, zero neon.
 */
object IOSCamIcons {

    @Composable
    fun LivePhoto(
        tint: Color,
        active: Boolean,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerR = this.size.minDimension * 0.44f
            val midR = this.size.minDimension * 0.28f
            val innerR = this.size.minDimension * 0.11f
            val strokeW = this.size.minDimension * 0.075f

            // Outer dashed concentric ring
            drawCircle(
                color = tint,
                radius = outerR,
                center = c,
                style = Stroke(
                    width = strokeW,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(outerR * 0.34f, outerR * 0.26f), 0f)
                )
            )
            // Middle solid ring
            drawCircle(
                color = tint,
                radius = midR,
                center = c,
                style = Stroke(width = strokeW)
            )
            // Center dot
            drawCircle(
                color = tint,
                radius = innerR,
                center = c
            )
            // Diagonal slash if inactive
            if (!active) {
                drawLine(
                    color = tint,
                    start = Offset(this.size.width * 0.18f, this.size.height * 0.82f),
                    end = Offset(this.size.width * 0.82f, this.size.height * 0.18f),
                    strokeWidth = strokeW * 1.1f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    @Composable
    fun Flash(
        tint: Color,
        slash: Boolean,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(w * 0.56f, h * 0.10f)
                lineTo(w * 0.22f, h * 0.54f)
                lineTo(w * 0.49f, h * 0.54f)
                lineTo(w * 0.42f, h * 0.90f)
                lineTo(w * 0.78f, h * 0.45f)
                lineTo(w * 0.51f, h * 0.45f)
                close()
            }
            drawPath(
                path = path,
                color = tint,
                style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            if (slash) {
                drawLine(
                    color = tint,
                    start = Offset(w * 0.18f, h * 0.82f),
                    end = Offset(w * 0.82f, h * 0.18f),
                    strokeWidth = w * 0.085f,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    @Composable
    fun FlipCamera(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 22.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val strokeW = w * 0.075f
            val r = w * 0.34f
            // Top arc
            drawArc(
                color = tint,
                startAngle = 205f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = Offset(w / 2f - r, h / 2f - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            // Bottom arc
            drawArc(
                color = tint,
                startAngle = 25f,
                sweepAngle = 135f,
                useCenter = false,
                topLeft = Offset(w / 2f - r, h / 2f - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            // Arrowheads
            val arrow1 = Path().apply {
                moveTo(w * 0.78f, h * 0.25f)
                lineTo(w * 0.84f, h * 0.42f)
                lineTo(w * 0.67f, h * 0.39f)
            }
            drawPath(arrow1, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))

            val arrow2 = Path().apply {
                moveTo(w * 0.22f, h * 0.75f)
                lineTo(w * 0.16f, h * 0.58f)
                lineTo(w * 0.33f, h * 0.61f)
            }
            drawPath(arrow2, color = tint, style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ToolsDots(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val r = w * 0.068f
            val cols = listOf(0.25f, 0.50f, 0.75f)
            val rows = listOf(0.36f, 0.64f)
            for (ry in rows) {
                for (cx in cols) {
                    drawCircle(color = tint, radius = r, center = Offset(w * cx, h * ry))
                }
            }
        }
    }

    @Composable
    fun LutCircles(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val r = w * 0.22f
            val strokeW = w * 0.07f
            drawCircle(tint, radius = r, center = Offset(w * 0.50f, h * 0.34f), style = Stroke(strokeW))
            drawCircle(tint, radius = r, center = Offset(w * 0.35f, h * 0.62f), style = Stroke(strokeW))
            drawCircle(tint, radius = r, center = Offset(w * 0.65f, h * 0.62f), style = Stroke(strokeW))
        }
    }

    @Composable
    fun StabilizerWave(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 20.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val strokeW = w * 0.075f
            // Frame box
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.20f, h * 0.24f),
                size = Size(w * 0.60f, h * 0.52f),
                cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                style = Stroke(width = strokeW)
            )
            // Side stabilizer brackets
            drawLine(tint, Offset(w * 0.09f, h * 0.35f), Offset(w * 0.09f, h * 0.65f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.91f, h * 0.35f), Offset(w * 0.91f, h * 0.65f), strokeW, StrokeCap.Round)
            // Center horizon steady line
            drawLine(tint, Offset(w * 0.34f, h * 0.50f), Offset(w * 0.66f, h * 0.50f), strokeW, StrokeCap.Round)
        }
    }

    @Composable
    fun Aperture(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val c = Offset(w / 2f, w / 2f)
            val outerR = w * 0.42f
            val innerR = w * 0.16f
            val strokeW = w * 0.068f
            drawCircle(tint, radius = outerR, center = c, style = Stroke(strokeW))
            for (i in 0 until 6) {
                val angle = Math.toRadians((i * 60).toDouble())
                val start = Offset(
                    c.x + (innerR * cos(angle)).toFloat(),
                    c.y + (innerR * sin(angle)).toFloat()
                )
                val endAngle = angle + 0.85
                val end = Offset(
                    c.x + (outerR * cos(endAngle)).toFloat(),
                    c.y + (outerR * sin(endAngle)).toFloat()
                )
                drawLine(tint, start, end, strokeW * 0.85f, StrokeCap.Round)
            }
        }
    }

    @Composable
    fun Grid(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val strokeW = w * 0.065f
            drawLine(tint, Offset(w * 0.35f, h * 0.15f), Offset(w * 0.35f, h * 0.85f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.65f, h * 0.15f), Offset(w * 0.65f, h * 0.85f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.15f, h * 0.35f), Offset(w * 0.85f, h * 0.35f), strokeW, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.15f, h * 0.65f), Offset(w * 0.85f, h * 0.65f), strokeW, StrokeCap.Round)
        }
    }

    @Composable
    fun Timer(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 18.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val c = Offset(w / 2f, w * 0.54f)
            val r = w * 0.34f
            val strokeW = w * 0.075f
            drawCircle(tint, radius = r, center = c, style = Stroke(strokeW))
            drawLine(tint, Offset(w * 0.42f, w * 0.12f), Offset(w * 0.58f, w * 0.12f), strokeW, StrokeCap.Round)
            drawLine(tint, c, Offset(w * 0.62f, w * 0.40f), strokeW, StrokeCap.Round)
        }
    }

    @Composable
    fun ExposureSun(
        tint: Color,
        modifier: Modifier = Modifier,
        size: Dp = 16.dp
    ) {
        Canvas(modifier = modifier.size(size)) {
            val w = this.size.width
            val c = Offset(w / 2f, w / 2f)
            val strokeW = w * 0.08f
            drawCircle(tint, radius = w * 0.19f, center = c)
            for (i in 0 until 8) {
                val angle = Math.toRadians((i * 45).toDouble())
                val r1 = w * 0.29f
                val r2 = w * 0.42f
                drawLine(
                    color = tint,
                    start = Offset(c.x + (r1 * cos(angle)).toFloat(), c.y + (r1 * sin(angle)).toFloat()),
                    end = Offset(c.x + (r2 * cos(angle)).toFloat(), c.y + (r2 * sin(angle)).toFloat()),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
