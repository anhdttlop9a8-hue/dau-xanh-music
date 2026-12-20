package com.mochyy.mochymusic.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.eq.audio.AudioTap
import com.mochyy.mochymusic.eq.audio.SpectrumAnalyzer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

private const val WaveBandCount = 24
private val WaveBands = DoubleArray(WaveBandCount) { i ->
    65.0 * (7_200.0 / 65.0).pow(i / (WaveBandCount - 1.0))
}

/**
 * Lively GPU-accelerated live music wave visualizer for the Now Playing screen.
 * Reads real-time 24-band FFT audio levels from [AudioTap] when audio runs through the DSP chain,
 * and smoothly falls back to a multi-harmonic rhythmic wave if playback is offloaded,
 * settling cleanly when paused or hidden so zero GPU/CPU is burned off-screen.
 */
@Composable
fun LiveMusicWaveVisualizer(
    isPlaying: Boolean,
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp,
) {
    val analyzer = remember { SpectrumAnalyzer(WaveBands) }
    val bars = remember { FloatArray(WaveBandCount) { 0.08f } }
    val peaks = remember { FloatArray(WaveBandCount) { 0.08f } }
    val clockTick = remember { mutableFloatStateOf(0f) }

    DisposableEffect(active) {
        if (active) AudioTap.listen()
        onDispose { if (active) AudioTap.stopListening() }
    }

    LaunchedEffect(active, isPlaying) {
        if (!active) return@LaunchedEffect
        var lastNanos = -1L
        var elapsed = 0f
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos < 0L) 0.016f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = frameNanos
                elapsed += dt

                val liveAudio = isPlaying && analyzer.update()
                var anyMoving = isPlaying
                for (i in 0 until WaveBandCount) {
                    val target = when {
                        !isPlaying -> 0.07f
                        liveAudio -> {
                            // Apply pink-noise perceptual treble tilt (+0dB bass -> +22dB treble) so right-side high-frequency bars dance as vividly as bass/mids
                            val u = i / (WaveBandCount - 1f)
                            val rawDb = analyzer.levels[i]
                            val neighborDb = if (i > 0) analyzer.levels[i - 1] else rawDb
                            val blendedDb = (rawDb * 0.78f + neighborDb * 0.22f) + u * 22f
                            val norm = ((blendedDb + 58f) / 48f).coerceIn(0f, 1f)
                            val centerBoost = 0.82f + 0.24f * sin(PI.toFloat() * (i + 0.5f) / WaveBandCount)
                            val rhythmicFloor = 0.08f * abs(sin(elapsed * 5.6f + i * 0.48f))
                            (0.12f + norm.pow(0.72f) * 0.88f * centerBoost + rhythmicFloor).coerceIn(0.12f, 1f)
                        }
                        else -> {
                            // Multi-harmonic rhythmic beat envelope when AudioTap isn't active (e.g. hardware offload)
                            val u = i / (WaveBandCount - 1f)
                            val bell = 0.35f + 0.65f * sin(u * PI.toFloat())
                            val beat = (0.5f + 0.5f * sin(elapsed * 7.8f)).pow(2.2f)
                            val waveA = abs(sin(elapsed * 5.2f + i * 0.52f))
                            val waveB = abs(sin(elapsed * 9.4f - i * 0.37f))
                            (0.14f + bell * (0.42f * waveA + 0.32f * waveB + 0.26f * beat)).coerceIn(0.12f, 0.96f)
                        }
                    }
                    val rate = if (target > bars[i]) 22f else 9f
                    bars[i] += (target - bars[i]) * (1f - exp(-rate * dt))
                    if (bars[i] >= peaks[i]) {
                        peaks[i] = bars[i]
                    } else {
                        peaks[i] = (peaks[i] - dt * 0.65f).coerceAtLeast(bars[i])
                    }
                    if (!isPlaying && (bars[i] > 0.08f || peaks[i] > 0.08f)) anyMoving = true
                }
                clockTick.floatValue = elapsed
                if (!anyMoving) {
                    // Nothing left to decay; loop will pause smoothly on next LaunchedEffect restart
                }
            }
            if (!isPlaying && bars.all { it <= 0.085f }) break
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val t = clockTick.floatValue
        val w = size.width
        val h = size.height
        val midY = h * 0.5f

        // Layer 1: Silky glowing Bezier aura ribbon flowing behind the bars
        val ribbon = Path()
        val steps = WaveBandCount
        for (i in 0 until steps) {
            val x = (i.toFloat() / (steps - 1)) * w
            val amp = bars[i] * (h * 0.42f)
            val y = midY + sin(t * 4.5f + i * 0.6f) * amp * 0.55f
            if (i == 0) {
                ribbon.moveTo(x, y)
            } else {
                val prevX = ((i - 1).toFloat() / (steps - 1)) * w
                val prevAmp = bars[i - 1] * (h * 0.42f)
                val prevY = midY + sin(t * 4.5f + (i - 1) * 0.6f) * prevAmp * 0.55f
                val cx = (prevX + x) * 0.5f
                ribbon.cubicTo(cx, prevY, cx, y, x, y)
            }
        }
        drawPath(
            path = ribbon,
            brush = Brush.horizontalGradient(
                listOf(
                    accentColor.copy(alpha = 0.05f),
                    accentColor.copy(alpha = 0.34f),
                    Color.White.copy(alpha = 0.40f),
                    accentColor.copy(alpha = 0.34f),
                    accentColor.copy(alpha = 0.05f),
                ),
            ),
            style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
        )

        // Layer 2: 24 mirrored symmetric spectrum bars + floating peak dots
        val gap = 3.dp.toPx()
        val barW = ((w - gap * (WaveBandCount - 1)) / WaveBandCount).coerceIn(2.dp.toPx(), 6.dp.toPx())
        val totalW = barW * WaveBandCount + gap * (WaveBandCount - 1)
        val startX = (w - totalW) * 0.5f
        val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
        val barBrush = Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.92f),
                accentColor.copy(alpha = 0.88f),
                Color.White.copy(alpha = 0.78f),
            ),
            startY = 0f,
            endY = h,
        )

        for (i in 0 until WaveBandCount) {
            val energy = bars[i].coerceIn(0.06f, 1f)
            val bh = (h * 0.86f * energy).coerceAtLeast(2.5.dp.toPx())
            val x = startX + i * (barW + gap)
            val top = midY - bh * 0.5f
            drawRoundRect(
                brush = barBrush,
                topLeft = Offset(x, top),
                size = Size(barW, bh),
                cornerRadius = radius,
                alpha = 0.42f + 0.58f * energy,
            )

            // Peak-hold glowing tip when active
            if (isPlaying && peaks[i] > 0.24f) {
                val peakH = (h * 0.90f * peaks[i]).coerceAtLeast(bh)
                val peakY = (midY - peakH * 0.5f - 1.5.dp.toPx()).coerceAtLeast(1f)
                drawCircle(
                    color = Color.White.copy(alpha = 0.78f),
                    radius = (barW * 0.36f).coerceAtLeast(1.2.dp.toPx()),
                    center = Offset(x + barW * 0.5f, peakY),
                )
            }
        }
    }
}
