package ru.andreygeben.globusclock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import ru.andreygeben.globusclock.weather.WeatherKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Small custom line/fill weather glyphs, drawn locally so no emoji font is required on TV. */
@Composable
internal fun WeatherGlyph(kind: WeatherKind, isDay: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = minOf(size.width, size.height)
        val c = center
        val warm = Color(0xFFFFD58A)
        val ice = Color(0xFFD7ECF8)
        val cloudColor = Color(0xFFB9D9EB)
        val stroke = s * .065f

        fun drawCloud(color: Color, cx: Float, cy: Float, scale: Float) {
            drawCircle(color, s * .145f * scale, Offset(cx - s * .15f * scale, cy + s * .055f * scale))
            drawCircle(color, s * .185f * scale, Offset(cx + s * .055f * scale, cy - s * .035f * scale))
            drawCircle(color, s * .135f * scale, Offset(cx + s * .23f * scale, cy + s * .065f * scale))
            drawRoundRect(
                color = color,
                topLeft = Offset(cx - s * .33f * scale, cy + s * .025f * scale),
                size = Size(s * .68f * scale, s * .21f * scale),
                cornerRadius = CornerRadius(s * .11f * scale)
            )
        }

        fun sun(cx: Float, cy: Float, radius: Float) {
            drawCircle(warm, radius * .56f, Offset(cx, cy))
            for (i in 0 until 8) {
                val a = i * PI.toFloat() / 4f
                val dx = cos(a)
                val dy = sin(a)
                drawLine(
                    warm.copy(alpha = .88f),
                    Offset(cx + dx * radius * .82f, cy + dy * radius * .82f),
                    Offset(cx + dx * radius * 1.23f, cy + dy * radius * 1.23f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }

        when (kind) {
            WeatherKind.CLEAR -> if (isDay) {
                sun(c.x, c.y, s * .235f)
            } else {
                val r = s * .245f
                drawArc(
                    ice.copy(alpha = .9f),
                    startAngle = 50f,
                    sweepAngle = 265f,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(width = s * .075f, cap = StrokeCap.Round)
                )
                drawCircle(warm.copy(alpha = .9f), s * .038f, Offset(c.x + s * .19f, c.y - s * .14f))
            }

            WeatherKind.PARTLY_CLOUDY -> {
                if (isDay) sun(c.x - s * .16f, c.y - s * .14f, s * .20f)
                drawCloud(cloudColor, c.x + s * .04f, c.y + s * .085f, .88f)
            }

            WeatherKind.CLOUDY -> {
                drawCloud(cloudColor.copy(alpha = .42f), c.x - s * .11f, c.y - s * .075f, .73f)
                drawCloud(cloudColor, c.x + s * .06f, c.y + s * .095f, .86f)
            }

            WeatherKind.FOG -> {
                drawCloud(cloudColor.copy(alpha = .74f), c.x, c.y - s * .095f, .82f)
                for (i in 0 until 3) {
                    val y = c.y + s * (.12f + i * .085f)
                    val inset = s * (.25f - i * .045f)
                    drawLine(
                        cloudColor.copy(alpha = .78f - i * .15f),
                        Offset(c.x - inset, y),
                        Offset(c.x + inset * (if (i == 1) .78f else 1f), y),
                        strokeWidth = stroke * .88f,
                        cap = StrokeCap.Round
                    )
                }
            }

            WeatherKind.RAIN -> {
                drawCloud(cloudColor.copy(alpha = .88f), c.x, c.y - s * .10f, .83f)
                for (i in -1..1) {
                    val x = c.x + i * s * .155f
                    drawLine(
                        Color(0xFF8ED8FA),
                        Offset(x + s * .025f, c.y + s * .11f),
                        Offset(x - s * .025f, c.y + s * .245f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }

            WeatherKind.SNOW -> {
                val radius = s * .33f
                for (i in 0 until 3) {
                    val a = i * PI.toFloat() / 3f - PI.toFloat() / 2f
                    val dx = cos(a)
                    val dy = sin(a)
                    drawLine(
                        ice.copy(alpha = .92f),
                        Offset(c.x - dx * radius, c.y - dy * radius),
                        Offset(c.x + dx * radius, c.y + dy * radius),
                        strokeWidth = stroke * .85f,
                        cap = StrokeCap.Round
                    )
                    for (branch in listOf(-1, 1)) {
                        val b = a + branch * PI.toFloat() / 3f
                        val bx = c.x + dx * radius * .66f
                        val by = c.y + dy * radius * .66f
                        drawLine(
                            ice.copy(alpha = .82f),
                            Offset(bx, by),
                            Offset(bx + cos(b) * radius * .27f, by + sin(b) * radius * .27f),
                            strokeWidth = stroke * .72f,
                            cap = StrokeCap.Round
                        )
                    }
                }
                drawCircle(warm, s * .055f, c)
            }

            WeatherKind.THUNDER -> {
                drawCloud(cloudColor.copy(alpha = .84f), c.x, c.y - s * .11f, .84f)
                val bolt = Path().apply {
                    moveTo(c.x + s * .055f, c.y + s * .055f)
                    lineTo(c.x - s * .085f, c.y + s * .20f)
                    lineTo(c.x + s * .005f, c.y + s * .20f)
                    lineTo(c.x - s * .06f, c.y + s * .33f)
                }
                drawPath(bolt, warm, style = Stroke(width = stroke, cap = StrokeCap.Round))
            }
        }
    }
}
