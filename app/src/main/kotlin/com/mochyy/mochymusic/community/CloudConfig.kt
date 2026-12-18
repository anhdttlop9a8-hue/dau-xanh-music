package com.mochyy.mochymusic.community

import android.content.Context
import androidx.core.content.edit
import com.mochyy.mochymusic.BuildConfig

object CloudConfig {
    private const val PREFS = "dauxanh_cloud_config"
    private const val KEY_URL = "cloud_url"
    private const val KEY_ANON = "cloud_anon_key"

    fun url(context: Context): String {
        val override = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_URL, "")?.trim().orEmpty()
        return override.ifBlank { BuildConfig.CLOUD_URL.trim() }.trimEnd('/')
    }

    fun anonKey(context: Context): String {
        val override = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ANON, "")?.trim().orEmpty()
        return override.ifBlank { BuildConfig.CLOUD_ANON_KEY.trim() }
    }

    fun adminEmail(): String = BuildConfig.ADMIN_EMAIL.trim().ifBlank { "anhdtt.lop9a8@gmail.com" }

    fun isConfigured(context: Context): Boolean = url(context).startsWith("https://") && anonKey(context).isNotBlank()

    fun saveRuntimeOverride(context: Context, projectUrl: String, anonKey: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_URL, projectUrl.trim().trimEnd('/'))
            putString(KEY_ANON, anonKey.trim())
        }
    }
}
