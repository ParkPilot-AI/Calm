package com.parkpilot.calm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** A dark, hand-drawn tank shown while the first clip downloads, so nothing bright appears. */
@Composable
fun AquariumArtwork(modifier: Modifier = Modifier) {
    Canvas(modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0E4A6B), Color(0xFF0A2B50), Color(0xFF050E22))))
        drawCircle(
            Brush.radialGradient(listOf(Color(0x553CA0C4), Color.Transparent), Offset(w * 0.5f, 0f), w * 0.5f),
            w * 0.5f, Offset(w * 0.5f, 0f),
        )

        val random = Random(9)
        repeat(30) {
            val radius = w * (0.0012f + random.nextFloat() * 0.003f)
            drawCircle(Color(0x44BFE3F2), radius, Offset(random.nextFloat() * w, random.nextFloat() * h * 0.8f))
        }

        fish(w * 0.30f, h * 0.38f, w * 0.085f, 1f, Color(0xFFD98A3C), Color(0xFFE8DCC8), stripes = 3)
        fish(w * 0.62f, h * 0.26f, w * 0.060f, -1f, Color(0xFFD9B84A), Color(0xFF2E3A5C), stripes = 1)
        fish(w * 0.74f, h * 0.50f, w * 0.072f, -1f, Color(0xFF3F6FC4), Color(0xFF14233F), stripes = 2)
        listOf(0.46f to 0.56f, 0.51f to 0.60f, 0.43f to 0.63f, 0.49f to 0.67f).forEach { (x, y) ->
            fish(w * x, h * y, w * 0.026f, 1f, Color(0xFFC46A8E), Color(0xFFC46A8E), stripes = 0)
        }

        val floor = Path().apply {
            moveTo(0f, h * 0.88f)
            cubicTo(w * 0.25f, h * 0.80f, w * 0.45f, h * 0.95f, w * 0.65f, h * 0.88f)
            cubicTo(w * 0.8f, h * 0.83f, w * 0.9f, h * 0.86f, w, h * 0.82f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        coral(w * 0.12f, h * 0.88f, h * 0.17f, -90.0, 5, Color(0xFF7A3B52))
        coral(w * 0.20f, h * 0.88f, h * 0.10f, -80.0, 5, Color(0xFF8A5A38))
        coral(w * 0.88f, h * 0.88f, h * 0.19f, -92.0, 5, Color(0xFF6B3F78))
        coral(w * 0.80f, h * 0.90f, h * 0.10f, -100.0, 5, Color(0xFF8A4A44))
        drawPath(floor, Color(0xFF0A1424))
    }
}

/** A fish centred on ([cx], [cy]), [length] long, facing right (1) or left (-1). */
private fun DrawScope.fish(
    cx: Float, cy: Float, length: Float, facing: Float, body: Color, band: Color, stripes: Int,
) = withTransform({
    translate(cx, cy)
    scale(facing, 1f, Offset.Zero)
}) {
    val l = length / 2
    val tail = Path().apply {
        moveTo(-l * 0.72f, 0f)
        cubicTo(-l * 1.0f, -l * 0.18f, -l * 1.15f, -l * 0.45f, -l * 1.35f, -l * 0.46f)
        quadraticTo(-l * 1.15f, 0f, -l * 1.35f, l * 0.46f)
        cubicTo(-l * 1.15f, l * 0.45f, -l * 1.0f, l * 0.18f, -l * 0.72f, 0f)
        close()
    }
    val fins = Path().apply {
        moveTo(l * 0.35f, -l * 0.42f)
        cubicTo(l * 0.05f, -l * 0.95f, -l * 0.45f, -l * 0.80f, -l * 0.72f, -l * 0.14f)
        close()
        moveTo(l * 0.10f, l * 0.45f)
        cubicTo(-l * 0.10f, l * 0.85f, -l * 0.45f, l * 0.72f, -l * 0.70f, l * 0.14f)
        close()
    }
    val torso = Path().apply {
        moveTo(l, l * 0.02f)
        cubicTo(l * 0.6f, -l * 0.68f, -l * 0.35f, -l * 0.68f, -l * 0.85f, -l * 0.08f)
        lineTo(-l * 0.85f, l * 0.08f)
        cubicTo(-l * 0.35f, l * 0.68f, l * 0.6f, l * 0.68f, l, l * 0.02f)
        close()
    }
    val dim = body.copy(alpha = 0.75f)
    drawPath(tail, dim)
    drawPath(fins, dim)
    drawPath(torso, Brush.verticalGradient(listOf(body, body.copy(red = body.red * 0.55f, green = body.green * 0.55f, blue = body.blue * 0.6f)), -l * 0.5f, l * 0.55f))
    clipPath(torso) {
        repeat(stripes) { i ->
            val x = l * (0.42f - i * 0.52f)
            val stripe = Path().apply {
                moveTo(x, -l)
                quadraticTo(x + l * 0.16f, 0f, x, l)
            }
            drawPath(stripe, band.copy(alpha = 0.85f), style = Stroke(l * 0.17f))
        }
    }
    drawCircle(Color(0xFF0A0F18), l * 0.075f, Offset(l * 0.66f, -l * 0.10f))
    drawCircle(Color(0x99E8E0D0), l * 0.022f, Offset(l * 0.685f, -l * 0.125f))
}

private fun DrawScope.coral(x: Float, y: Float, length: Float, degrees: Double, depth: Int, color: Color) {
    if (depth == 0) return
    val angle = degrees * PI / 180
    val endX = x + (cos(angle) * length * 0.5f).toFloat()
    val endY = y + (sin(angle) * length * 0.5f).toFloat()
    drawLine(color, Offset(x, y), Offset(endX, endY), size.width * 0.0022f * depth, StrokeCap.Round)
    coral(endX, endY, length * 0.82f, degrees - 24, depth - 1, color)
    coral(endX, endY, length * 0.78f, degrees + 21, depth - 1, color)
}
