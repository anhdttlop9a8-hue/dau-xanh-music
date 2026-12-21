package com.mochyy.mochymusic.community

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.mochyy.mochymusic.MainActivity
import com.mochyy.mochymusic.R

object AnnouncementNotifier {
    private const val CHANNEL_ID = "dauxanh_admin_announce"
    private const val NOTIF_BASE_ID = 7700

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return false
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) manager.areNotificationsEnabled() else true
    }

    fun notify(context: Context, announcement: AdminAnnouncement): Boolean {
        if (!canPost(context)) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Thông báo từ Admin Đậu xanh",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Thông báo trực tiếp từ quản trị viên Đậu xanh Music"
            }
            manager.createNotificationChannel(channel)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.mochy_notification)
            .setContentTitle(announcement.title.ifBlank { "Thông báo từ Đậu xanh" })
            .setContentText(announcement.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(announcement.message))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .build()

        return runCatching {
            val id = NOTIF_BASE_ID + ((announcement.id % 500).toInt().coerceAtLeast(1))
            manager.notify(id, notification)
            true
        }.getOrDefault(false)
    }
}
