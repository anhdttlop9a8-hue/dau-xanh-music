package com.mochyy.mochymusic.core.updater

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R

object UpdateNotifier {
    private const val PREFS = "dauxanh_update_notifier"
    private const val KEY_LAST_TAG = "last_notified_tag"
    private const val CHANNEL_ID = "dauxanh_app_updates"
    private const val NOTIF_ID = 8801

    fun notifyIfNew(context: Context, release: GithubRelease) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val tag = release.tag.ifBlank { release.version }
        if (tag.isBlank() || prefs.getString(KEY_LAST_TAG, null) == tag) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Cập nhật ứng dụng Đậu xanh",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Thông báo ngay khi Đậu xanh Music có phiên bản mới"
            }
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val preview = release.body.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
            ?: "Chạm để mở Đậu xanh Music và tải bản mới nhất"

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.mochy_notification)
            .setContentTitle("Đậu xanh Music có bản mới ${release.version}!")
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .build()

        runCatching {
            manager.notify(NOTIF_ID, notif)
            prefs.edit { putString(KEY_LAST_TAG, tag) }
        }
    }
}
