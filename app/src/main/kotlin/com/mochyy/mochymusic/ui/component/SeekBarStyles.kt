package com.mochyy.mochymusic.ui.component

import androidx.annotation.StringRes
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import kotlin.math.sin

// seek bar appearance chosen per player style, the wavy variants are drawn as a path and not a shader so they animate the same on every supported android version
/** [displayName] is the plain English name; the UI shows [labelRes], which follows the app language. */
enum class SeekBarStyle(val displayName: String, @StringRes val labelRes: Int) {
    DEFAULT("Default", R.string.pc_style_default),
    M3_EXPRESSIVE("Material 3 Expressive 1", R.string.pc_seek_m3_expressive_1),
    M3_EXPRESSIVE_LINE("Material 3 Expressive slider 2", R.string.pc_seek_m3_expressive_2),
    PLAIN("plain", R.string.pc_seek_plain),
}

private const val WaveSpeedMillis = 1400
private val WaveLength = 22.dp
private val WaveAmplitude = 3.5.dp

/** One pass of the loading sweep across the bar. */
private const val LoadingSweepMillis = 1500

/** The sweep's length, as a share of the bar. */
private const val LoadingSweepLength = 0.34f

/** How bright the sweep gets at its middle. */
private const val LoadingSweepPeak = 0.7f

/** Eases in and out of each pass, so the light speeds across the middle and slows at the ends. */
private val LoadingSweepEasing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)

// draws the seek bar for the style, fraction is the playback position from 0 to 1 and active lifts the bar while the user is dragging like the default track
@Composable
fun SeekBarTrack(
    style: SeekBarStyle,
    fraction: Float,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    animateWave: Boolean = true,
    active: Boolean = false,
    /** The track is still loading: a light sweeps along the bar instead of the wave moving. */
    loading: Boolean = false,
) {
    SeekBarTrack(
        style = style,
        fractionProvider = { fraction },
        activeColor = activeColor,
        inactiveColor = inactiveColor,
        modifier = modifier,
        animateWave = animateWave,
        active = active,
        loading = loading,
    )
}

// same bar but the fraction is read while drawing so a moving position redraws the bar without recomposing whatever holds it, a stopped clock holds the wave and sweep still when the player is collapsed
@Composable
fun SeekBarTrack(
    style: SeekBarStyle,
    fractionProvider: () -> Float,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
    animateWave: Boolean = true,
    active: Boolean = false,
    loading: Boolean = false,
    clockRunning: Boolean = true,
    // how far the bar has opened under the finger, 0 to 1; without it the bar springs open on its own while active
    expandProvider: (() -> Float)? = null,
) {
    val wavy = style == SeekBarStyle.M3_EXPRESSIVE || style == SeekBarStyle.M3_EXPRESSIVE_LINE
    val ownExpand = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = SeekBarExpandSpring,
        label = "seekExpand",
    )
    val expand = expandProvider ?: { ownExpand.value }

    // the wave flattens out when playback is paused, the user grabs the bar or the track is loading, so the shape always shows whether audio is moving
    val waveScaleState = animateFloatAsState(
        targetValue = if (animateWave && !active && !loading) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "seekWaveScale",
    )
    val loadingAlphaState = animateFloatAsState(
        targetValue = if (loading) 1f else 0f,
        animationSpec = tween(durationMillis = if (loading) 320 else 220),
        label = "seekLoading",
    )

    val context = androidx.compose.ui.platform.LocalContext.current
    val lowEndDevice = remember(context) { com.mochyy.mochymusic.utils.LowRamGuard.isLowEndDevice(context) }
    // derived so animating waveScale, loadingAlpha or playing shimmer redraws the canvas without recomposing the track at 120 hz
    val needsClock by remember(wavy, animateWave, active, loading) {
        androidx.compose.runtime.derivedStateOf {
            (animateWave && !active && !loading) ||
                (wavy && waveScaleState.value > 0f) ||
                loading || loadingAlphaState.value > 0f
        }
    }
    val clockMs = remember { mutableLongStateOf(0L) }
    val waveCache = remember { WavyPathCache() }
    LaunchedEffect(needsClock, clockRunning) {
        if (!needsClock || !clockRunning) return@LaunchedEffect
        // the clock is absolute time, so catch up now instead of showing the old phase for a frame
        clockMs.longValue = System.nanoTime() / 1_000_000L
        while (true) {
            withFrameMillis { clockMs.longValue = it }
        }
    }

    // fixed room for the fully open bar (and its spring's overshoot), so opening it only redraws and never moves anything
    val height: Dp = when (style) {
        SeekBarStyle.DEFAULT -> 16.dp
        SeekBarStyle.M3_EXPRESSIVE, SeekBarStyle.M3_EXPRESSIVE_LINE -> 20.dp
        SeekBarStyle.PLAIN -> 16.dp
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val f = fractionProvider().coerceIn(0f, 1f)
        val open = expand()
        val waveScale = waveScaleState.value
        val loadingAlpha = loadingAlphaState.value
        val phase = if (wavy && waveScale > 0f) {
            (clockMs.longValue % WaveSpeedMillis) / WaveSpeedMillis.toFloat()
        } else {
            0f
        }
        val sheenProgress = if (animateWave && !loading) {
            (clockMs.longValue % 2100L) / 2100f
        } else {
            -1f
        }
        when (style) {
            SeekBarStyle.DEFAULT -> drawDefaultTrack(f, open, activeColor, inactiveColor, sheenProgress)
            SeekBarStyle.PLAIN -> drawPlainTrack(f, open, activeColor, inactiveColor, sheenProgress)
            SeekBarStyle.M3_EXPRESSIVE -> drawWavyTrack(
                cache = waveCache,
                fraction = f,
                open = open,
                phase = phase,
                waveScale = waveScale,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                thumb = ThumbShape.ROUND,
            )
            SeekBarStyle.M3_EXPRESSIVE_LINE -> drawWavyTrack(
                cache = waveCache,
                fraction = f,
                open = open,
                phase = phase,
                waveScale = waveScale,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                thumb = ThumbShape.LINE,
            )
        }
        if (loadingAlpha > 0.005f) {
            val t = (clockMs.longValue % LoadingSweepMillis) / LoadingSweepMillis.toFloat()
            drawLoadingSweep(
                progress = LoadingSweepEasing.transform(t),
                color = activeColor,
                alpha = loadingAlpha,
                thickness = if (style == SeekBarStyle.DEFAULT) defaultBarThickness(open) else null,
            )
        }
    }
}

// a soft light running along the bar while the track loads, fading in at its leading edge and out at its tail so it reads as light passing through the bar
private fun DrawScope.drawLoadingSweep(progress: Float, color: Color, alpha: Float, thickness: Dp?) {
    val y = size.height / 2f
    val stroke = thickness?.toPx() ?: 4.dp.toPx()
    val inset = if (thickness != null) stroke / 2f else 0f
    val length = size.width * LoadingSweepLength
    val centre = -length / 2f + (size.width + length) * progress
    val from = centre - length / 2f
    val to = centre + length / 2f
    val start = from.coerceAtLeast(inset)
    val end = to.coerceAtMost(size.width - inset)
    if (end <= start) return
    drawLine(
        brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.5f to color.copy(alpha = color.alpha * LoadingSweepPeak * alpha),
            1f to Color.Transparent,
            startX = from,
            endX = to,
        ),
        start = Offset(start, y),
        end = Offset(end, y),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
}

private enum class ThumbShape { ROUND, LINE }

// one spring for the bar opening under the finger and everything that moves with it
val SeekBarExpandSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)

// the default bar is 7dp at rest and 14dp held
private fun defaultBarThickness(open: Float): Dp = (7f + 7f * open).dp

// thin bars get a touch thicker and their thumb a touch bigger while held
private fun heldStroke(open: Float): Dp = (4f + 2f * open).dp

private fun DrawScope.drawDefaultTrack(
    fraction: Float,
    open: Float,
    activeColor: Color,
    inactiveColor: Color,
    sheenProgress: Float = -1f,
) {
    val h = defaultBarThickness(open).toPx()
    val y = size.height / 2f
    val startX = h / 2f
    val end = (startX + (size.width - h) * fraction).coerceAtLeast(startX)

    // Glass groove track with faint luminous top highlight
    drawLine(
        color = inactiveColor,
        start = Offset(startX, y),
        end = Offset(size.width - startX, y),
        strokeWidth = h,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = Color.White.copy(alpha = 0.14f),
        start = Offset(startX, y - h * 0.28f),
        end = Offset(size.width - startX, y - h * 0.28f),
        strokeWidth = 1.dp.toPx(),
        cap = StrokeCap.Round,
    )
    // Layered ambient moonlight mist hugging the filled liquid bar
    if (fraction > 0.01f) {
        drawLine(
            brush = Brush.horizontalGradient(
                0f to activeColor.copy(alpha = 0.06f),
                0.55f to activeColor.copy(alpha = 0.22f),
                1f to Color.White.copy(alpha = 0.44f),
                startX = startX,
                endX = end.coerceAtLeast(startX + 1f),
            ),
            start = Offset(startX, y),
            end = Offset(end, y),
            strokeWidth = h + 11.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    // Pearlescent aurora-white gradient body (soft tail -> pure luminous white crest)
    if (end > startX + 1f) {
        drawLine(
            brush = Brush.horizontalGradient(
                0f to activeColor.copy(alpha = 0.32f),
                0.52f to activeColor.copy(alpha = 0.72f),
                0.86f to Color.White.copy(alpha = 0.94f),
                1f to Color.White,
                startX = startX,
                endX = end,
            ),
            start = Offset(startX, y),
            end = Offset(end, y),
            strokeWidth = h,
            cap = StrokeCap.Round,
        )
    } else {
        drawLine(
            color = activeColor.copy(alpha = 0.9f),
            start = Offset(startX, y),
            end = Offset(end, y),
            strokeWidth = h,
            cap = StrokeCap.Round,
        )
    }
    // Dual liquid-light comets + trailing micro shimmer sparks + double-halo breathing glass bead
    if (sheenProgress >= 0f && end > startX + 8f) {
        val barLen = (end - startX).coerceAtLeast(1f)
        // Comet 1: broad luminous pearl mist
        val band1W = (barLen * 0.50f).coerceIn(32.dp.toPx(), 138.dp.toPx())
        val cx1 = startX - band1W * 0.5f + (barLen + band1W) * sheenProgress
        val sx1 = (cx1 - band1W * 0.5f).coerceAtLeast(startX)
        val ex1 = (cx1 + band1W * 0.5f).coerceAtMost(end)
        if (ex1 > sx1) {
            drawLine(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.45f to Color.White.copy(alpha = 0.72f),
                    0.75f to Color.White,
                    1f to Color.Transparent,
                    startX = cx1 - band1W * 0.5f,
                    endX = cx1 + band1W * 0.5f,
                ),
                start = Offset(sx1, y),
                end = Offset(ex1, y),
                strokeWidth = h * 1.15f,
                cap = StrokeCap.Round,
            )
        }
        // Comet 2: sharp specular highlight racing half a cycle behind
        val p2 = (sheenProgress + 0.5f) % 1f
        val band2W = (barLen * 0.24f).coerceIn(18.dp.toPx(), 64.dp.toPx())
        val cx2 = startX - band2W * 0.5f + (barLen + band2W) * p2
        val sx2 = (cx2 - band2W * 0.5f).coerceAtLeast(startX)
        val ex2 = (cx2 + band2W * 0.5f).coerceAtMost(end)
        if (ex2 > sx2) {
            drawLine(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.96f),
                    1f to Color.Transparent,
                    startX = cx2 - band2W * 0.5f,
                    endX = cx2 + band2W * 0.5f,
                ),
                start = Offset(sx2, y),
                end = Offset(ex2, y),
                strokeWidth = (h * 0.52f).coerceAtLeast(2.dp.toPx()),
                cap = StrokeCap.Round,
            )
        }
        // 3 delicate starlight shimmer dots drifting gently along the played span
        for (i in 0..2) {
            val sp = ((sheenProgress + i * 0.33f) % 1f)
            val dx = startX + barLen * sp
            val dy = y + sin(sp * Math.PI.toFloat() * 4f + i * 1.9f) * (h * 0.72f)
            val twinkle = sin(sp * Math.PI.toFloat()).coerceIn(0f, 1f)
            drawCircle(
                color = Color.White.copy(alpha = 0.65f * twinkle),
                radius = (1.6f + 1.4f * twinkle).dp.toPx(),
                center = Offset(dx, dy),
            )
        }
        val breath = 0.55f + 0.45f * sin(sheenProgress * Math.PI.toFloat() * 2f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.58f * breath),
                0.55f to activeColor.copy(alpha = 0.24f * breath),
                1f to Color.Transparent,
                center = Offset(end, y),
                radius = (h * 1.65f + 5.dp.toPx() * breath).coerceAtLeast(1f),
            ),
            radius = h * 1.65f + 5.dp.toPx() * breath,
            center = Offset(end, y),
        )
        drawCircle(
            color = Color.White,
            radius = (h * 0.64f).coerceAtLeast(4.dp.toPx()),
            center = Offset(end, y),
        )
    }
}

private fun DrawScope.drawPlainTrack(
    fraction: Float,
    open: Float,
    activeColor: Color,
    inactiveColor: Color,
    sheenProgress: Float = -1f,
) {
    val y = size.height / 2f
    val stroke = heldStroke(open).toPx()
    val thumbRadius = (7f + 1f * open).dp.toPx()
    // keep the thumb inside [0, size.width] even under offscreen layers (e.g. stream failure overlay)
    val inset = 8.dp.toPx().coerceAtMost(size.width * 0.5f)
    val endX = (size.width - inset).coerceAtLeast(inset)
    val x = inset + (endX - inset) * fraction
    drawLine(
        color = inactiveColor,
        start = Offset(inset, y),
        end = Offset(endX, y),
        strokeWidth = stroke,
        cap = StrokeCap.Round,
    )
    if (fraction > 0.01f) {
        drawLine(
            brush = Brush.horizontalGradient(
                0f to activeColor.copy(alpha = 0.06f),
                0.7f to activeColor.copy(alpha = 0.20f),
                1f to Color.White.copy(alpha = 0.34f),
                startX = inset,
                endX = x.coerceAtLeast(inset + 1f),
            ),
            start = Offset(inset, y),
            end = Offset(x, y),
            strokeWidth = stroke + 6.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
    if (x > inset + 1f) {
        drawLine(
            brush = Brush.horizontalGradient(
                0f to activeColor.copy(alpha = 0.38f),
                0.65f to activeColor.copy(alpha = 0.78f),
                1f to Color.White.copy(alpha = 0.98f),
                startX = inset,
                endX = x,
            ),
            start = Offset(inset, y),
            end = Offset(x, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    } else {
        drawLine(
            color = activeColor.copy(alpha = 0.85f),
            start = Offset(inset, y),
            end = Offset(x, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
    if (sheenProgress >= 0f && x > inset + 8f) {
        val barLen = (x - inset).coerceAtLeast(1f)
        val bandW = (barLen * 0.44f).coerceIn(26.dp.toPx(), 110.dp.toPx())
        val cx = inset - bandW * 0.5f + (barLen + bandW) * sheenProgress
        val sx = (cx - bandW * 0.5f).coerceAtLeast(inset)
        val ex = (cx + bandW * 0.5f).coerceAtMost(x)
        if (ex > sx) {
            drawLine(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.5f to Color.White.copy(alpha = 0.96f),
                    1f to Color.Transparent,
                    startX = cx - bandW * 0.5f,
                    endX = cx + bandW * 0.5f,
                ),
                start = Offset(sx, y),
                end = Offset(ex, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        val breath = 0.55f + 0.45f * sin(sheenProgress * Math.PI.toFloat() * 2f)
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.White.copy(alpha = 0.58f * breath),
                0.55f to activeColor.copy(alpha = 0.24f * breath),
                1f to Color.Transparent,
                center = Offset(x, y),
                radius = (thumbRadius + 9.dp.toPx() * breath).coerceAtLeast(1f),
            ),
            radius = thumbRadius + 9.dp.toPx() * breath,
            center = Offset(x, y),
        )
    }
    drawCircle(color = Color.White, radius = thumbRadius, center = Offset(x, y))
}

// caches the static multi-period sine path so 120hz wave playback shifts via translate instead of rebuilding vertices each frame
private class WavyPathCache {
    val path = Path()
    private val tipPath = Path()
    private var cachedWidth = -1f
    private var cachedY = -1f
    private var cachedWavelength = -1f
    private var cachedAmplitude = -1f
    private var cachedStep = -1f
    private var cachedStrokeWidth = -1f
    var strokeStyle = Stroke(width = 1f, cap = StrokeCap.Round)
        private set

    fun strokeFor(width: Float): Stroke {
        if (kotlin.math.abs(width - cachedStrokeWidth) > 0.05f) {
            cachedStrokeWidth = width
            strokeStyle = Stroke(width = width, cap = StrokeCap.Round)
        }
        return strokeStyle
    }

    fun ensure(width: Float, y: Float, wavelength: Float, amplitude: Float, step: Float) {
        if (kotlin.math.abs(width - cachedWidth) < 0.5f &&
            kotlin.math.abs(y - cachedY) < 0.5f &&
            kotlin.math.abs(wavelength - cachedWavelength) < 0.5f &&
            kotlin.math.abs(amplitude - cachedAmplitude) < 0.05f &&
            kotlin.math.abs(step - cachedStep) < 0.05f
        ) return
        cachedWidth = width
        cachedY = y
        cachedWavelength = wavelength
        cachedAmplitude = amplitude
        cachedStep = step
        path.reset()
        val span = width + wavelength + step
        val twoPiOverWave = (2.0 * Math.PI / wavelength).toFloat()
        path.moveTo(0f, y)
        var px = step
        while (px < span) {
            path.lineTo(px, y + sin(px * twoPiOverWave) * amplitude)
            px += step
        }
        path.lineTo(span, y + sin(span * twoPiOverWave) * amplitude)
    }

    // builds only the short end segment so the wave ends get true tangent-aligned round caps without slicing a diagonal stroke
    fun buildSegment(fromX: Float, toX: Float, y: Float, wavelength: Float, amplitude: Float, phase: Float, step: Float): Path {
        tipPath.reset()
        val twoPiOverWave = (2.0 * Math.PI / wavelength).toFloat()
        val phaseRad = phase * 2f * (2f * Math.PI.toFloat())
        tipPath.moveTo(fromX, y + sin(fromX * twoPiOverWave + phaseRad) * amplitude)
        var px = fromX + step
        while (px < toX) {
            tipPath.lineTo(px, y + sin(px * twoPiOverWave + phaseRad) * amplitude)
            px += step
        }
        tipPath.lineTo(toX, y + sin(toX * twoPiOverWave + phaseRad) * amplitude)
        return tipPath
    }
}

// material 3's expressive slider, the played part ripples, the rest stays flat and the thumb sits on the boundary between them
private fun DrawScope.drawWavyTrack(
    cache: WavyPathCache,
    fraction: Float,
    open: Float,
    phase: Float,
    waveScale: Float,
    activeColor: Color,
    inactiveColor: Color,
    thumb: ThumbShape,
) {
    val y = size.height / 2f
    val stroke = heldStroke(open).toPx()
    val wavelength = WaveLength.toPx()
    val amplitude = WaveAmplitude.toPx() * waveScale

    val thumbGap = when (thumb) {
        ThumbShape.ROUND -> 9.dp.toPx()
        ThumbShape.LINE -> 7.dp.toPx()
    }
    val startX = when (thumb) {
        ThumbShape.ROUND -> 9.dp.toPx()
        ThumbShape.LINE -> 3.dp.toPx()
    }.coerceAtMost(size.width * 0.5f)
    val endX = (size.width - thumbGap).coerceAtLeast(startX)
    val usable = (endX - startX).coerceAtLeast(0f)
    val x = startX + usable * fraction
    val activeSpan = x - startX

    if (activeSpan > 0.5f) {
        if (amplitude <= 0.05f) {
            drawLine(
                color = activeColor,
                start = Offset(startX, y),
                end = Offset(x, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        } else {
            val step = 0.75.dp.toPx()
            cache.ensure(size.width, y, wavelength, amplitude, step)
            val strokeStyle = cache.strokeFor(stroke)
            if (activeSpan <= stroke * 4f) {
                drawPath(
                    path = cache.buildSegment(startX, x, y, wavelength, amplitude, phase, step),
                    color = activeColor,
                    style = strokeStyle,
                )
            } else {
                val shiftPx = ((phase * 2f) % 1f).let { if (it < 0f) it + 1f else it } * wavelength
                val clipLeft = startX + stroke
                val clipRight = x - stroke
                clipRect(clipLeft, 0f, clipRight, size.height) {
                    translate(left = -shiftPx) {
                        drawPath(path = cache.path, color = activeColor, style = strokeStyle)
                    }
                }
                drawPath(
                    path = cache.buildSegment(startX, startX + stroke * 2f, y, wavelength, amplitude, phase, step),
                    color = activeColor,
                    style = strokeStyle,
                )
                drawPath(
                    path = cache.buildSegment(x - stroke * 2f, x, y, wavelength, amplitude, phase, step),
                    color = activeColor,
                    style = strokeStyle,
                )
            }
        }
    }

    val inactiveStart = (x + thumbGap).coerceAtMost(size.width)
    val inactiveEnd = (size.width - stroke * 0.5f).coerceAtLeast(0f)
    if (inactiveStart < inactiveEnd) {
        drawLine(
            color = inactiveColor,
            start = Offset(inactiveStart, y),
            end = Offset(inactiveEnd, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }

    when (thumb) {
        ThumbShape.ROUND -> drawCircle(color = activeColor, radius = (7f + 2f * open).dp.toPx(), center = Offset(x, y))
        ThumbShape.LINE -> drawLine(
            color = activeColor,
            start = Offset(x, y - size.height / 2.4f),
            end = Offset(x, y + size.height / 2.4f),
            strokeWidth = (4f + 1f * open).dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}
