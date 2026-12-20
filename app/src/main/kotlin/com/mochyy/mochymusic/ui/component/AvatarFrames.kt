package com.mochyy.mochymusic.ui.component

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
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
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * 10 illustrated avatar frames (remixed open-source artwork in `res/drawable-nodpi/frame_*.webp`,
 * see `CREDITS_FRAMES.md`), gated progressively by total listening hours (0h -> 500h).
 */
enum class AvatarFrameTier(
    val id: String,
    val title: String,
    val badge: String,
    val level: Int,
    val requiredHours: Int,
    val accentColor: Color,
    @param:DrawableRes val drawableRes: Int?,
) {
    NONE("none", "Mặc định", "CƠ BẢN", 0, 0, Color(0xFF94A3B8), null),
    EMERALD_PULSE("emerald_pulse", "Lục Bảo Nhịp Thở", "CẤP 1", 1, 1, Color(0xFF10B981), R.drawable.frame_01_emerald_pulse),
    MINT_ORBIT("mint_orbit", "Quỹ Đạo Bạc Hà", "CẤP 2", 2, 5, Color(0xFF2DD4BF), R.drawable.frame_02_mint_orbit),
    CYBER_NEON("cyber_neon", "Neon Tương Lai", "HIẾM · 3", 3, 15, Color(0xFF00F0FF), R.drawable.frame_03_cyber_neon),
    SOLAR_FLARE("solar_flare", "Thái Dương Rực Cháy", "HIẾM · 4", 4, 30, Color(0xFFFF8A00), R.drawable.frame_04_solar_flare),
    AURORA_PRISM("aurora_prism", "Cực Quang 7 Sắc", "SỬ THI · 5", 5, 60, Color(0xFF7CF7D4), R.drawable.frame_05_aurora_prism),
    SAKURA_BLOOM("sakura_bloom", "Anh Đào Bay", "SỬ THI · 6", 6, 100, Color(0xFFFF7EB6), R.drawable.frame_06_sakura_bloom),
    PLASMA_VORTEX("plasma_vortex", "Xoáy Plasma Điện", "HUYỀN THOẠI · 7", 7, 160, Color(0xFFA855F7), R.drawable.frame_07_plasma_vortex),
    CELESTIAL_GOLD("celestial_gold", "Hoàng Kim Thần Thoại", "HUYỀN THOẠI · 8", 8, 250, Color(0xFFFACC15), R.drawable.frame_08_celestial_gold),
    VOID_DRAGON("void_dragon", "Hắc Long Tinh Vân", "THẦN THOẠI · 9", 9, 360, Color(0xFFFF3366), R.drawable.frame_09_void_dragon),
    VIP_SUPREME("vip_supreme", "Vương Miện VIP Tối Thượng", "VIP · 10", 10, 500, Color(0xFFFFD700), R.drawable.frame_10_vip_supreme);

    fun isUnlocked(listenHours: Double, isAdmin: Boolean): Boolean =
        isAdmin || requiredHours <= 0 || listenHours + 1e-6 >= requiredHours

    companion object {
        fun fromId(raw: String?): AvatarFrameTier =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

private fun frameCycleMs(tier: AvatarFrameTier): Int = when (tier.level) {
    0 -> 4000
    1 -> 3800
    2 -> 3400
    3 -> 2600
    4 -> 2900
    5 -> 3200
    6 -> 4200
    7 -> 2300
    8 -> 3500
    9 -> 2800
    else -> 3000
}

/**
 * Renders a circular avatar inside its remixed illustrated WebP frame (`innerSize = 0.75 * size`,
 * matching the exact transparent cutout baked into `frame_01..frame_10.webp`).
 * Motion runs exclusively on GPU `graphicsLayer` + lightweight outer glow sweep.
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
    val hasAsset = tier.drawableRes != null
    val phase = if (animate && hasAsset) {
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
        0f
    }

    val pulse = 0.5f + 0.5f * sin(phase * (PI.toFloat() / 180f))
    val innerSize = if (hasAsset) (size * 0.75f).coerceAtLeast(16.dp) else size

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        if (hasAsset) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = this.size.minDimension * 0.5f
                val auraAlpha = (0.14f + 0.14f * pulse) + tier.level * 0.012f
                drawCircle(
                    brush = Brush.radialGradient(
                        0.55f to tier.accentColor.copy(alpha = auraAlpha.coerceAtMost(0.42f)),
                        1.0f to Color.Transparent,
                    ),
                    radius = r,
                )
                if (tier.level >= 3) {
                    val ringStroke = (1.1.dp.toPx() + tier.level * 0.12.dp.toPx()).coerceAtMost(2.5.dp.toPx())
                    val ringR = r * 0.80f
                    rotate(degrees = phase) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                0.00f to Color.Transparent,
                                0.18f to tier.accentColor.copy(alpha = 0.55f),
                                0.30f to Color.White.copy(alpha = if (tier.level >= 8) 0.78f else 0.52f),
                                0.42f to Color.Transparent,
                                1.00f to Color.Transparent,
                            ),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(center.x - ringR, center.y - ringR),
                            size = androidx.compose.ui.geometry.Size(ringR * 2f, ringR * 2f),
                            style = Stroke(width = ringStroke, cap = StrokeCap.Round),
                        )
                    }
                }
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

        if (tier.drawableRes != null) {
            Image(
                painter = painterResource(tier.drawableRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val breathe = if (animate) 1f + (pulse - 0.5f) * (0.016f + tier.level * 0.002f) else 1f
                        scaleX = breathe
                        scaleY = breathe
                    },
            )
        }
    }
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

private fun formatListenHours(hours: Double): String = when {
    hours >= 100.0 -> "${hours.toInt()} giờ"
    hours >= 10.0 -> String.format(Locale.US, "%.1f giờ", hours)
    else -> String.format(Locale.US, "%.1f giờ", hours)
}

/**
 * Light/Dark-reactive Profile & Listening-Hour Frame Editor dialog.
 * Frames unlock automatically as [totalListenMs] crosses each tier threshold (Admin unlocks all).
 */
@Composable
fun ProfileEditDialog(
    initialName: String,
    initialPhoto: String,
    initialFrameId: String,
    googleAvatarFallback: String = "",
    totalListenMs: Long = 0L,
    isAdmin: Boolean = false,
    onSave: suspend (newName: String, newPhotoPath: String, newFrameId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = rememberDauXanhPalette()
    val scope = rememberCoroutineScope()

    val listenHours = remember(totalListenMs) { (totalListenMs.coerceAtLeast(0L) / 3_600_000.0) }
    val initialTier = remember(initialFrameId, listenHours, isAdmin) {
        AvatarFrameTier.fromId(initialFrameId).takeIf { it.isUnlocked(listenHours, isAdmin) } ?: AvatarFrameTier.NONE
    }

    var displayName by remember(initialName) { mutableStateOf(initialName) }
    var photoPath by remember(initialPhoto) { mutableStateOf(initialPhoto) }
    var selectedFrame by remember(initialTier) { mutableStateOf(initialTier) }
    var saving by remember { mutableStateOf(false) }

    val selectedUnlocked = selectedFrame.isUnlocked(listenHours, isAdmin)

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

    val unlockedCount = remember(listenHours, isAdmin) {
        AvatarFrameTier.entries.count { it.level > 0 && it.isUnlocked(listenHours, isAdmin) }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 700.dp)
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

            Spacer(Modifier.height(10.dp))

            // Listening Hours Progress Banner
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.pageBg)
                    .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.history),
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Đã nghe: ${formatListenHours(listenHours)}",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = palette.titleText,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (isAdmin) "ADMIN · Mở 10/10" else "Mở khóa $unlockedCount/10",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    color = palette.accent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }

            Spacer(Modifier.height(12.dp))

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
                            size = 112.dp,
                            fallbackText = displayName.ifBlank { "Đ" },
                            modifier = Modifier.alpha(if (selectedUnlocked) 1f else 0.72f),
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
                        val reqLabel = when {
                            selectedUnlocked && selectedFrame.requiredHours > 0 -> " · Đã mở khóa"
                            !selectedUnlocked -> " · Cần ${selectedFrame.requiredHours}h nghe nhạc"
                            else -> ""
                        }
                        Text(
                            text = "${selectedFrame.badge} · ${selectedFrame.title}$reqLabel",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (selectedUnlocked) selectedFrame.accentColor else palette.mutedText,
                            textAlign = TextAlign.Center,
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
                        text = "Khung Avatar theo giờ nghe (0h → 500h)",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = palette.titleText,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(10.dp))

                val allFrames = AvatarFrameTier.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    allFrames.chunked(2).forEach { pair ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            pair.forEach { tier ->
                                val picked = tier == selectedFrame
                                val unlocked = tier.isUnlocked(listenHours, isAdmin)
                                val ratio = if (tier.requiredHours <= 0) 1f else (listenHours / tier.requiredHours).toFloat().coerceIn(0f, 1f)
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
                                    Box(contentAlignment = Alignment.TopEnd) {
                                        FramedAvatar(
                                            photo = previewPhoto,
                                            frameId = tier.id,
                                            size = 62.dp,
                                            fallbackText = displayName.ifBlank { "Đ" },
                                            animate = picked,
                                            modifier = Modifier.alpha(if (unlocked) 1f else 0.45f),
                                        )
                                        if (!unlocked) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(palette.cardBg)
                                                    .border(1.dp, palette.hairline, CircleShape)
                                                    .padding(4.dp),
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.lock),
                                                    contentDescription = "Chưa mở khóa",
                                                    tint = palette.mutedText,
                                                    modifier = Modifier.size(11.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = tier.badge,
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 9.sp,
                                        color = if (unlocked) tier.accentColor else palette.mutedText,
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
                                    Spacer(Modifier.height(4.dp))
                                    if (tier.requiredHours > 0 && !unlocked) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(0.84f)
                                                .height(4.dp)
                                                .clip(CircleShape)
                                                .background(palette.hairline),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(ratio)
                                                    .fillMaxHeight()
                                                    .clip(CircleShape)
                                                    .background(tier.accentColor),
                                            )
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "Cần ${tier.requiredHours}h",
                                            fontFamily = InterFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp,
                                            color = palette.mutedText,
                                        )
                                    } else {
                                        Text(
                                            text = if (tier.requiredHours == 0) "Mở sẵn" else "Mốc ${tier.requiredHours}h · OK",
                                            fontFamily = InterFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 10.sp,
                                            color = palette.accent,
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(14.dp))

            val canSave = !saving && selectedUnlocked
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (canSave) palette.accent else palette.hairline)
                    .clickable(enabled = canSave) {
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
                    text = when {
                        saving -> "Đang lưu hồ sơ..."
                        !selectedUnlocked -> "Nghe đủ ${selectedFrame.requiredHours} giờ để áp dụng khung này"
                        else -> "Lưu hồ sơ & Áp dụng khung"
                    },
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = if (canSave) palette.onAccent else palette.mutedText,
                )
            }
        }
    }
}
