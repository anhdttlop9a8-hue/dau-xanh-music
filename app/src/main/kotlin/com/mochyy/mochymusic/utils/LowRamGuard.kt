package com.mochyy.mochymusic.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build

object LowRamGuard {
    data class DeviceProfile(
        val socName: String,
        val totalRamGb: Double,
        val cpuCores: Int,
        val apiLevel: Int,
        val isLowEnd: Boolean,
        val supportsLiquidGlass: Boolean,
        val reason: String,
    )

    @Volatile
    private var cachedProfile: DeviceProfile? = null

    private val WEAK_SOC_TOKENS = listOf(
        "helio", "mt67", "mt65", "mt6833", "mt6835", "mt6853", "mt6855",
        "unisoc", "spreadtrum", "ums", "sc98", "t606", "t610", "t612", "t616", "t618", "t620", "t700",
        "exynos 850", "exynos850", "exynos 9611", "exynos9611", "exynos 1280", "exynos1280", "exynos 1330", "s5e3830", "s5e8825",
        "sm4", "sm61", "sm62", "sm63", "sdm4", "sdm6", "qcm", "msm89",
        "snapdragon 4", "snapdragon 662", "snapdragon 665", "snapdragon 680", "snapdragon 685", "snapdragon 695",
        "kirin 710", "kirin 810", "kirin 659",
    )

    fun profile(context: Context): DeviceProfile {
        cachedProfile?.let { return it }
        val result = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
            val totalGb = totalMb / 1024.0
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            val api = Build.VERSION.SDK_INT

            val rawSoc = if (api >= Build.VERSION_CODES.S) {
                Build.SOC_MODEL.orEmpty().ifBlank { Build.HARDWARE.orEmpty() }
            } else {
                Build.HARDWARE.orEmpty().ifBlank { Build.BOARD.orEmpty() }
            }.trim().ifBlank { Build.MODEL.orEmpty() }

            val fingerprint = listOf(
                rawSoc,
                Build.HARDWARE.orEmpty(),
                Build.BOARD.orEmpty(),
                Build.BRAND.orEmpty(),
            ).joinToString(" ").lowercase()

            val weakSoc = WEAK_SOC_TOKENS.any { token -> token in fingerprint }
            val isLowRamFlag = am?.isLowRamDevice == true
            val lowEnd = isLowRamFlag || (totalMb in 1L..4200L) || api < Build.VERSION_CODES.O || cores <= 4 || weakSoc

            val (canLiquid, reason) = when {
                api < Build.VERSION_CODES.TIRAMISU -> false to "Android < 13 (không hỗ trợ AGSL gốc)"
                isLowRamFlag || (totalMb in 1L..6200L) -> false to "RAM ≤ 6GB — tự tắt Liquid Glass để mượt"
                weakSoc -> false to "Chip $rawSoc tầm thấp/trung — tự tắt Liquid Glass để mượt"
                cores < 6 -> false to "CPU $cores nhân — tự tắt Liquid Glass để mượt"
                else -> true to "Chip $rawSoc · ${"%.0f".format(totalGb)}GB RAM — đủ mượt Liquid Glass"
            }

            DeviceProfile(
                socName = rawSoc,
                totalRamGb = totalGb,
                cpuCores = cores,
                apiLevel = api,
                isLowEnd = lowEnd,
                supportsLiquidGlass = canLiquid,
                reason = reason,
            )
        }.getOrElse {
            DeviceProfile(
                socName = Build.HARDWARE.orEmpty(),
                totalRamGb = 0.0,
                cpuCores = Runtime.getRuntime().availableProcessors(),
                apiLevel = Build.VERSION.SDK_INT,
                isLowEnd = true,
                supportsLiquidGlass = false,
                reason = "Tự động tối ưu mượt",
            )
        }
        cachedProfile = result
        return result
    }

    fun isLowEndDevice(context: Context): Boolean = profile(context).isLowEnd

    fun supportsLiquidGlass(context: Context): Boolean = profile(context).supportsLiquidGlass

    fun deviceHardwareSummary(context: Context): String = profile(context).reason
}
