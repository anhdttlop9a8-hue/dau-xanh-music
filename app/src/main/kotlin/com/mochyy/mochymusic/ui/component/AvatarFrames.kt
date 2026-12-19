package com.mochyy.mochymusic.ui.component

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.rememberDauXanhPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 10 animated avatar frames scaling from Basic (Tier 1) up to VIP Supreme (Tier 10),
 * plus NONE (Tier 0). Pure GPU Canvas rendering so it stays 60–120fps on every screen.
 */
enum class AvatarFrameTier(
    val id: String,
    val title: String,
    val badge: String,
    val level: Int,
    val accentColor: Color,
) {
    NONE("none", "Mặc định", "CƠ BẢN", 0, Color(0xFF94A3B8)),
    EMERALD_PULSE("emerald_pulse", "Lục Bảo Nhịp Thở", "CẤP 1", 1, Color(0xFF10B981)),
    MINT_ORBIT("mint_orbit", "Quỹ Đạo Bạc Hà", "CẤP 2", 2, Color(0xFF2DD4BF)),
    CYBER_NEON("cyber_neon", "Neon Tương Lai", "HIẾM · 3", 3, Color(0xFF00F0FF)),
    SOLAR_FLARE("solar_flare", "Thái Dương Rực Cháy", "HIẾM · 4", 4, Color(0xFFFF8A00)),
    AURORA_PRISM("aurora_prism", "Cực Quang 7 Sắc", "SỬ THI · 5", 5, Color(0xFF7CF7D4)),
    SAKURA_BLOOM("sakura_bloom", "Anh Đào Bay", "SỬ THI · 6", 6, Color(0xFFFF7EB6)),
    PLASMA_VORTEX("plasma_vortex", "Xoáy Plasma Điện", "HUYỀN THOẠI · 7", 7, Color(0xFFA855F7)),
    CELESTIAL_GOLD("celestial_gold", "Hoàng Kim Thần Thoại", "HUYỀN THOẠI · 8", 8, Color(0xFFFACC15)),
    VOID_DRAGON("void_dragon", "Hắc Long Tinh Vân", "THẦN THOẠI · 9", 9, Color(0xFFFF3366)),
    VIP_SUPREME("vip_supreme", "Vương Miện VIP Tối Thượng", "VIP · 10", 10, Color(0xFFFFD700));

    companion object {
        fun fromId(raw: String?): AvatarFrameTier =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

/**
 * Renders a circular avatar wrapped in any of the 10 animated frames.
 * [size] is the outer visual diameter including the animated ring/aura.
 */
@Composable
fun FramedAvatar(
    photo: Any?,
    frameId: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    fallbackText: String? = null,
    placeholderBg: Color = Color(0xFF1E2924),
    placeholderTint: Color = Color(0xFF34D399),
    animate: Boolean = true,
) {
    val tier = remember(frameId) { AvatarFrameTier.fromId(frameId) }
    val phase = if (animate && tier != AvatarFrameTier.NONE) {
        val transition = rememberInfiniteTransition(label = "avatarFrame_${tier.id}")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = frameCycleMs(tier), easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "framePhase",
        )
        angle
    } else {
        42f
    }

    val ringInset = when {
        tier == AvatarFrameTier.NONE -> 0.dp
        tier.level >= 9 -> size * 0.13f
        tier.level >= 5 -> size * 0.105f
        else -> size * 0.085f
    }
    val innerSize = (size - ringInset * 2).coerceAtLeast(16.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        if (tier != AvatarFrameTier.NONE) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawAvatarFrameBackAura(tier, phase)
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(innerSize)
                .clip(CircleShape)
                .background(placeholderBg),
        ) {
            val validPhoto = when (photo) {
                is String -> photo.takeIf { it.isNotBlank() }
                else -> photo
            }
            if (validPhoto != null) {
                AsyncImage(
                    model = validPhoto,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (!fallbackText.isNullOrBlank()) {
                Text(
                    text = fallbackText.trim().take(1).uppercase(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (innerSize.value * 0.42f).sp,
                    color = placeholderTint,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.person),
                    contentDescription = null,
                    tint = placeholderTint,
                    modifier = Modifier.size(innerSize * 0.52f),
                )
            }
        }

        if (tier != AvatarFrameTier.NONE) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawAvatarFrameOverlay(tier, phase)
            }
        }
    }
}

private fun frameCycleMs(tier: AvatarFrameTier): Int = when (tier) {
    AvatarFrameTier.NONE -> 4000
    AvatarFrameTier.EMERALD_PULSE -> 3800
    AvatarFrameTier.MINT_ORBIT -> 3400
    AvatarFrameTier.CYBER_NEON -> 2600
    AvatarFrameTier.SOLAR_FLARE -> 3000
    AvatarFrameTier.AURORA_PRISM -> 3200
    AvatarFrameTier.SAKURA_BLOOM -> 4400
    AvatarFrameTier.PLASMA_VORTEX -> 2200
    AvatarFrameTier.CELESTIAL_GOLD -> 3600
    AvatarFrameTier.VOID_DRAGON -> 2800
    AvatarFrameTier.VIP_SUPREME -> 3000
}

private fun DrawScope.drawAvatarFrameBackAura(tier: AvatarFrameTier, phaseDeg: Float) {
    val c = Offset(size.width * 0.5f, size.height * 0.5f)
    val r = size.minDimension * 0.5f
    val rad = phaseDeg * (PI / 180.0)
    val pulse = (0.5f + 0.5f * sin(rad * 2.0)).toFloat()

    val glowColors = when (tier) {
        AvatarFrameTier.NONE -> return
        AvatarFrameTier.EMERALD_PULSE -> listOf(Color(0xFF10B981).copy(alpha = 0.25f + 0.18f * pulse), Color.Transparent)
        AvatarFrameTier.MINT_ORBIT -> listOf(Color(0xFF2DD4BF).copy(alpha = 0.26f), Color.Transparent)
        AvatarFrameTier.CYBER_NEON -> listOf(Color(0xFF00F0FF).copy(alpha = 0.34f), Color(0xFFFF00C8).copy(alpha = 0.14f), Color.Transparent)
        AvatarFrameTier.SOLAR_FLARE -> listOf(Color(0xFFFF9500).copy(alpha = 0.36f + 0.12f * pulse), Color(0xFFFF2D55).copy(alpha = 0.14f), Color.Transparent)
        AvatarFrameTier.AURORA_PRISM -> listOf(Color(0xFF60F7D0).copy(alpha = 0.34f), Color(0xFFA855F7).copy(alpha = 0.18f), Color.Transparent)
        AvatarFrameTier.SAKURA_BLOOM -> listOf(Color(0xFFFF9EC7).copy(alpha = 0.34f + 0.10f * pulse), Color.Transparent)
        AvatarFrameTier.PLASMA_VORTEX -> listOf(Color(0xFFA855F7).copy(alpha = 0.42f), Color(0xFF38BDF8).copy(alpha = 0.20f), Color.Transparent)
        AvatarFrameTier.CELESTIAL_GOLD -> listOf(Color(0xFFFFE169).copy(alpha = 0.42f + 0.14f * pulse), Color(0xFFF59E0B).copy(alpha = 0.18f), Color.Transparent)
        AvatarFrameTier.VOID_DRAGON -> listOf(Color(0xFFFF2E63).copy(alpha = 0.46f + 0.14f * pulse), Color(0xFF6D28D9).copy(alpha = 0.26f), Color.Transparent)
        AvatarFrameTier.VIP_SUPREME -> listOf(Color(0xFFFFE57F).copy(alpha = 0.55f + 0.15f * pulse), Color(0xFF7DF9FF).copy(alpha = 0.24f), Color.Transparent)
    }

    drawCircle(
        brush = Brush.radialGradient(colors = glowColors, center = c, radius = r),
        radius = r,
        center = c,
    )
}

private fun DrawScope.drawAvatarFrameOverlay(tier: AvatarFrameTier, phaseDeg: Float) {
    val c = Offset(size.width * 0.5f, size.height * 0.5f)
    val r = size.minDimension * 0.5f
    val rad = phaseDeg * (PI / 180.0)
    val pulse = (0.5f + 0.5f * sin(rad * 2.0)).toFloat()
    val strokeW = (r * 0.11f).coerceIn(2.dp.toPx(), 5.5.dp.toPx())
    val ringR = r - strokeW * 0.85f

    when (tier) {
        AvatarFrameTier.NONE -> Unit

        AvatarFrameTier.EMERALD_PULSE -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFF059669), Color(0xFF34D399), Color(0xFFA7F3D0), Color(0xFF059669)),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * (0.85f + 0.22f * pulse)),
                )
            }
        }

        AvatarFrameTier.MINT_ORBIT -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFF0D9488), Color(0xFF5EEAD4), Color(0xFF99F6E4), Color(0xFF14B8A6), Color(0xFF0D9488)),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 0.9f),
                )
            }
            for (k in 0 until 2) {
                val a = rad + k * PI
                val pt = Offset(c.x + (cos(a) * ringR).toFloat(), c.y + (sin(a) * ringR).toFloat())
                drawCircle(Color(0xFFCCFBF1).copy(alpha = 0.55f), radius = strokeW * 1.15f, center = pt)
                drawCircle(Color.White, radius = strokeW * 0.55f, center = pt)
            }
        }

        AvatarFrameTier.CYBER_NEON -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFF00F0FF), Color(0xFF3B82F6), Color(0xFFFF00C8), Color(0xFF00F0FF)),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW),
                )
            }
            rotate(-phaseDeg * 1.5f, pivot = c) {
                drawArc(
                    color = Color.White.copy(alpha = 0.85f),
                    startAngle = 0f,
                    sweepAngle = 55f,
                    useCenter = false,
                    topLeft = Offset(c.x - ringR, c.y - ringR),
                    size = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f),
                    style = Stroke(width = strokeW * 0.45f, cap = StrokeCap.Round),
                )
                drawArc(
                    color = Color(0xFF00F0FF),
                    startAngle = 180f,
                    sweepAngle = 55f,
                    useCenter = false,
                    topLeft = Offset(c.x - ringR, c.y - ringR),
                    size = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f),
                    style = Stroke(width = strokeW * 0.45f, cap = StrokeCap.Round),
                )
            }
        }

        AvatarFrameTier.SOLAR_FLARE -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFEA00), Color(0xFFFF5E00), Color(0xFFFF3B30)),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 1.05f),
                )
            }
            for (k in 0 until 5) {
                val a = rad * 1.2 + k * (2.0 * PI / 5.0)
                val emberR = ringR + (strokeW * 0.35f) * sin(rad * 3.0 + k).toFloat()
                val pt = Offset(c.x + (cos(a) * emberR).toFloat(), c.y + (sin(a) * emberR).toFloat())
                drawCircle(Color(0xFFFFD60A).copy(alpha = 0.78f), radius = strokeW * 0.55f, center = pt)
                drawCircle(Color.White, radius = strokeW * 0.25f, center = pt)
            }
        }

        AvatarFrameTier.AURORA_PRISM -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color(0xFF7DF9FF),
                            Color(0xFF6EF0B4),
                            Color(0xFFFDFD96),
                            Color(0xFFFF87C2),
                            Color(0xFFA78BFA),
                            Color(0xFF7DF9FF),
                        ),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 1.1f),
                )
            }
            rotate(-phaseDeg * 0.75f, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color.White.copy(alpha = 0.85f), Color.Transparent, Color.White.copy(alpha = 0.6f), Color.Transparent),
                        center = c,
                    ),
                    radius = ringR - strokeW * 0.45f,
                    center = c,
                    style = Stroke(width = strokeW * 0.35f),
                )
            }
        }

        AvatarFrameTier.SAKURA_BLOOM -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFFF9EC7), Color(0xFFFFE4F0), Color(0xFFF472B6), Color(0xFFFFC1DC), Color(0xFFFF9EC7)),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW),
                )
            }
            for (k in 0 until 4) {
                val a = rad + k * (PI / 2.0)
                val pt = Offset(c.x + (cos(a) * ringR).toFloat(), c.y + (sin(a) * ringR).toFloat())
                drawFourPointStar(pt, outer = strokeW * 1.35f, inner = strokeW * 0.5f, color = Color(0xFFFFD6EA))
                drawCircle(Color.White, radius = strokeW * 0.3f, center = pt)
            }
        }

        AvatarFrameTier.PLASMA_VORTEX -> {
            rotate(phaseDeg * 1.2f, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFF7C3AED), Color(0xFF38BDF8), Color(0xFFE879F9), Color(0xFF2563EB), Color(0xFF7C3AED)),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 1.15f),
                )
            }
            rotate(-phaseDeg * 2f, pivot = c) {
                for (arcIdx in 0 until 3) {
                    drawArc(
                        color = if (arcIdx % 2 == 0) Color(0xFF7DF9FF) else Color(0xFFF0ABFC),
                        startAngle = arcIdx * 120f,
                        sweepAngle = 46f,
                        useCenter = false,
                        topLeft = Offset(c.x - ringR, c.y - ringR),
                        size = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f),
                        style = Stroke(width = strokeW * 0.52f, cap = StrokeCap.Round),
                    )
                }
            }
            for (k in 0 until 3) {
                val a = -rad * 1.4 + k * (2.0 * PI / 3.0)
                val pt = Offset(c.x + (cos(a) * ringR).toFloat(), c.y + (sin(a) * ringR).toFloat())
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.65f), radius = strokeW * 1.1f, center = pt)
                drawCircle(Color.White, radius = strokeW * 0.45f, center = pt)
            }
        }

        AvatarFrameTier.CELESTIAL_GOLD -> {
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color(0xFFB45309),
                            Color(0xFFFDE047),
                            Color(0xFFFFFFFF),
                            Color(0xFFF59E0B),
                            Color(0xFFFEF08A),
                            Color(0xFFB45309),
                        ),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 1.2f),
                )
            }
            drawCircle(
                color = Color(0xFFFFFBEB).copy(alpha = 0.55f + 0.35f * pulse),
                radius = ringR - strokeW * 0.6f,
                center = c,
                style = Stroke(width = strokeW * 0.28f),
            )
            for (k in 0 until 4) {
                val a = rad + k * (PI / 2.0)
                val pt = Offset(c.x + (cos(a) * ringR).toFloat(), c.y + (sin(a) * ringR).toFloat())
                drawFourPointStar(pt, outer = strokeW * (1.5f + 0.3f * pulse), inner = strokeW * 0.42f, color = Color(0xFFFFF59D))
                drawCircle(Color.White, radius = strokeW * 0.35f, center = pt)
            }
        }

        AvatarFrameTier.VOID_DRAGON -> {
            // Dual counter-rotating crimson-violet-gold rings + 6 orbiting nebula pearls
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color(0xFF4C1D95),
                            Color(0xFFFF2E63),
                            Color(0xFFFFD700),
                            Color(0xFF9333EA),
                            Color(0xFFFF2E63),
                            Color(0xFF4C1D95),
                        ),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 1.28f),
                )
            }
            rotate(-phaseDeg * 1.6f, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFFFD700), Color.Transparent, Color(0xFFFF3366), Color.Transparent, Color(0xFFFFD700)),
                        center = c,
                    ),
                    radius = ringR - strokeW * 0.65f,
                    center = c,
                    style = Stroke(width = strokeW * 0.42f),
                )
            }
            for (k in 0 until 6) {
                val a = rad * 1.3 + k * (2.0 * PI / 6.0)
                val pt = Offset(c.x + (cos(a) * ringR).toFloat(), c.y + (sin(a) * ringR).toFloat())
                val pearlColor = if (k % 2 == 0) Color(0xFFFFD700) else Color(0xFFFF3366)
                drawCircle(pearlColor.copy(alpha = 0.65f), radius = strokeW * 0.95f, center = pt)
                drawFourPointStar(pt, outer = strokeW * 1.15f, inner = strokeW * 0.32f, color = Color.White)
            }
        }

        AvatarFrameTier.VIP_SUPREME -> {
            // Tier 10 Ultimate VIP: dual diamond-prism rainbow rings + 8 sparkling gems + golden floating crown at top!
            rotate(phaseDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(
                            Color(0xFFFFD700),
                            Color(0xFFFFFFFF),
                            Color(0xFF7DF9FF),
                            Color(0xFFE879F9),
                            Color(0xFFFF6B9D),
                            Color(0xFFFFE57F),
                            Color(0xFFFFD700),
                        ),
                        center = c,
                    ),
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW * 1.35f),
                )
            }
            rotate(-phaseDeg * 1.5f, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        listOf(Color(0xFFFFF59D), Color.Transparent, Color(0xFF7DF9FF), Color.Transparent, Color(0xFFFFF59D)),
                        center = c,
                    ),
                    radius = ringR - strokeW * 0.72f,
                    center = c,
                    style = Stroke(width = strokeW * 0.45f),
                )
            }
            for (k in 0 until 8) {
                val a = rad + k * (2.0 * PI / 8.0)
                val sparkleScale = 0.85f + 0.45f * sin(rad * 3.0 + k * 1.2).toFloat()
                val pt = Offset(c.x + (cos(a) * ringR).toFloat(), c.y + (sin(a) * ringR).toFloat())
                drawFourPointStar(
                    center = pt,
                    outer = strokeW * 1.25f * sparkleScale,
                    inner = strokeW * 0.35f * sparkleScale,
                    color = if (k % 2 == 0) Color(0xFFFFF59D) else Color(0xFFE0F2FE),
                )
            }
            // Floating Royal Crown perched cleanly at 12 o'clock
            val crownW = r * 0.56f
            val crownH = r * 0.28f
            val crownBottomY = (c.y - ringR + strokeW * 0.45f).coerceAtLeast(crownH + 1f)
            val crownPath = Path().apply {
                moveTo(c.x - crownW * 0.44f, crownBottomY)
                lineTo(c.x - crownW * 0.52f, crownBottomY - crownH * 0.78f)
                lineTo(c.x - crownW * 0.20f, crownBottomY - crownH * 0.34f)
                lineTo(c.x, crownBottomY - crownH)
                lineTo(c.x + crownW * 0.20f, crownBottomY - crownH * 0.34f)
                lineTo(c.x + crownW * 0.52f, crownBottomY - crownH * 0.78f)
                lineTo(c.x + crownW * 0.44f, crownBottomY)
                close()
            }
            drawPath(
                path = crownPath,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFFFFDE7), Color(0xFFFFD700), Color(0xFFD97706)),
                    startY = crownBottomY - crownH,
                    endY = crownBottomY,
                ),
            )
            drawPath(
                path = crownPath,
                color = Color.White.copy(alpha = 0.7f),
                style = Stroke(width = (strokeW * 0.22f).coerceAtLeast(1f)),
            )
            drawCircle(
                color = Color(0xFF7DF9FF),
                radius = (crownH * 0.16f).coerceAtLeast(1.8f),
                center = Offset(c.x, crownBottomY - crownH * 0.35f),
            )
        }
    }
}

private fun DrawScope.drawFourPointStar(center: Offset, outer: Float, inner: Float, color: Color) {
    val path = Path().apply {
        for (i in 0 until 8) {
            val rad = if (i % 2 == 0) outer else inner
            val angle = i * (PI / 4.0) - PI / 2.0
            val x = center.x + (cos(angle) * rad).toFloat()
            val y = center.y + (sin(angle) * rad).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    drawPath(path, color = color)
}

/**
 * Copies a picked gallery image Uri into app-internal storage so it remains valid across reboots.
 */
suspend fun persistPickedAvatar(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.filesDir, "profile_avatars").apply { mkdirs() }
        val out = File(dir, "avatar_${System.currentTimeMillis()}.jpg")
        dir.listFiles()?.filter { it.name != out.name }?.forEach { it.delete() }
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        } ?: return@withContext null
        out.absolutePath
    }.getOrNull()
}

/**
 * Full Light/Dark-reactive Profile & Animated Frame Editor dialog.
 * Lets users edit display name, pick custom avatar photo, and choose among all 10 animated frames (Basic -> VIP).
 */
@Composable
fun ProfileEditDialog(
    initialName: String,
    initialPhoto: String,
    initialFrameId: String,
    googleAvatarFallback: String = "",
    onSave: suspend (newName: String, newPhotoPath: String, newFrameId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = rememberDauXanhPalette()
    val scope = rememberCoroutineScope()

    var displayName by remember(initialName) { mutableStateOf(initialName) }
    var photoPath by remember(initialPhoto) { mutableStateOf(initialPhoto) }
    var selectedFrame by remember(initialFrameId) { mutableStateOf(AvatarFrameTier.fromId(initialFrameId)) }
    var saving by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val savedPath = persistPickedAvatar(context, uri)
                if (savedPath != null) photoPath = savedPath
            }
        }
    }

    val previewPhoto: Any? = photoPath.takeIf { it.isNotBlank() }?.let {
        if (it.contains("://")) it else "file://$it"
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = palette.titleText,
        unfocusedTextColor = palette.titleText,
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.hairline,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = palette.mutedText,
    )

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 680.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.cardBg)
                .border(1.dp, palette.hairline, RoundedCornerShape(24.dp))
                .padding(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Chỉnh sửa Hồ sơ & Khung VIP",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    color = palette.titleText,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "Đóng",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = palette.mutedText,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(enabled = !saving, onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Live Avatar + Selected Frame Preview
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.pageBg)
                        .border(1.dp, selectedFrame.accentColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(vertical = 18.dp, horizontal = 14.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        FramedAvatar(
                            photo = previewPhoto,
                            frameId = selectedFrame.id,
                            size = 104.dp,
                            fallbackText = displayName.ifBlank { "Đ" },
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = displayName.ifBlank { "Người nghe Đậu xanh" },
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = palette.titleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${selectedFrame.badge} · ${selectedFrame.title}",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = selectedFrame.accentColor,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(selectedFrame.accentColor.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(palette.accent)
                                    .clickable {
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = "Đổi ảnh đại diện",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = palette.onAccent,
                                )
                            }
                            if (googleAvatarFallback.isNotBlank() && photoPath != googleAvatarFallback) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(palette.cardBg)
                                        .border(1.dp, palette.hairline, CircleShape)
                                        .clickable { photoPath = googleAvatarFallback }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = "Dùng ảnh Google",
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = palette.titleText,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { if (it.length <= 32) displayName = it },
                    label = { Text("Tên hiển thị") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(16.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Chọn Khung Động Avatar (Cơ bản → VIP)",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = palette.titleText,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "10 khung động",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = palette.accent,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // 2-column grid of all frames (NONE + 10 animated tiers)
                val allFrames = AvatarFrameTier.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    allFrames.chunked(2).forEach { pair ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            pair.forEach { tier ->
                                val picked = tier == selectedFrame
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (picked) tier.accentColor.copy(alpha = 0.14f) else palette.pageBg)
                                        .border(
                                            width = if (picked) 1.5.dp else 1.dp,
                                            color = if (picked) tier.accentColor else palette.hairline,
                                            shape = RoundedCornerShape(16.dp),
                                        )
                                        .clickable { selectedFrame = tier }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                ) {
                                    FramedAvatar(
                                        photo = previewPhoto,
                                        frameId = tier.id,
                                        size = 56.dp,
                                        fallbackText = displayName.ifBlank { "Đ" },
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = tier.badge,
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 9.sp,
                                        color = tier.accentColor,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = tier.title,
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        color = palette.titleText,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(14.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent)
                    .clickable(enabled = !saving) {
                        saving = true
                        scope.launch {
                            runCatching {
                                onSave(displayName.trim(), photoPath, selectedFrame.id)
                            }
                            saving = false
                            onDismiss()
                        }
                    }
                    .padding(vertical = 13.dp),
            ) {
                Text(
                    text = if (saving) "Đang lưu hồ sơ..." else "Lưu hồ sơ & Áp dụng khung",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = palette.onAccent,
                )
            }
        }
    }
}
