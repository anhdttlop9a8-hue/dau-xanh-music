package com.mochyy.mochymusic.utils

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object SmartCacheManager {
    private const val MAX_CACHE_BYTES = 500L * 1024L * 1024L // 500 MB cap

    suspend fun trimIfNeeded(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val files = ArrayList<File>(256)
            collectFiles(context.cacheDir, files)
            var total = files.sumOf { it.length() }
            if (total <= MAX_CACHE_BYTES) return@runCatching
            // LRU-style: delete oldest modified files first until under 80% of cap
            val target = (MAX_CACHE_BYTES * 8L) / 10L
            files.sortBy { it.lastModified() }
            for (file in files) {
                if (total <= target) break
                val size = file.length()
                if (file.delete()) {
                    total -= size
                }
            }
        }
    }

    private fun collectFiles(dir: File?, out: MutableList<File>) {
        if (dir == null || !dir.exists()) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) collectFiles(child, out)
            else if (child.isFile) out += child
        }
    }
}
