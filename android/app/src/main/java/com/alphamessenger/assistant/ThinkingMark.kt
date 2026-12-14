package com.alphamessenger.assistant

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The assistant's thinking mark: a seed dot bursts into a breathing cloud that keeps
 * gathering into an α; when thinking ends the cloud settles into a still α.
 */
@Composable
fun ThinkingMark(live: Boolean, liveColor: Color, doneColor: Color, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(live) {
        if (!live) return@LaunchedEffect
        val from = time
        val t0 = withFrameNanos { it }
        while (true) withFrameNanos { time = from + (it - t0) / 1e9f }
    }
    val settle by animateFloatAsState(if (live) 0f else 1f, tween(600), label = "settle")
    val color by animateColorAsState(if (live) liveColor else doneColor, tween(600), label = "markColor")
    Canvas(modifier.size(size)) {
        val w = this.size.minDimension
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val reach = w * 0.42f
        val unit = w / 22f
        val t = time
        if (settle == 0f && t < SEED_S) {
            val grow = smooth(t / 0.45f) * (1f - 0.55f * smooth((t - 0.6f) / 0.5f))
            drawCircle(color, unit * 2.6f * grow * (1f + 0.12f * sin(t * 14f)), c)
            return@Canvas
        }
        val burst = if (t < SEED_S + BURST_S) overshoot((t - SEED_S) / BURST_S) else 1f
        val k = burst + (1f - burst) * settle
        val cyc = (t % CYCLE_S) / CYCLE_S
        val formed = smooth((cyc - 0.35f) / 0.2f) * (1f - smooth((cyc - 0.8f) / 0.15f))
        val m = formed + (1f - formed) * settle
        for (i in 0 until POINTS) {
            val ph = Dots.cloudPh[i]
            val wx = Dots.cloudX[i] * 0.9f + 0.08f * sin(t * 1.7f + ph)
            val wy = Dots.cloudY[i] * 0.9f + 0.08f * cos(t * 1.3f + ph * 1.4f)
            val x = wx + (Dots.alphaX[i] - wx) * m
            val y = wy + (Dots.alphaY[i] - wy) * m
            val z = 0.55f + 0.45f * m + 0.25f * (1f - m) * sin(t * 3f + ph)
            val twinkle = 0.75f + 0.25f * sin(t * 5f + i)
            val liveAlpha = (0.22f + 0.78f * z) * twinkle
            val a = (liveAlpha + (0.9f - liveAlpha) * settle).coerceIn(0f, 1f)
            val r = max(unit * 0.6f, unit * (0.7f + 1.5f * z))
            drawCircle(color.copy(alpha = color.alpha * a), r, Offset(c.x + x * reach * k, c.y + y * reach * k))
        }
    }
}

private const val SEED_S = 1.1f
private const val BURST_S = 0.5f
private const val CYCLE_S = 5f
private const val POINTS = 24

private fun smooth(x: Float): Float = if (x <= 0f) 0f else if (x >= 1f) 1f else x * x * (3f - 2f * x)

private fun overshoot(x: Float): Float {
    val v = min(1f, max(0f, x)) - 1f
    return 1f + 2.7f * v * v * v + 1.7f * v * v
}

// The α as one stroke of four cubics on a 48-unit grid, sampled evenly into the dots' targets.
private object Dots {
    val alphaX = FloatArray(POINTS)
    val alphaY = FloatArray(POINTS)
    val cloudX = FloatArray(POINTS)
    val cloudY = FloatArray(POINTS)
    val cloudPh = FloatArray(POINTS)

    init {
        val curves = arrayOf(
            floatArrayOf(37f, 14f, 33f, 29f, 27f, 35f, 19f, 35f),
            floatArrayOf(19f, 35f, 12.5f, 35f, 10f, 30f, 10f, 25.5f),
            floatArrayOf(10f, 25.5f, 10f, 19.5f, 14f, 14.5f, 19.5f, 14.5f),
            floatArrayOf(19.5f, 14.5f, 28f, 14.5f, 30f, 27f, 38f, 35f),
        )
        for (i in 0 until POINTS) {
            val u = i.toFloat() / (POINTS - 1) * 4f
            val s = min(3, floor(u).toInt())
            val t = u - s
            val p = curves[s]
            val m = 1f - t
            val x = m * m * m * p[0] + 3 * m * m * t * p[2] + 3 * m * t * t * p[4] + t * t * t * p[6]
            val y = m * m * m * p[1] + 3 * m * m * t * p[3] + 3 * m * t * t * p[5] + t * t * t * p[7]
            alphaX[i] = (x - 24f) / 15f
            alphaY[i] = (y - 24.5f) / 15f
            // A sunflower disc spreads the cloud evenly without randomness.
            val a = i * 2.39996f
            val r = sqrt((i + 0.5f) / POINTS)
            cloudX[i] = cos(a) * r
            cloudY[i] = sin(a) * r
            cloudPh[i] = i * 0.9f
        }
    }
}
