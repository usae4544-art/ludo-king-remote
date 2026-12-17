package com.ludoking.remote.pro.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun ConnectRadarAnimation(
    connecting: Boolean,
    connected: Boolean,
    accentColor: Color = Color(0xFF38BDF8),
    size: Dp = 84.dp
) {
    val inf = rememberInfiniteTransition(label = "connect_radar")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "radar_wave"
    )
    val sweep by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "radar_sweep"
    )

    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val maxR = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            if (connecting) {
                for (ring in 0..2) {
                    val p = (phase + ring / 3f) % 1f
                    drawCircle(
                        color = accentColor.copy(alpha = (1f - p) * 0.55f),
                        radius = maxR * (0.28f + 0.72f * p),
                        center = center,
                        style = Stroke(width = 3f)
                    )
                }
                rotate(sweep, pivot = center) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.7f to accentColor.copy(alpha = 0.08f),
                            1f to accentColor.copy(alpha = 0.65f)
                        ),
                        startAngle = 0f,
                        sweepAngle = 95f,
                        useCenter = true,
                        topLeft = Offset(center.x - maxR * 0.88f, center.y - maxR * 0.88f),
                        size = Size(maxR * 1.76f, maxR * 1.76f)
                    )
                }
            } else if (connected) {
                drawCircle(
                    color = Color(0xFF22C55E).copy(alpha = 0.25f),
                    radius = maxR * 0.85f,
                    center = center
                )
                drawCircle(
                    color = Color(0xFF4ADE80),
                    radius = maxR * 0.85f,
                    center = center,
                    style = Stroke(width = 3.5f)
                )
            } else {
                drawCircle(
                    color = accentColor.copy(alpha = 0.16f),
                    radius = maxR * 0.78f,
                    center = center
                )
                drawCircle(
                    color = accentColor.copy(alpha = 0.45f),
                    radius = maxR * 0.78f,
                    center = center,
                    style = Stroke(width = 2.5f)
                )
            }
        }

        Text(
            text = if (connected) "✅" else "📡",
            fontSize = 30.sp
        )
    }
}

private data class ConfettiPiece(
    val xFrac: Float,
    val yOffset: Float,
    val speed: Float,
    val wobble: Float,
    val size: Float,
    val color: Color
)

@Composable
fun VictoryConfettiOverlay(modifier: Modifier = Modifier) {
    val palette = listOf(
        Color(0xFFFACC15),
        Color(0xFFE11D2E),
        Color(0xFF00A651),
        Color(0xFF0088EE),
        Color(0xFFEC4899),
        Color(0xFF38BDF8)
    )
    val pieces = remember {
        List(46) { i ->
            ConfettiPiece(
                xFrac = Random.nextFloat(),
                yOffset = Random.nextFloat(),
                speed = 0.65f + Random.nextFloat() * 0.75f,
                wobble = Random.nextFloat() * 6.28f,
                size = 7f + Random.nextFloat() * 7f,
                color = palette[i % palette.size]
            )
        }
    }

    val inf = rememberInfiniteTransition(label = "confetti")
    val tick by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "confetti_fall"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        for (p in pieces) {
            val yFrac = (p.yOffset + tick * p.speed) % 1.05f
            val x = p.xFrac * size.width + sin(yFrac * 2.0 * PI + p.wobble).toFloat() * 18f
            val y = yFrac * size.height
            rotate(degrees = (tick * 360f * p.speed), pivot = Offset(x, y)) {
                drawRect(
                    color = p.color,
                    topLeft = Offset(x - p.size / 2f, y - p.size / 2f),
                    size = Size(p.size, p.size * 0.6f)
                )
            }
        }
    }
}
