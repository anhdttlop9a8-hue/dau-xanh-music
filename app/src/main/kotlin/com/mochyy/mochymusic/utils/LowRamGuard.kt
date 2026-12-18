package com.mochyy.mochymusic.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build

object LowRamGuard {
    @Volatile
    private var cached: Boolean? = null

    fun isLowEndDevice(context: Context): Boolean {
        cached?.let { return it }
        val result = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching false
            if (am.isLowRamDevice) return@runCatching true
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val totalMb = info.totalMem / (1024L * 1024L)
            totalMb in 1L..3200L || Build.VERSION.SDK_INT < Build.VERSION_CODES.O
        }.getOrDefault(false)
        cached = result
        return result
    }
}
