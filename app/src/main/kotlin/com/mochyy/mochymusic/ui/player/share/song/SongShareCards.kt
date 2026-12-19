// SongShareCards.kt

package com.mochyy.mochymusic.ui.player.share.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.lyrics.LyricsEntry
import com.mochyy.mochymusic.lyrics.LyricsUtils
import com.mochyy.mochymusic.ui.player.share.MochyMark
import com.mochyy.mochymusic.ui.player.share.ShareKaraokeLineSpec
import com.mochyy.mochymusic.ui.player.share.ShareKaraokeText
import com.mochyy.mochymusic.ui.player.share.rememberShareKaraokeState
import com.mochyy.mochymusic.ui.player.share.waitingInkOf
import com.mochyy.mochymusic.ui.theme.InterFontFamily

private val MusicCardWidth = 172.dp
private val LyricsCardWidth = 296.dp
private val CardLineGap = 4.dp

internal fun cardWidthOf(kind: SongShareKind): Dp = when (kind) {
    SongShareKind.MusicOnly -> MusicCardWidth
    SongShareKind.Lyrics -> LyricsCardWidth
}

// a still lyrics card shows at most this many lines of its moment
private const val StillLines = 5

// the picked lines on a picture: this size, stepping down to the smallest when there are too many for the room
private const val StillTextSize = 19f
private const val SmallestStillText = 12f

// the most room the lyrics take on the card, so even 25 one-word lines keep the card inside the picture
private val LyricsRoom = 400.dp

// the card's lyrics column: the card less its padding on both sides
private val LyricsColumnWidth = LyricsCardWidth - 36.dp

internal fun cardCornerOf(kind: SongShareKind): Dp = when (kind) {
    SongShareKind.MusicOnly -> 22.dp
    SongShareKind.Lyrics -> 24.dp
}

private fun cardText(size: Float, weight: FontWeight, color: Color, tracking: Float = -0.4f) =
    TextStyle(fontFamily = InterFontFamily, fontWeight = weight, fontSize = size.sp, letterSpacing = tracking.sp, color = color)

private val PrismRimColors = listOf(
    Color(0xD9FFFFFF),
    Color(0x997DF9FF),
    Color(0x99A58BFF),
    Color(0x99FF82C4),
    Color(0x99FFE07D),
    Color(0xCCFFFFFF),
)

// the tall card: supports 4 lively 1-tap share styles (Liquid Prism, Vinyl Spin, Editorial Poster, Pure Polaroid)
@Composable
internal fun MusicOnlyCard(session: SongShareSession, positionMs: () -> Long, moving: Boolean) {
    val preset = session.cardPreset
    val ink = if (preset == ShareCardPreset.PURE_POLAROID) Color(0xFF101714) else session.cardInk
    val cardMod = Modifier
        .width(MusicCardWidth)
        .then(
            when (preset) {
                ShareCardPreset.LIQUID_PRISM -> Modifier.border(
                    width = 1.4.dp,
                    brush = Brush.sweepGradient(PrismRimColors),
                    shape = RoundedCornerShape(cardCornerOf(SongShareKind.MusicOnly)),
                )
                ShareCardPreset.EDITORIAL_POSTER -> Modifier.border(
                    width = 1.2.dp,
                    color = ink.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(cardCornerOf(SongShareKind.MusicOnly)),
                )
                ShareCardPreset.PURE_POLAROID -> Modifier.background(Color(0xFFFAFBF9))
                ShareCardPreset.VINYL_SPIN -> Modifier.border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(cardCornerOf(SongShareKind.MusicOnly)),
                )
            },
        )
        .padding(if (preset == ShareCardPreset.PURE_POLAROID) 12.dp else 14.dp)

    Column(cardMod) {
        if (preset == ShareCardPreset.EDITORIAL_POSTER) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Spacer(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF1DB954)))
                Text("NOW PLAYING", style = cardText(8.5f, FontWeight.ExtraBold, ink.copy(alpha = 0.78f), 1.0f))
            }
        }
        if (preset == ShareCardPreset.VINYL_SPIN) {
            VinylSpinCover(
                cover = session.art.cover,
                ink = ink,
                positionMs = positionMs,
                moving = moving,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
        } else {
            CardCover(
                session.art.cover,
                ink,
                corner = if (preset == ShareCardPreset.PURE_POLAROID) 6.dp else 14.dp,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(session.share.title, style = cardText(15f, FontWeight.Bold, ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(
            session.share.artist,
            style = cardText(12f, FontWeight.SemiBold, ink.copy(alpha = 0.72f), -0.2f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        if (moving) {
            ClipProgress(session, positionMs, ink)
            Spacer(Modifier.height(8.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            MochyMark(ink, size = 11.5f)
            LiveShareWaveform(
                positionMs = positionMs,
                moving = moving,
                color = if (preset == ShareCardPreset.PURE_POLAROID) Color(0xFF15803D) else ink.copy(alpha = 0.85f),
            )
        }
    }
}

// the wide card: the song on top, then its lyrics, each line sung as the song plays in a video
@Composable
internal fun LyricsCard(session: SongShareSession, positionMs: () -> Long, moving: Boolean) {
    val preset = session.cardPreset
    val ink = if (preset == ShareCardPreset.PURE_POLAROID) Color(0xFF101714) else session.cardInk
    val cardMod = Modifier
        .width(LyricsCardWidth)
        .then(
            when (preset) {
                ShareCardPreset.LIQUID_PRISM -> Modifier.border(
                    width = 1.4.dp,
                    brush = Brush.sweepGradient(PrismRimColors),
                    shape = RoundedCornerShape(cardCornerOf(SongShareKind.Lyrics)),
                )
                ShareCardPreset.EDITORIAL_POSTER -> Modifier.border(
                    width = 1.2.dp,
                    color = ink.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(cardCornerOf(SongShareKind.Lyrics)),
                )
                ShareCardPreset.PURE_POLAROID -> Modifier.background(Color(0xFFFAFBF9))
                ShareCardPreset.VINYL_SPIN -> Modifier.border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(cardCornerOf(SongShareKind.Lyrics)),
                )
            },
        )
        .padding(18.dp)

    Column(cardMod) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (preset == ShareCardPreset.VINYL_SPIN) {
                VinylSpinCover(
                    cover = session.art.cover,
                    ink = ink,
                    positionMs = positionMs,
                    moving = moving,
                    modifier = Modifier.size(48.dp),
                )
            } else {
                CardCover(
                    session.art.cover,
                    ink,
                    corner = if (preset == ShareCardPreset.PURE_POLAROID) 6.dp else 10.dp,
                    modifier = Modifier.size(46.dp),
                )
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(session.share.title, style = cardText(15f, FontWeight.Bold, ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    session.share.artist,
                    style = cardText(12f, FontWeight.SemiBold, ink.copy(alpha = 0.72f), -0.2f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            LiveShareWaveform(
                positionMs = positionMs,
                moving = moving,
                color = if (preset == ShareCardPreset.PURE_POLAROID) Color(0xFF15803D) else ink.copy(alpha = 0.85f),
            )
        }
        Spacer(Modifier.height(14.dp))
        CardLyrics(session, ink, sung = moving && session.lyricsSynced, positionMs)
        Spacer(Modifier.height(16.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            MochyMark(ink, size = 12f)
            if (preset == ShareCardPreset.EDITORIAL_POSTER) {
                Text("LYRIC EDITION", style = cardText(9f, FontWeight.ExtraBold, ink.copy(alpha = 0.65f), 1.1f))
            }
        }
    }
}

@Composable
private fun VinylSpinCover(
    cover: ImageBitmap?,
    ink: Color,
    positionMs: () -> Long,
    moving: Boolean,
    modifier: Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                rotationZ = if (moving) (positionMs() % 12_000L) / 12_000f * 360f else 18f
            }
            .clip(CircleShape)
            .background(Color(0xFF0C0E10))
            .drawBehind {
                val r = size.minDimension * 0.5f
                val c = Offset(size.width * 0.5f, size.height * 0.5f)
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color.White.copy(alpha = 0.16f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.12f),
                            Color.Transparent,
                            Color.White.copy(alpha = 0.16f),
                        ),
                    ),
                    radius = r,
                    center = c,
                )
                for (ring in listOf(0.92f, 0.84f, 0.76f)) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.08f),
                        radius = r * ring,
                        center = c,
                        style = Stroke(width = 0.8.dp.toPx()),
                    )
                }
            }
            .padding(8.dp),
    ) {
        if (cover != null) {
            Image(
                cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Spacer(Modifier.fillMaxSize().clip(CircleShape).background(ink.copy(alpha = 0.2f)))
        }
        // Vinyl center spindle hole
        Spacer(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(Color(0xFF101315))
                .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
        )
    }
}

@Composable
private fun LiveShareWaveform(
    positionMs: () -> Long,
    moving: Boolean,
    color: Color,
) {
    Spacer(
        Modifier
            .width(26.dp)
            .height(14.dp)
            .drawBehind {
                val bars = 5
                val gap = 2.dp.toPx()
                val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(1.5f)
                val t = if (moving) positionMs() / 160f else 1.4f
                for (i in 0 until bars) {
                    val wave = 0.30f + 0.70f * abs(sin(t + i * 0.95f))
                    val bh = (size.height * wave).coerceAtLeast(3.dp.toPx())
                    val x = i * (barW + gap)
                    val y = (size.height - bh) * 0.5f
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, y),
                        size = Size(barW, bh),
                        cornerRadius = CornerRadius(barW * 0.5f),
                    )
                }
            },
    )
}

@Composable
private fun CardCover(cover: ImageBitmap?, ink: Color, corner: Dp, modifier: Modifier) {
    val shape = RoundedCornerShape(corner)
    if (cover != null) {
        Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.clip(shape))
    } else {
        Spacer(modifier.clip(shape).background(ink.copy(alpha = 0.15f)))
    }
}

// how far into its clip the share is, read while drawing so the line moves without recomposing the card
@Composable
private fun ClipProgress(session: SongShareSession, positionMs: () -> Long, ink: Color) {
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(3.dp)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(ink.copy(alpha = 0.22f), cornerRadius = radius)
                val done = ((positionMs() - session.windowStartMs).toFloat() / session.windowLengthMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
                if (done > 0f) drawRoundRect(ink, size = Size(size.width * done, size.height), cornerRadius = radius)
            },
    )
}

// the card's lines: in still mode shows the picked lines; in video/timeline mode follows ALL lines across the chosen duration (up to 60s) with 6 selectable animated lyric effects
@Composable
private fun CardLyrics(session: SongShareSession, ink: Color, sung: Boolean, positionMs: () -> Long) {
    val pick = session.pick
    val lines = session.lyrics.found.orEmpty()
    val start = session.windowStartMs + session.lyricsOffsetMs
    val end = session.windowEndMs + session.lyricsOffsetMs
    val useFullWindow = sung && (session.windowTouched || pick == null || session.windowLengthMs > 12_000L)

    val entriesWithNext = remember(pick?.range, lines, start, end, useFullWindow) {
        val allSung = lines.filter { it.text.isNotBlank() && !it.isBackground }
        if (!useFullWindow && pick != null) {
            pick.range?.mapNotNull { idx ->
                val entry = pick.entries.getOrNull(idx) ?: return@mapNotNull null
                entry to pick.entries.getOrNull(idx + 1)?.time
            }.orEmpty()
        } else {
            val windowEntries = if (sung) allLinesInWindow(allSung, start, end) else linesInWindow(lines, start, end)
            windowEntries.map { entry ->
                val fullIdx = allSung.indexOf(entry)
                entry to (if (fullIdx >= 0) allSung.getOrNull(fullIdx + 1)?.time else null)
            }
        }
    }
    val choice = session.readingChoice
    val readings = session.lineReadings
    val translations = session.lineTranslations
    val allShown = remember(entriesWithNext, choice, readings, translations) {
        entriesWithNext.map { (entry, nextMs) -> session.cardLine(entry) to nextMs }
    }
    if (allShown.isEmpty()) {
        Text(" ", style = stillText(StillTextSize, ink))
        return
    }

    // When the chosen duration contains many lines (e.g. 15s–60s), dynamically slide a 4-line viewport centered on the currently singing line
    val nowMs = if (sung) positionMs() + session.lyricsOffsetMs else start
    val activeGlobalIndex = if (sung && allShown.size > 1) {
        var idx = 0
        for (i in allShown.indices) {
            if (allShown[i].first.entry.time <= nowMs) idx = i else break
        }
        idx
    } else {
        0
    }
    val maxVisible = 4
    val sliceStart = if (sung && allShown.size > maxVisible) {
        (activeGlobalIndex - 1).coerceIn(0, allShown.size - maxVisible)
    } else {
        0
    }
    val sliceEnd = if (sung && allShown.size > maxVisible) {
        (sliceStart + maxVisible).coerceAtMost(allShown.size)
    } else {
        allShown.size
    }
    val shown = allShown.subList(sliceStart, sliceEnd)

    val size = rememberCardTextSize(shown.map { it.first })
    val look = session.lyricsLook
    val effect = session.lyricEffect
    val lyricsPosition = remember(session, positionMs) { { positionMs() + session.lyricsOffsetMs } }
    val karaoke = if (sung && effect == ShareLyricEffect.KARAOKE_GLOW) {
        val specs = remember(shown, end) {
            shown.map { (line, nextMs) ->
                ShareKaraokeLineSpec(line.entry.text.trim(), line.entry, nextMs ?: end)
            }
        }
        rememberShareKaraokeState(specs, lyricsPosition, look.motionStyle.risesWords)
    } else {
        null
    }
    val waitingInk = waitingInkOf(ink)
    val accentGlow = session.palette.firstOrNull() ?: Color(0xFF34D399)

    Column(verticalArrangement = Arrangement.spacedBy(CardLineGap)) {
        shown.forEachIndexed { localIdx, (line, nextMs) ->
            val globalIdx = sliceStart + localIdx
            key(line.entry.time, globalIdx) {
                val text = line.entry.text.trim()
                val lineStartMs = line.entry.time
                val lineEndMs = (nextMs ?: (lineStartMs + 3_500L)).coerceAtLeast(lineStartMs + 450L)
                val lineProgress = if (sung) {
                    ((nowMs - lineStartMs).toFloat() / (lineEndMs - lineStartMs).toFloat()).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val isActiveLine = !sung || globalIdx == activeGlobalIndex
                val isPastLine = sung && globalIdx < activeGlobalIndex
                val karaokeLine = karaoke?.lines?.getOrNull(localIdx)

                Column {
                    if (!sung) {
                        Text(text, style = stillText(size, ink))
                    } else if (effect == ShareLyricEffect.KARAOKE_GLOW && karaokeLine != null) {
                        val waiting = remember(text, waitingInk) {
                            AnnotatedString(text, spanStyle = androidx.compose.ui.text.SpanStyle(color = waitingInk))
                        }
                        val lit = remember(text, ink) {
                            AnnotatedString(text, spanStyle = androidx.compose.ui.text.SpanStyle(color = ink))
                        }
                        ShareKaraokeText(
                            line = karaokeLine,
                            waitingText = waiting,
                            litText = lit,
                            waitingColor = waitingInk,
                            style = stillText(size, ink),
                            baseTextSizeSp = size,
                            motionStyle = look.motionStyle,
                            highBloom = look.highBloom,
                        )
                    } else {
                        AnimatedShareLyricLine(
                            text = text,
                            size = size,
                            ink = ink,
                            waitingInk = waitingInk,
                            accentGlow = accentGlow,
                            effect = effect,
                            isActive = isActiveLine,
                            isPast = isPastLine,
                            lineProgress = lineProgress,
                            nowMs = nowMs,
                            lineIndex = globalIdx,
                        )
                    }
                    line.under.forEach { under ->
                        Text(
                            under,
                            style = underText(size, ink),
                            modifier = Modifier.graphicsLayer {
                                alpha = when {
                                    karaokeLine != null -> 0.6f + 0.4f * karaokeLine.activeZoom.floatValue
                                    isActiveLine -> 0.96f
                                    isPastLine -> 0.45f
                                    else -> 0.35f
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Deterministic frame-accurate lyric animation renderer for the 5 extra ShareLyricEffect styles
 * (Apple Slide, Beat Pop, Neon Pulse, Typewriter, Wave Cinema).
 * Driven purely by [nowMs] & [lineProgress] so live preview and offscreen MP4 export match 1:1.
 */
@Composable
private fun AnimatedShareLyricLine(
    text: String,
    size: Float,
    ink: Color,
    waitingInk: Color,
    accentGlow: Color,
    effect: ShareLyricEffect,
    isActive: Boolean,
    isPast: Boolean,
    lineProgress: Float,
    nowMs: Long,
    lineIndex: Int,
) {
    val baseStyle = stillText(size, ink)
    when (effect) {
        ShareLyricEffect.APPLE_SLIDE -> {
            val enter = (lineProgress * 4.5f).coerceIn(0f, 1f)
            val scale = if (isActive) 1.0f + 0.065f * enter else 0.96f
            val liftDp = if (isActive) -2.5f * enter else if (isPast) -1.5f else 2f
            val alpha = when {
                isActive -> 0.72f + 0.28f * enter
                isPast -> 0.46f
                else -> 0.34f
            }
            Text(
                text = text,
                style = baseStyle.copy(
                    color = ink,
                    shadow = if (isActive) Shadow(color = ink.copy(alpha = 0.28f), blurRadius = 10f) else null,
                ),
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    translationY = liftDp.dp.toPx()
                    this.alpha = alpha
                },
            )
        }

        ShareLyricEffect.BEAT_POP -> {
            // Damped elastic bounce right when each lyric line enters
            val t = lineProgress.coerceIn(0f, 1f)
            val bounce = if (isActive) (exp(-7.0 * t) * sin(18.0 * t)).toFloat() else 0f
            val scale = if (isActive) (1.05f + 0.12f * bounce).coerceIn(0.95f, 1.16f) else 0.94f
            Text(
                text = text,
                style = baseStyle.copy(
                    color = if (isActive) ink else waitingInk,
                    shadow = if (isActive) Shadow(color = accentGlow.copy(alpha = 0.55f), blurRadius = 14f) else null,
                ),
                modifier = Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    alpha = if (isActive) 1f else if (isPast) 0.48f else 0.32f
                },
            )
        }

        ShareLyricEffect.NEON_PULSE -> {
            val pulse = 0.65f + 0.35f * abs(sin(nowMs / 240f + lineIndex))
            Text(
                text = text,
                style = if (isActive) {
                    baseStyle.copy(
                        color = Color.White,
                        shadow = Shadow(
                            color = accentGlow.copy(alpha = (0.75f + 0.25f * pulse).coerceIn(0f, 1f)),
                            offset = Offset(0f, 0f),
                            blurRadius = 22f * pulse,
                        ),
                    )
                } else {
                    baseStyle.copy(color = waitingInk)
                },
                modifier = Modifier.graphicsLayer {
                    val s = if (isActive) 1.03f + 0.025f * pulse else 0.96f
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    alpha = if (isActive) 1f else 0.38f
                },
            )
        }

        ShareLyricEffect.TYPEWRITER -> {
            val shownText = when {
                isPast -> text
                isActive -> {
                    val chars = ((text.length * (lineProgress * 1.18f)).toInt()).coerceIn(1, text.length)
                    val cursor = if ((nowMs / 280L) % 2L == 0L && chars < text.length) "▌" else ""
                    text.take(chars) + cursor
                }
                else -> ""
            }
            if (shownText.isNotEmpty()) {
                Text(
                    text = shownText,
                    style = baseStyle.copy(
                        color = if (isActive) ink else ink.copy(alpha = 0.52f),
                        shadow = if (isActive) Shadow(color = accentGlow.copy(alpha = 0.35f), blurRadius = 10f) else null,
                    ),
                )
            } else {
                Text(
                    text = text,
                    style = baseStyle.copy(color = waitingInk.copy(alpha = 0.18f)),
                )
            }
        }

        ShareLyricEffect.WAVE_CINEMA -> {
            val phase = nowMs / 340f + lineIndex * 1.15f
            val waveY = if (isActive) sin(phase) * 3.2f else sin(phase) * 1.1f
            val driftX = if (isActive) (1f - (lineProgress * 4f).coerceIn(0f, 1f)) * 10f else 0f
            Text(
                text = text,
                style = baseStyle.copy(
                    color = if (isActive) ink else waitingInk,
                    shadow = if (isActive) Shadow(color = Color(0xFFFFE57F).copy(alpha = 0.45f), blurRadius = 16f) else null,
                ),
                modifier = Modifier.graphicsLayer {
                    translationY = waveY.dp.toPx()
                    translationX = driftX.dp.toPx()
                    val s = if (isActive) 1.04f else 0.95f
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    alpha = if (isActive) 1f else if (isPast) 0.44f else 0.30f
                },
            )
        }

        ShareLyricEffect.KARAOKE_GLOW -> {
            Text(text = text, style = baseStyle)
        }
    }
}

private fun allLinesInWindow(sung: List<LyricsEntry>, startMs: Long, endMs: Long): List<LyricsEntry> {
    if (sung.isEmpty()) return emptyList()
    val first = LyricsUtils.findCurrentLineIndex(sung, startMs).coerceIn(0, sung.lastIndex)
    val picked = sung.drop(first).takeWhile { it.time < endMs }
    return picked.ifEmpty { listOf(sung[first]) }
}

private fun stillText(size: Float, ink: Color) = cardText(size, FontWeight.Bold, ink, -0.7f).copy(lineHeight = (size * 25f / 19f).sp)

// a reading or a translation under a card line: smaller, softer and not bold, so the line stays what you read first
private fun underText(size: Float, ink: Color) =
    cardText(size * UnderShare, FontWeight.SemiBold, ink.copy(alpha = ink.alpha * UnderAlpha), -0.2f).copy(lineHeight = (size * UnderShare * 1.3f).sp)

private const val UnderShare = 0.6f
private const val UnderAlpha = 0.72f

// the usual size, or a step smaller at a time until the lines and what's under them fit the card's room
@Composable
private fun rememberCardTextSize(lines: List<ShareLine>): Float {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(lines, density) {
        val constraints = Constraints(maxWidth = with(density) { LyricsColumnWidth.roundToPx() })
        val room = with(density) { LyricsRoom.toPx() }
        val gapPx = with(density) { CardLineGap.toPx() }
        fun heightAt(size: Float) = lines.sumOf { line ->
            measurer.measure(line.entry.text.trim(), stillText(size, Color.White), constraints = constraints).size.height +
                line.under.sumOf { measurer.measure(it, underText(size, Color.White), constraints = constraints).size.height }
        } + gapPx * (lines.size - 1).coerceAtLeast(0)
        var size = StillTextSize
        while (size > SmallestStillText && heightAt(size) > room) size -= 1f
        size
    }
}

internal fun linesInWindow(lines: List<LyricsEntry>, startMs: Long, endMs: Long): List<LyricsEntry> {
    val sung = lines.filter { it.text.isNotBlank() && !it.isBackground }
    if (sung.isEmpty()) return emptyList()
    val first = LyricsUtils.findCurrentLineIndex(sung, startMs).coerceIn(0, sung.lastIndex)
    val picked = sung.drop(first).takeWhile { it.time < endMs }.take(StillLines)
    return picked.ifEmpty { listOf(sung[first]) }
}
