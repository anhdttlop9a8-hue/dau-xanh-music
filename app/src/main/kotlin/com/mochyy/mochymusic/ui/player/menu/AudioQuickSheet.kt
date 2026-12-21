package com.mochyy.mochymusic.ui.player.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.di.AudioLabEntryPoint
import com.mochyy.mochymusic.eq.EqPresets
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import dagger.hilt.android.EntryPointAccessors
import kotlin.math.abs

private val EmeraldAccent: Color get() = if (com.mochyy.mochymusic.ui.theme.LookTheme.systemIsDark) Color(0xFF36DA7C) else Color(0xFF129954)

private data class SoundProfileOption(
    val id: String,
    val title: String,
    val subtitle: String,
)

private val QuickSoundProfiles = listOf(
    SoundProfileOption("tiktok_hit", "TikTok Punch (Đang khóa chuẩn)", "Âm thanh nảy, bass lực, vocal nét, nén động chống rè — áp dụng tự động cho mọi bài hát"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioQuickSheet(
    onOpenFullEqualizer: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) {
        EntryPointAccessors.fromApplication(context.applicationContext, AudioLabEntryPoint::class.java).audioLabStore()
    }
    val eq by store.eq.collectAsState()
    val reverb by store.reverb.collectAsState()
    val playback by store.playback.collectAsState()

    val activeProfileId = "tiktok_hit"
    val isSlowedReverb = abs(playback.speed - 0.85f) < 0.02f && !playback.preservePitch && reverb.enabled
    val isSpedUp = abs(playback.speed - 1.22f) < 0.02f && !playback.preservePitch && !reverb.enabled
    val isNormalSpeed = playback.isNormal && !reverb.enabled

    MenuSheetSurface(onDismiss = onDismiss, halfDetent = 0.72f, fullDetent = 0.72f) { _ ->
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(top = sheetHandleRoom())
                .padding(horizontal = 22.dp)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Âm thanh chuẩn TikTok (Cố định)",
                fontFamily = InterFontFamily,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Chế độ xử lý âm thanh TikTok Punch đã được khóa tối ưu mặc định trên toàn ứng dụng",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk.copy(alpha = 0.68f),
            )

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Vibe tốc độ (Slowed / Sped Up)",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk.copy(alpha = 0.85f),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                VibeChip(
                    label = "Mặc định (1x)",
                    active = isNormalSpeed,
                    modifier = Modifier.weight(1f),
                    onClick = { store.resetSpeedAndReverb() },
                )
                VibeChip(
                    label = "Slowed + Vang",
                    active = isSlowedReverb,
                    modifier = Modifier.weight(1.25f),
                    onClick = { store.applySlowedReverb() },
                )
                VibeChip(
                    label = "Sped Up",
                    active = isSpedUp,
                    modifier = Modifier.weight(1f),
                    onClick = { store.applySpedUp() },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = "Chế độ xử lý âm thanh",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk.copy(alpha = 0.85f),
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickSoundProfiles.forEach { option ->
                    val selected = activeProfileId == option.id
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) EmeraldAccent.copy(alpha = 0.16f) else MenuRowSurface)
                            .border(
                                width = 1.dp,
                                color = if (selected) EmeraldAccent.copy(alpha = 0.85f) else com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = RemoteFocus,
                                onClick = { store.applyQuickSoundProfile(option.id) },
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    fontFamily = InterFontFamily,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) EmeraldAccent else com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = option.subtitle,
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk.copy(alpha = 0.62f),
                                )
                            }
                            if (selected) {
                                Text(
                                    text = "Đang bật",
                                    fontFamily = InterFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldAccent,
                                )
                            }
                        }
                    }
                }
            }

            // Locked mode: full custom EQ button intentionally removed so TikTok Punch stays fixed
        }
    }
}

@Composable
private fun VibeChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) EmeraldAccent else MenuRowSurface)
            .border(
                width = 1.dp,
                color = if (active) EmeraldAccent else com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk.copy(alpha = 0.1f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) (if (com.mochyy.mochymusic.ui.theme.LookTheme.systemIsDark) Color(0xFF0A140E) else com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk) else com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
            maxLines = 1,
        )
    }
}
