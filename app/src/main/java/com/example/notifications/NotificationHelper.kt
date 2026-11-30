package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.models.NotificationPreferenceEntity
import com.example.models.NotificationType
import com.example.models.SettingsEntity
import java.util.Calendar

object NotificationHelper {
    const val OVERDUE_CHANNEL_ID = "overdue_debt_reminders"
    const val CHANNEL_HIGH_ID = "smart_ledger_high"
    const val CHANNEL_DEFAULT_ID = "smart_ledger_default"
    const val CHANNEL_LOW_ID = "smart_ledger_low"

    const val EXTRA_TARGET_ROUTE = "extra_target_route"
    const val EXTRA_TARGET_ID = "extra_target_id"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val channels = listOf(
                NotificationChannel(
                    OVERDUE_CHANNEL_ID,
                    context.getString(R.string.notification_channel_overdue),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notification_channel_overdue_desc)
                },
                NotificationChannel(
                    CHANNEL_HIGH_ID,
                    "High Priority Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Urgent debt, due date, and SMS failure alerts"
                    enableVibration(true)
                },
                NotificationChannel(
                    CHANNEL_DEFAULT_ID,
                    "Ledger Activity Alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Payments, debts, transfers, and backup updates"
                },
                NotificationChannel(
                    CHANNEL_LOW_ID,
                    "Scheduled & Summary Updates",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Low-noise background and upcoming reminder digests"
                    setSound(null, null)
                }
            )
            channels.forEach { manager.createNotificationChannel(it) }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        val systemEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
        if (!systemEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isWithinDnd(startHour: Int, endHour: Int, currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        if (s == e) return false
        return if (s < e) {
            currentHour in s until e
        } else {
            currentHour >= s || currentHour < e
        }
    }

    fun showTypedNotification(
        context: Context,
        type: NotificationType,
        title: String,
        body: String,
        preference: NotificationPreferenceEntity?,
        settings: SettingsEntity,
        targetRoute: String = "",
        targetId: Long = -1L,
        notificationId: Int = (System.currentTimeMillis() % 100_000).toInt() + type.ordinal * 100
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        if (preference != null && !preference.enabled) return false
        if (isWithinDnd(settings.dndStartHour, settings.dndEndHour)) return false

        ensureChannels(context)

        val importance = preference?.importance ?: settings.notificationImportance
        val channelId = when (importance) {
            "HIGH" -> CHANNEL_HIGH_ID
            "LOW" -> CHANNEL_LOW_ID
            else -> CHANNEL_DEFAULT_ID
        }
        val priority = when (importance) {
            "HIGH" -> NotificationCompat.PRIORITY_HIGH
            "LOW" -> NotificationCompat.PRIORITY_LOW
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TARGET_ROUTE, targetRoute)
            putExtra(EXTRA_TARGET_ID, targetId)
        }
        val pi = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(priority)
            .setContentIntent(pi)
            .setAutoCancel(true)

        val allowSound = settings.notificationSoundEnabled && (preference?.soundEnabled ?: true)
        val allowVibrate = settings.notificationVibrationEnabled && (preference?.vibrationEnabled ?: true)
        if (!allowSound) builder.setSilent(true)
        if (!allowVibrate) builder.setVibrate(longArrayOf(0L))

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showOverdueSummaryNotification(context: Context, overdueCount: Int, isArabic: Boolean) {
        if (!hasNotificationPermission(context) || overdueCount <= 0) return
        ensureChannels(context)
        val title = if (isArabic) "تنبيه ديون متأخرة" else "Overdue Debts Alert"
        val body = if (isArabic) {
            "يوجد $overdueCount عملاء تجاوزوا تاريخ الاستحقاق."
        } else {
            "$overdueCount customers have past-due balances."
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_TARGET_ROUTE, "OVERDUE")
            putExtra(EXTRA_TARGET_ID, -1L)
        }
        val pi = PendingIntent.getActivity(
            context,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, OVERDUE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(1001, notification)
        } catch (_: SecurityException) {
        }
    }
}
