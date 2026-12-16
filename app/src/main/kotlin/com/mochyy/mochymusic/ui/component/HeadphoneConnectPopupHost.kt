package com.mochyy.mochymusic.ui.component

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Earbuds
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mochyy.mochymusic.core.isBuds
import com.mochyy.mochymusic.core.isSpeaker
import kotlinx.coroutines.delay

private enum class ConnectedAudioKind {
    Buds,
    Headphones,
    Speaker,
    UsbDac,
}

private data class ConnectedAudioBanner(
    val id: Long,
    val name: String,
    val kind: ConnectedAudioKind,
    val batteryPercent: Int?,
    val restoredVolumePercent: Int?,
)

private const val DevicePrefsName = "dauxanh_audio_device_profiles"
private val AccentEmerald = Color(0xFF36DA7C)
private val PillSurface = Color(0xEE141A17)
private val PillBorder = Color(0x3336DA7C)

@Composable
fun HeadphoneConnectPopupHost(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var activeBanner by remember { mutableStateOf<ConnectedAudioBanner?>(null) }

    DisposableEffect(context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager == null) {
            return@DisposableEffect onDispose {}
        }

        val initialIds = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isExternalPlaybackDevice() }
            .mapTo(HashSet()) { it.id }
        var isFirstCallback = true

        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                if (isFirstCallback) {
                    isFirstCallback = false
                    return
                }
                val match = addedDevices.firstOrNull { it.isExternalPlaybackDevice() && it.id !in initialIds }
                    ?: return
                initialIds.add(match.id)

                val displayName = match.displayLabel()
                val kind = match.toKind(displayName)
                val battery = if (match.isBluetoothOutput()) readBluetoothBattery(context, displayName) else null
                val restoredVol = restoreSavedDeviceVolume(context, audioManager, displayName)

                activeBanner = ConnectedAudioBanner(
                    id = System.nanoTime(),
                    name = displayName,
                    kind = kind,
                    batteryPercent = battery,
                    restoredVolumePercent = restoredVol,
                )
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                for (dev in removedDevices) {
                    if (dev.isExternalPlaybackDevice()) {
                        saveCurrentDeviceVolume(context, audioManager, dev.displayLabel())
                        initialIds.remove(dev.id)
                    }
                }
            }
        }

        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose {
            runCatching { audioManager.unregisterAudioDeviceCallback(callback) }
        }
    }

    LaunchedEffect(activeBanner?.id) {
        if (activeBanner != null) {
            delay(3_600L)
            activeBanner = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 10.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = activeBanner != null,
            enter = slideInVertically(
                initialOffsetY = { -it - 40 },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + scaleIn(initialScale = 0.88f) + fadeIn(tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { -it - 40 },
                animationSpec = tween(220, easing = FastOutSlowInEasing),
            ) + scaleOut(targetScale = 0.92f) + fadeOut(tween(180)),
        ) {
            activeBanner?.let { banner ->
                HeadphoneConnectPill(
                    banner = banner,
                    onDismiss = { activeBanner = null },
                )
            }
        }
    }
}

@Composable
private fun HeadphoneConnectPill(
    banner: ConnectedAudioBanner,
    onDismiss: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "headphone_wave")
    val bar1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "b1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(340), RepeatMode.Reverse),
        label = "b2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
        label = "b3",
    )

    val icon: ImageVector = when (banner.kind) {
        ConnectedAudioKind.Buds -> Icons.Rounded.Earbuds
        ConnectedAudioKind.Headphones -> Icons.Rounded.Headphones
        ConnectedAudioKind.Speaker -> Icons.Rounded.Speaker
        ConnectedAudioKind.UsbDac -> Icons.Rounded.Usb
    }

    val subtitle = buildString {
        append("Đã kết nối")
        banner.batteryPercent?.let { append(" • Pin $it%") }
        banner.restoredVolumePercent?.let { append(" • Âm lượng $it%") }
    }

    Row(
        modifier = Modifier
            .shadow(16.dp, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .background(PillSurface)
            .border(1.dp, PillBorder, RoundedCornerShape(999.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(AccentEmerald.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AccentEmerald,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = banner.name,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color(0xFFB4C4BB),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(14.dp))

        // Mini 3-bar emerald pulse matching Đậu xanh icon motif
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(18.dp),
        ) {
            listOf(bar1, bar2, bar3).forEach { level ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height((6f + 12f * level).dp)
                        .clip(CircleShape)
                        .background(AccentEmerald),
                )
            }
        }
    }
}

private fun AudioDeviceInfo.isExternalPlaybackDevice(): Boolean {
    if (!isSink) return false
    return when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> true
        else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
            type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            )
    }
}

private fun AudioDeviceInfo.isBluetoothOutput(): Boolean {
    if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true
    return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (
        type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        )
}

private fun AudioDeviceInfo.displayLabel(): String {
    val raw = productName?.toString()?.trim().orEmpty()
    if (raw.isNotEmpty() && !raw.equals("android", ignoreCase = true)) return raw
    return when (type) {
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB DAC / Tai nghe USB"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Tai nghe có dây"
        else -> "Thiết bị Bluetooth"
    }
}

private fun AudioDeviceInfo.toKind(label: String): ConnectedAudioKind = when {
    type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_DEVICE -> ConnectedAudioKind.UsbDac
    isBuds(label) -> ConnectedAudioKind.Buds
    isSpeaker(label) -> ConnectedAudioKind.Speaker
    else -> ConnectedAudioKind.Headphones
}

private fun readBluetoothBattery(context: Context, deviceName: String): Int? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
    ) {
        return null
    }
    @Suppress("DEPRECATION")
    val adapter = BluetoothAdapter.getDefaultAdapter() ?: return null
    val bonded = adapter.bondedDevices ?: return null
    val target: BluetoothDevice = bonded.firstOrNull { it.name.equals(deviceName, ignoreCase = true) } ?: return null
    val method = target.javaClass.getMethod("getBatteryLevel")
    val level = (method.invoke(target) as? Int) ?: return null
    level.takeIf { it in 0..100 }
}.getOrNull()

private fun saveCurrentDeviceVolume(context: Context, audioManager: AudioManager, deviceName: String) {
    runCatching {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        context.getSharedPreferences(DevicePrefsName, Context.MODE_PRIVATE)
            .edit()
            .putInt("vol_${deviceName.lowercase()}", cur)
            .apply()
    }
}

private fun restoreSavedDeviceVolume(context: Context, audioManager: AudioManager, deviceName: String): Int? = runCatching {
    val prefs = context.getSharedPreferences(DevicePrefsName, Context.MODE_PRIVATE)
    val key = "vol_${deviceName.lowercase()}"
    if (!prefs.contains(key)) return null
    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    if (max <= 0) return null
    val saved = prefs.getInt(key, -1).coerceIn(0, max)
    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0)
    ((saved * 100f) / max).toInt().coerceIn(0, 100)
}.getOrNull()
