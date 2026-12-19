package com.mochyy.mochymusic.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.constants.LiquidGlassDispersionKey
import com.mochyy.mochymusic.constants.LiquidGlassFresnelKey
import com.mochyy.mochymusic.constants.LiquidGlassRefractKey
import com.mochyy.mochymusic.constants.VisualEffectChosenKey
import com.mochyy.mochymusic.constants.VisualEffectMode
import com.mochyy.mochymusic.constants.VisualEffectModeKey
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch

@Composable
fun VisualEffectPickerDialog(
    firstTimeTitle: Boolean = false,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = com.mochyy.mochymusic.ui.theme.rememberDauXanhPalette()
    val emerald = palette.accent
    val emeraldBright = palette.accentBright

    val (modeRaw, setModeRaw) = rememberPreference(VisualEffectModeKey, defaultValue = "")
    val (refract, setRefract) = rememberPreference(LiquidGlassRefractKey, defaultValue = 1.0f)
    val (dispersion, setDispersion) = rememberPreference(LiquidGlassDispersionKey, defaultValue = 1.15f)
    val (fresnel, setFresnel) = rememberPreference(LiquidGlassFresnelKey, defaultValue = 1.0f)

    val hwSupportsLiquid = androidx.compose.runtime.remember(context) {
        com.mochyy.mochymusic.utils.LowRamGuard.supportsLiquidGlass(context)
    }
    val hwSummary = androidx.compose.runtime.remember(context) {
        com.mochyy.mochymusic.utils.LowRamGuard.deviceHardwareSummary(context)
    }
    val isAuto = modeRaw.isBlank()
    val isLiquid = when (modeRaw) {
        VisualEffectMode.LIQUID_GLASS.name -> true
        VisualEffectMode.ORIGINAL.name -> false
        else -> hwSupportsLiquid
    }

    fun pickAndSaveRaw(rawValue: String, closeAfter: Boolean) {
        setModeRaw(rawValue)
        scope.launch {
            context.dataStore.edit {
                it[VisualEffectModeKey] = rawValue
                it[VisualEffectChosenKey] = true
            }
        }
        if (closeAfter) onDismiss()
    }

    Dialog(
        onDismissRequest = {
            if (!firstTimeTitle) onDismiss()
        },
        properties = DialogProperties(
            dismissOnBackPress = !firstTimeTitle,
            dismissOnClickOutside = !firstTimeTitle,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = palette.elevatedCardBg,
            shadowElevation = 24.dp,
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.linearGradient(
                    listOf(palette.titleText.copy(alpha = 0.25f), emerald.copy(alpha = 0.45f), palette.hairline),
                ),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = if (firstTimeTitle) "CHỌN PHONG CÁCH HIỆU ỨNG" else "TINH CHỈNH HIỆU ỨNG GIAO DIỆN",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = emeraldBright,
                    letterSpacing = 1.2.sp,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (firstTimeTitle) "Bạn muốn dùng hiệu ứng gốc hay Liquid Glass?" else "Hiệu ứng gốc / Liquid Glass (iOS 27)",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = palette.titleText,
                    lineHeight = 25.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Thiết bị: $hwSummary",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = emeraldBright,
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Option 0: Auto hardware-aware mode (recommended)
                EffectChoiceCard(
                    title = "Tự động theo phần cứng (Khuyên dùng)",
                    subtitle = if (hwSupportsLiquid) {
                        "Máy đủ mạnh — tự bật Liquid Glass iOS 27 (tán sắc 7 dải cầu vồng & cảm biến nghiêng)."
                    } else {
                        "Tự tắt Liquid Glass để chống giật lag, ưu tiên mượt 60-120 FPS."
                    },
                    selected = isAuto,
                    isLiquidPreview = hwSupportsLiquid,
                    refract = refract,
                    dispersion = dispersion,
                    fresnel = fresnel,
                    onClick = { pickAndSaveRaw("", closeAfter = false) },
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Option 1: Original Frosted
                EffectChoiceCard(
                    title = "Hiệu ứng gốc (Siêu mượt)",
                    subtitle = "Kính mờ tối giản thuần khiết, tiêu thụ GPU tối thiểu trên mọi máy.",
                    selected = !isAuto && !isLiquid,
                    isLiquidPreview = false,
                    refract = refract,
                    dispersion = dispersion,
                    fresnel = fresnel,
                    onClick = { pickAndSaveRaw(VisualEffectMode.ORIGINAL.name, closeAfter = false) },
                )
                Spacer(modifier = Modifier.height(10.dp))

                // Option 2: iOS Liquid Glass (AGSL optical Snell refraction + 7-band rainbow dispersion + Gyro Fresnel)
                EffectChoiceCard(
                    title = "Liquid Glass (iOS 27 — Luôn bật)",
                    subtitle = "Khúc xạ thấu kính Snell (IOR 1.52), tán sắc cầu vồng 7 dải quang phổ & phản chiếu nghiêng theo con quay hồi chuyển.",
                    selected = !isAuto && isLiquid,
                    isLiquidPreview = true,
                    refract = refract,
                    dispersion = dispersion,
                    fresnel = fresnel,
                    onClick = { pickAndSaveRaw(VisualEffectMode.LIQUID_GLASS.name, closeAfter = false) },
                )

                // Fine-tuning optical sliders when Liquid Glass is active
                if (isLiquid) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.cardBg)
                            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        OpticalSliderRow(
                            label = "Khúc xạ thấu kính (Snell IOR)",
                            value = refract,
                            range = 0.4f..1.8f,
                            valueText = "%.2fx".format(refract),
                            onChange = setRefract,
                        )
                        OpticalSliderRow(
                            label = "Tán sắc quang phổ (RGB)",
                            value = dispersion,
                            range = 0f..2.0f,
                            valueText = "%.2fx".format(dispersion),
                            onChange = setDispersion,
                        )
                        OpticalSliderRow(
                            label = "Phản chiếu viền (Fresnel)",
                            value = fresnel,
                            range = 0.3f..1.8f,
                            valueText = "%.2fx".format(fresnel),
                            onChange = setFresnel,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(emerald, emeraldBright),
                            ),
                        )
                        .clickable {
                            pickAndSaveRaw(modeRaw, closeAfter = true)
                        }
                        .padding(vertical = 13.dp),
                ) {
                    Text(
                        text = "Xong & Áp dụng",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.onAccent,
                    )
                }
            }
        }
    }
}

@Composable
private fun EffectChoiceCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    isLiquidPreview: Boolean,
    refract: Float,
    dispersion: Float,
    fresnel: Float,
    onClick: () -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.rememberDauXanhPalette()
    val emerald = palette.accent
    val bg by animateColorAsState(
        targetValue = if (selected) emerald.copy(alpha = if (palette.isDark) 0.16f else 0.12f) else palette.cardBg,
        animationSpec = tween(220),
        label = "effectCardBg",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) emerald else palette.hairline,
                shape = RoundedCornerShape(18.dp),
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        // Live mini glass swatch preview
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp, 40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (isLiquidPreview) {
                        Brush.linearGradient(listOf(Color(0xFF285842), Color(0xFF1C2C3C), Color(0xFF3E294A)))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFF1F2221), Color(0xFF171918)))
                    },
                ),
        ) {
            if (isLiquidPreview) {
                LiquidGlassFallbackOverlay(
                    refractStrength = refract,
                    dispersionStrength = dispersion,
                    fresnelStrength = fresnel,
                    cornerRadiusFraction = 0.5f,
                    modifier = Modifier.matchParentSize(),
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.size(18.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)))
                    }
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .matchParentSize()
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(20.dp)),
                ) {
                    Box(modifier = Modifier.size(18.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)))
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.titleText,
                )
                if (selected) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ĐANG CHỌN",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.onAccent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(emerald)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = palette.mutedText,
            )
        }
    }
}

@Composable
private fun OpticalSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit,
) {
    val palette = com.mochyy.mochymusic.ui.theme.rememberDauXanhPalette()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(text = label, fontSize = 11.5.sp, color = palette.bodyText)
            Text(text = valueText, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = palette.accent)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = palette.titleText,
                activeTrackColor = palette.accent,
                inactiveTrackColor = palette.hairline,
            ),
            modifier = Modifier.height(28.dp),
        )
    }
}
