package com.mochyy.mochymusic.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Unified physics-based motion curves and Light/Dark surface tokens for Dau xanh Music v2.3.0+.
 * All animations share consistent damping/stiffness so sheets, popups, lyrics, tabs, and IME
 * lifts feel like one cohesive iOS-grade system.
 */
object DauXanhMotion {
    /** Smooth Apple-style deceleration curve for chill lyrics and chrome fades */
    val ChillEase = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    /** Interactive liquid droplet tab stretch & snap */
    fun <T> liquidTabSpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = 380f,
    )

    /** Bottom sheets & floating cards entrance */
    fun <T> sheetSpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = 340f,
    )

    /** Dialogs & admin notices pop-in */
    fun <T> popupSpring() = spring<T>(
        dampingRatio = 0.70f,
        stiffness = 360f,
    )

    /** Quick tactile press/release feedback */
    fun <T> snappySpring() = spring<T>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = 520f,
    )

    fun <T> chillTween(durationMs: Int = 460) = tween<T>(
        durationMillis = durationMs,
        easing = ChillEase,
    )
}

@Immutable
data class DauXanhPalette(
    val isDark: Boolean,
    val pageBg: Color,
    val cardBg: Color,
    val elevatedCardBg: Color,
    val accent: Color,
    val accentBright: Color,
    val onAccent: Color,
    val titleText: Color,
    val bodyText: Color,
    val mutedText: Color,
    val hairline: Color,
    val danger: Color,
    val warning: Color,
    val glassBase: Color,
    val glassContentTint: Color,
)

@Composable
fun rememberDauXanhPalette(): DauXanhPalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) {
        DauXanhPalette(
            isDark = true,
            pageBg = Color(0xFF0A0F0C),
            cardBg = Color(0xFF141C17),
            elevatedCardBg = Color(0xF5111A15),
            accent = Color(0xFF36DA7C),
            accentBright = Color(0xFF8CFFC0),
            onAccent = Color(0xFF07160E),
            titleText = Color.White,
            bodyText = Color.White.copy(alpha = 0.88f),
            mutedText = Color.White.copy(alpha = 0.60f),
            hairline = Color.White.copy(alpha = 0.14f),
            danger = Color(0xFFFF6B6B),
            warning = Color(0xFFFFB74D),
            glassBase = Color(0xFF121514),
            glassContentTint = Color.White,
        )
    } else {
        DauXanhPalette(
            isDark = false,
            pageBg = Color(0xFFF3F6F4),
            cardBg = Color(0xFFFFFFFF),
            elevatedCardBg = Color(0xF5FFFFFF),
            accent = Color(0xFF129954),
            accentBright = Color(0xFF1DB968),
            onAccent = Color.White,
            titleText = Color(0xFF0E1612),
            bodyText = Color(0xFF1F2B25),
            mutedText = Color(0xFF56665E),
            hairline = Color.Black.copy(alpha = 0.10f),
            danger = Color(0xFFD93025),
            warning = Color(0xFFD97706),
            glassBase = Color(0xFFF5F8F6),
            glassContentTint = Color(0xFF101613),
        )
    }
}
