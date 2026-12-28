package com.parkpilot.calm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.parkpilot.calm.data.SceneArt
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** Dark, hand-drawn stand-ins for each scene: no thumbnails to download and nothing bright on screen. */
@Composable
fun SceneArtwork(art: SceneArt, modifier: Modifier = Modifier) {
    Canvas(modifier.clipToBounds()) {
        when (art) {
            SceneArt.AQUARIUM -> aquarium()
            SceneArt.CAMPFIRE -> campfire()
            SceneArt.THUNDERSTORM -> thunderstorm()
            SceneArt.FOREST_RAIN -> forestRain()
            SceneArt.FIREPLACE -> fireplace()
            SceneArt.OCEAN -> ocean()
        }
    }
}

private fun DrawScope.sky(vararg colors: Long) = drawRect(Brush.verticalGradient(colors.map { Color(it) }))

private fun DrawScope.glow(x: Float, y: Float, radius: Float, color: Color) {
    val center = Offset(size.width * x, size.height * y)
    val r = size.width * radius
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, r), r, center)
}

private fun DrawScope.aquarium() {
    sky(0xFF0E3A6B, 0xFF0A2350, 0xFF060F2B)
    glow(0.5f, 0f, 0.55f, Color(0x553C8FC4))
    listOf(Triple(0.3f, 0.36f, 0.10f), Triple(0.66f, 0.24f, 0.065f), Triple(0.8f, 0.52f, 0.045f)).forEach { (x, y, s) ->
        jellyfish(size.width * x, size.height * y, size.width * s)
    }
    val random = Random(4)
    repeat(26) {
        val r = size.width * (0.0015f + random.nextFloat() * 0.0035f)
        drawCircle(Color(0x44BFE3F2), r, Offset(random.nextFloat() * size.width, random.nextFloat() * size.height))
    }
}

private fun DrawScope.jellyfish(cx: Float, cy: Float, r: Float) {
    glow(cx / size.width, cy / size.height, r * 2.2f / size.width, Color(0x33E0A070))
    for (i in -3..3) {
        val tentacle = Path()
        val x = cx + i * r * 0.26f
        tentacle.moveTo(x, cy)
        for (step in 1..24) {
            val t = step / 24f
            tentacle.lineTo(x + sin(t * 2.2 * PI + i).toFloat() * r * 0.16f * t, cy + t * r * (3.2f - 0.25f * i * i))
        }
        drawPath(tentacle, Color(0x77D99C74), style = Stroke(r * 0.045f, cap = StrokeCap.Round))
    }
    val bell = Path().apply {
        moveTo(cx - r, cy + r * 0.12f)
        cubicTo(cx - r, cy - r * 1.15f, cx + r, cy - r * 1.15f, cx + r, cy + r * 0.12f)
        quadraticTo(cx, cy + r * 0.34f, cx - r, cy + r * 0.12f)
        close()
    }
    drawPath(bell, Brush.verticalGradient(listOf(Color(0xCCE8B78E), Color(0x66A8607A)), cy - r, cy + r * 0.3f))
}

private fun DrawScope.flame(cx: Float, base: Float, width: Float, height: Float, lean: Float, colors: List<Color>) {
    val flame = Path().apply {
        moveTo(cx - width / 2, base)
        cubicTo(cx - width * 0.75f, base - height * 0.45f, cx - width * 0.05f, base - height * 0.5f, cx + lean, base - height)
        cubicTo(cx + width * 0.3f, base - height * 0.6f, cx + width * 0.8f, base - height * 0.35f, cx + width / 2, base)
        quadraticTo(cx, base + height * 0.08f, cx - width / 2, base)
        close()
    }
    drawPath(flame, Brush.verticalGradient(colors, base - height, base))
}

private fun DrawScope.fire(cx: Float, base: Float, s: Float) {
    val outer = listOf(Color(0x00B5381A), Color(0xCCC4481C), Color(0xFFD9712A))
    val inner = listOf(Color(0x33E8A04A), Color(0xFFE8A84E), Color(0xFFF0C878))
    flame(cx - s * 0.34f, base, s * 0.5f, s * 0.8f, -s * 0.10f, outer)
    flame(cx + s * 0.36f, base, s * 0.46f, s * 0.7f, s * 0.12f, outer)
    flame(cx, base, s * 0.72f, s * 1.3f, s * 0.06f, outer)
    flame(cx, base, s * 0.36f, s * 0.72f, -s * 0.03f, inner)
}

private fun DrawScope.log(x1: Float, y1: Float, x2: Float, y2: Float, thickness: Float) {
    drawLine(Color(0xFF1E120C), Offset(x1, y1), Offset(x2, y2), thickness, StrokeCap.Round)
    drawLine(Color(0x668A3E1C), Offset(x1, y1 - thickness * 0.3f), Offset(x2, y2 - thickness * 0.3f), thickness * 0.18f, StrokeCap.Round)
}

private fun DrawScope.pines(horizon: Float, minHeight: Float, maxHeight: Float, count: Int, seed: Int, color: Color) {
    val random = Random(seed)
    repeat(count) { i ->
        val x = size.width * (i + random.nextFloat()) / count
        val h = size.height * (minHeight + random.nextFloat() * (maxHeight - minHeight))
        val base = size.height * horizon
        val tree = Path().apply {
            moveTo(x, base - h)
            for (tier in 1..5) {
                val y = base - h + h * tier / 5
                lineTo(x + h * 0.05f * tier, y)
                lineTo(x + h * 0.025f * tier, y - h * 0.02f)
            }
            lineTo(x, base)
            for (tier in 5 downTo 1) {
                val y = base - h + h * tier / 5
                lineTo(x - h * 0.025f * tier, y - h * 0.02f)
                lineTo(x - h * 0.05f * tier, y)
            }
            close()
        }
        drawPath(tree, color)
    }
    drawRect(color, Offset(0f, size.height * horizon - 1f), Size(size.width, size.height * (1 - horizon) + 2f))
}

private fun DrawScope.campfire() {
    sky(0xFF0A1024, 0xFF1B1B33, 0xFF2A1D26)
    val random = Random(11)
    repeat(60) {
        drawCircle(
            Color(0x88CFC6B8), size.width * 0.0012f,
            Offset(random.nextFloat() * size.width, random.nextFloat() * size.height * 0.5f),
        )
    }
    pines(0.80f, 0.25f, 0.58f, 15, 3, Color(0xFF0A0E16))
    glow(0.5f, 0.78f, 0.38f, Color(0x77C8602A))
    val w = size.width
    val base = size.height * 0.86f
    fire(w * 0.5f, base, w * 0.10f)
    log(w * 0.41f, base + w * 0.012f, w * 0.57f, base - w * 0.006f, w * 0.018f)
    log(w * 0.43f, base - w * 0.006f, w * 0.59f, base + w * 0.012f, w * 0.018f)
}

private fun DrawScope.thunderstorm() {
    sky(0xFF151A38, 0xFF252C58, 0xFF10131F)
    glow(0.62f, 0.2f, 0.42f, Color(0x667C86CC))
    val random = Random(8)
    repeat(14) {
        val r = size.width * (0.09f + random.nextFloat() * 0.08f)
        drawCircle(Color(0x99141730), r, Offset(random.nextFloat() * size.width, size.height * random.nextFloat() * 0.12f))
    }
    val bolt = Path().apply {
        moveTo(size.width * 0.60f, size.height * 0.14f)
        listOf(0.57f to 0.27f, 0.61f to 0.35f, 0.58f to 0.47f, 0.63f to 0.56f, 0.605f to 0.72f).forEach { (x, y) ->
            lineTo(size.width * x, size.height * y)
        }
        moveTo(size.width * 0.58f, size.height * 0.47f)
        lineTo(size.width * 0.53f, size.height * 0.55f)
        lineTo(size.width * 0.52f, size.height * 0.63f)
    }
    drawPath(bolt, Color(0x448F98DC), style = Stroke(size.width * 0.012f, cap = StrokeCap.Round))
    drawPath(bolt, Color(0xFFC9CDE8), style = Stroke(size.width * 0.0028f, cap = StrokeCap.Round))
    pines(0.86f, 0.05f, 0.14f, 34, 5, Color(0xFF07080D))
    rain(90, Color(0x33A9B2D8), 21)
}

private fun DrawScope.rain(count: Int, color: Color, seed: Int) {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextFloat() * size.width * 1.1f
        val y = random.nextFloat() * size.height
        val length = size.height * (0.03f + random.nextFloat() * 0.05f)
        drawLine(color, Offset(x, y), Offset(x - length * 0.18f, y + length), size.width * 0.0012f)
    }
}

private fun DrawScope.forestRain() {
    sky(0xFF24382F, 0xFF16261F, 0xFF0A120F)
    pines(0.72f, 0.40f, 0.70f, 13, 14, Color(0xFF1B2D26))
    glow(0.5f, 0.55f, 0.5f, Color(0x33708F7C))
    pines(0.86f, 0.50f, 0.88f, 8, 27, Color(0xFF0B1512))
    rain(150, Color(0x40BCD2C4), 6)
}

private fun DrawScope.fireplace() {
    drawRect(Color(0xFF140E0C))
    val w = size.width
    val h = size.height
    val brickH = h / 11
    val brickW = w / 11
    for (row in 0..11) for (column in -1..11) {
        val shift = if (row % 2 == 0) 0f else brickW / 2
        val shade = if ((row * 7 + column * 3) % 5 == 0) Color(0xFF2E1B15) else Color(0xFF241612)
        drawRect(shade, Offset(column * brickW + shift + w * 0.002f, row * brickH + w * 0.002f), Size(brickW - w * 0.004f, brickH - w * 0.004f))
    }
    val hearth = Path().apply {
        moveTo(w * 0.24f, h)
        lineTo(w * 0.24f, h * 0.44f)
        quadraticTo(w * 0.5f, h * 0.12f, w * 0.76f, h * 0.44f)
        lineTo(w * 0.76f, h)
        close()
    }
    drawPath(hearth, Color(0xFF060303))
    glow(0.5f, 0.8f, 0.34f, Color(0x88C2541F))
    val base = h * 0.88f
    fire(w * 0.44f, base, w * 0.095f)
    fire(w * 0.56f, base, w * 0.085f)
    log(w * 0.35f, base + w * 0.010f, w * 0.65f, base + w * 0.004f, w * 0.026f)
}

private fun DrawScope.ocean() {
    sky(0xFF1A2140, 0xFF4A3350, 0xFF9A5A44, 0xFF141B30)
    val horizon = size.height * 0.60f
    glow(0.68f, 0.58f, 0.26f, Color(0x99E09A5A))
    drawRect(
        Brush.verticalGradient(listOf(Color(0xFF3B3148), Color(0xFF111830), Color(0xFF070B18)), horizon, size.height),
        Offset(0f, horizon), Size(size.width, size.height - horizon),
    )
    val random = Random(17)
    repeat(70) {
        val depth = random.nextFloat()
        val y = horizon + (size.height - horizon) * depth * depth
        val spread = 0.05f + depth * 0.25f
        val x = size.width * (0.68f + (random.nextFloat() - 0.5f) * spread)
        val length = size.width * (0.01f + depth * 0.04f)
        drawLine(
            Color(0xFFD99A66).copy(alpha = 0.34f * (1 - depth * 0.7f)),
            Offset(x - length, y), Offset(x + length, y), size.height * 0.003f, StrokeCap.Round,
        )
    }
}
