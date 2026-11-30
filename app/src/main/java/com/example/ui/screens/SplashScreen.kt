package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SplashAnimationScreen(
    onFinished: () -> Unit
) {
    val currentOnFinished by rememberUpdatedState(onFinished)

    val ribbonProgress = remember { Animatable(0f) }
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.80f) }
    val sparkleProgress = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            ribbonProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1150, easing = FastOutSlowInEasing)
            )
        }
        launch {
            delay(520L)
            launch {
                logoAlpha.animateTo(1f, tween(durationMillis = 620, easing = FastOutSlowInEasing))
            }
            launch {
                logoScale.animateTo(1f, tween(durationMillis = 680, easing = FastOutSlowInEasing))
            }
        }
        launch {
            delay(850L)
            sparkleProgress.animateTo(1f, tween(durationMillis = 950, easing = LinearEasing))
        }
        delay(1800L)
        exitAlpha.animateTo(0f, tween(durationMillis = 200, easing = FastOutSlowInEasing))
        currentOnFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = exitAlpha.value }
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFF6F6F2),
                        Color(0xFFEBEBE4)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Luminous cyan/teal infinity ribbon sweep + sparkle particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f - size.minDimension * 0.05f
            val rx = size.minDimension * 0.34f
            val ry = size.minDimension * 0.16f

            val infinityPath = Path()
            val steps = 120
            for (i in 0..steps) {
                val t = (i.toFloat() / steps) * (2f * PI.toFloat())
                val denom = 1f + sin(t) * sin(t)
                val x = cx + (rx * cos(t)) / denom
                val y = cy + (ry * sin(t) * cos(t)) / denom
                if (i == 0) infinityPath.moveTo(x, y) else infinityPath.lineTo(x, y)
            }

            val measure = PathMeasure().apply { setPath(infinityPath, false) }
            val totalLen = measure.length
            val head = (ribbonProgress.value * 1.15f).coerceIn(0f, 1f) * totalLen
            val tail = ((ribbonProgress.value - 0.35f).coerceAtLeast(0f) / 0.65f) * totalLen
            val trailAlpha = (1f - (ribbonProgress.value - 0.7f).coerceAtLeast(0f) / 0.3f).coerceIn(0f, 1f)

            if (head > tail && trailAlpha > 0.01f) {
                val segPath = Path()
                measure.getSegment(tail, head, segPath, true)
                // Soft outer cyan glow
                drawPath(
                    path = segPath,
                    color = Color(0xFF38BDF8).copy(alpha = 0.28f * trailAlpha),
                    style = Stroke(width = 34.dp.toPx(), cap = StrokeCap.Round)
                )
                // Mid luminous ribbon
                drawPath(
                    path = segPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF0EA5E9).copy(alpha = 0.85f * trailAlpha),
                            Color(0xFF14B8A6).copy(alpha = 0.90f * trailAlpha),
                            Color(0xFF22D3EE).copy(alpha = 0.95f * trailAlpha)
                        )
                    ),
                    style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                )
                // Bright core streak
                drawPath(
                    path = segPath,
                    color = Color.White.copy(alpha = 0.72f * trailAlpha),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Subtle sparkles & golden gleam once logo is revealed
            val sp = sparkleProgress.value
            if (sp > 0f) {
                val fadeOut = (1f - (sp - 0.65f).coerceAtLeast(0f) / 0.35f).coerceIn(0f, 1f)
                val sparkleOffsets = listOf(
                    Offset(cx - rx * 0.35f, cy - ry * 1.45f),
                    Offset(cx + rx * 0.72f, cy - ry * 1.10f),
                    Offset(cx - rx * 0.85f, cy + ry * 1.30f),
                    Offset(cx + rx * 0.62f, cy + ry * 1.42f),
                    Offset(cx - rx * 0.12f, cy + ry * 1.65f),
                    Offset(cx + rx * 0.25f, cy - ry * 1.68f)
                )
                sparkleOffsets.forEachIndexed { idx, pos ->
                    val drift = Offset(pos.x, pos.y - sp * 18.dp.toPx() * (if (idx % 2 == 0) 1f else 0.6f))
                    val radius = (3.dp + (idx % 3).dp).toPx()
                    drawCircle(
                        color = if (idx % 2 == 0) Color(0xFFFBBF24).copy(alpha = 0.65f * fadeOut)
                        else Color(0xFF38BDF8).copy(alpha = 0.55f * fadeOut),
                        radius = radius,
                        center = drift
                    )
                }
            }
        }

        // Crisp CashFlow Business Manager logo reveal
        Image(
            painter = painterResource(id = R.drawable.app_icon_logo),
            contentDescription = "CashFlow",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(280.dp)
                .clip(RoundedCornerShape(32.dp))
                .graphicsLayer {
                    alpha = logoAlpha.value
                    scaleX = logoScale.value
                    scaleY = logoScale.value
                }
        )
    }
}
