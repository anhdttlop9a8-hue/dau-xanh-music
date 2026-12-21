package com.mochyy.mochymusic.ui.screens.setup.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.EssentialList
import com.mochyy.mochymusic.modules.EssentialPack
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

private val Emerald: Color get() = if (com.mochyy.mochymusic.ui.theme.LookTheme.systemIsDark) Color(0xFF36DA7C) else Color(0xFF129954)

@Composable
internal fun QuickProfileAndPerformancePage(
    username: String,
    onUsernameChange: (String) -> Unit,
    disableBlur: Boolean,
    onDisableBlurChange: (Boolean) -> Unit,
    onReturningBackup: () -> Unit,
    onContinue: () -> Unit,
) {
    OnboardingPage(
        badge = { PageBadge(painterResource(R.drawable.person)) },
        title = "Thiết lập nhanh (1/2)",
        subtitle = "Đặt tên hiển thị và chọn kiểu giao diện phù hợp với máy của bạn.",
        footer = {
            OnbButton(
                text = "Tiếp tục",
                onClick = {
                    if (username.isBlank()) onUsernameChange("Người nghe Đậu xanh")
                    onContinue()
                },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Đã có dữ liệu cũ? Khôi phục từ bản sao lưu",
                color = Emerald,
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable(onClick = onReturningBackup)
                    .padding(vertical = 8.dp),
            )
        },
    ) {
        Text(
            text = "Tên của bạn",
            color = Onb.Subtitle,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Onb.Field)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (username.isEmpty()) {
                Text(
                    text = "Ví dụ: Tuấn Anh",
                    color = Onb.Muted,
                    fontFamily = InterFontFamily,
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = username,
                onValueChange = onUsernameChange,
                singleLine = true,
                cursorBrush = SolidColor(Emerald),
                textStyle = TextStyle(
                    color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
                    fontFamily = InterFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "Chế độ đồ họa",
            color = Onb.Subtitle,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            PerformanceChoiceCard(
                title = "Mượt tối đa",
                desc = "Tắt làm mờ kính, nhẹ pin và không giật trên mọi máy",
                selected = disableBlur,
                modifier = Modifier.weight(1f),
                onClick = { onDisableBlurChange(true) },
            )
            PerformanceChoiceCard(
                title = "Đẹp lung linh",
                desc = "Hiệu ứng kính mờ, hợp máy cấu hình tầm trung / cao",
                selected = !disableBlur,
                modifier = Modifier.weight(1f),
                onClick = { onDisableBlurChange(false) },
            )
        }
    }
}

@Composable
private fun PerformanceChoiceCard(
    title: String,
    desc: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) Emerald.copy(alpha = 0.16f) else Onb.Card)
            .border(1.2.dp, if (selected) Emerald else Color.Transparent, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(
            text = title,
            color = if (selected) Emerald else com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
            fontFamily = InterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = desc,
            color = Onb.Subtitle,
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
internal fun QuickSmartSetupPage(
    autoTranslate: Boolean,
    onAutoTranslateChange: (Boolean) -> Unit,
    essentialList: EssentialList?,
    hasInstalledPack: Boolean,
    installingId: String?,
    installedId: String?,
    onInstallPack: (EssentialPack) -> Unit,
    onFinish: () -> Unit,
) {
    val packs = (essentialList as? EssentialList.Found)?.packs.orEmpty()
    OnboardingPage(
        badge = { PageBadge(painterResource(R.drawable.sparks)) },
        title = "Sẵn sàng nghe nhạc (2/2)",
        subtitle = "Kích hoạt các tính năng thông minh và kho nhạc mặc định chỉ với 1 chạm.",
        footer = {
            OnbButton(
                text = "Vào Đậu xanh ngay",
                onClick = onFinish,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Onb.Card)
                    .clickable { onAutoTranslateChange(!autoTranslate) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tự động dịch lời sang Tiếng Việt",
                        color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Nhạc Anh, Trung, Hàn, Nhật tự hiện nghĩa Việt dễ hiểu",
                        color = Onb.Subtitle,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.width(10.dp))
                AppSwitch(checked = autoTranslate, onCheckedChange = onAutoTranslateChange)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Onb.Card)
                    .padding(16.dp),
            ) {
                Text(
                    text = "Kho nguồn nhạc mặc định",
                    color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk,
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        hasInstalledPack || installedId != null -> "Đã sẵn sàng! Bạn đã có nguồn phát nhạc tốc độ cao."
                        essentialList == null -> "Đang tải danh sách nguồn nhạc..."
                        packs.isEmpty() -> "Đậu xanh vẫn phát tốt qua nguồn mặc định hoặc file tải sẵn trên máy."
                        else -> "Chạm để cài sẵn nguồn nhạc gợi ý (YouTube / Spotify / SoundCloud...):"
                    },
                    color = Onb.Subtitle,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                )
                if (!hasInstalledPack && installedId == null) {
                    if (essentialList == null) {
                        Spacer(Modifier.height(10.dp))
                        CircularProgressIndicator(color = Emerald, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else if (packs.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            packs.take(3).forEach { pack ->
                                val busy = installingId == pack.id
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(com.mochyy.mochymusic.ui.theme.LookTheme.rowSelectedSurface)
                                        .clickable(enabled = installingId == null) { onInstallPack(pack) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pack.name, color = com.mochyy.mochymusic.ui.theme.LookTheme.primaryInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        Text(pack.description, color = Onb.Muted, fontSize = 11.sp, maxLines = 1)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (busy) "Đang cài..." else "Cài ngay",
                                        color = Emerald,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
