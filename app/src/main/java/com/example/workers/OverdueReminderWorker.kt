package com.example.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.database.AppDatabase
import com.example.models.NotificationType
import com.example.models.ReminderPhase
import com.example.notifications.NotificationHelper
import com.example.repositories.LedgerRepository
import com.example.sms.SmsManagerService
import java.util.concurrent.TimeUnit

class OverdueReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val repo = LedgerRepository(db)
            val smsService = SmsManagerService(applicationContext, db.messagingDao())
            val settings = repo.getSettings()
            val now = System.currentTimeMillis()
            val isArabic = settings.languageCode != "en"

            // 1. Evaluate all reminder phases (BEFORE_DUE, ON_DUE, AFTER_DUE) & auto-stop settled accounts
            val evaluations = repo.evaluateReminders(now)
            val overdueCount = evaluations.count { it.phase == ReminderPhase.AFTER_DUE && it.summary.isOverdue }
            val dueSoonCount = evaluations.count { it.phase == ReminderPhase.BEFORE_DUE || it.phase == ReminderPhase.ON_DUE }

            val prefs = db.systemDao().getAllNotificationPreferencesOnce().associateBy { it.type }

            if (overdueCount > 0) {
                val title = if (isArabic) "تنبيه ديون متأخرة" else "Overdue Debts Alert"
                val body = if (isArabic) "يوجد $overdueCount عملاء تجاوزوا تاريخ الاستحقاق." else "$overdueCount customers have overdue balances."
                repo.logNotification(NotificationType.OVERDUE_ALERT, title, body, targetRoute = "REMINDERS")
                NotificationHelper.showTypedNotification(
                    context = applicationContext,
                    type = NotificationType.OVERDUE_ALERT,
                    title = title,
                    body = body,
                    preference = prefs[NotificationType.OVERDUE_ALERT.name],
                    settings = settings,
                    targetRoute = "REMINDERS"
                )
            }

            if (dueSoonCount > 0) {
                val title = if (isArabic) "مواعيد استحقاق قادمة أو اليوم" else "Upcoming / Due Today Reminders"
                val body = if (isArabic) "يوجد $dueSoonCount عملاء مستحقين اليوم أو قريباً." else "$dueSoonCount customers are due soon or today."
                repo.logNotification(NotificationType.DUE_DATE_SOON, title, body, targetRoute = "REMINDERS")
                NotificationHelper.showTypedNotification(
                    context = applicationContext,
                    type = NotificationType.DUE_DATE_SOON,
                    title = title,
                    body = body,
                    preference = prefs[NotificationType.DUE_DATE_SOON.name],
                    settings = settings,
                    targetRoute = "REMINDERS"
                )
            }

            // 2. Dispatch scheduled messages that have reached their scheduledAtMillis
            val scheduledDue = db.messagingDao().getAllScheduledMessagesOnce()
                .filter { it.status == "PENDING" && it.scheduledAtMillis <= now }
            for (msg in scheduledDue) {
                if (smsService.hasSendSmsPermission()) {
                    val res = smsService.sendDirectSms(
                        customerId = msg.customerId,
                        customerName = msg.customerName,
                        phone = msg.phoneNumber,
                        message = msg.messageBody,
                        category = msg.category
                    )
                    db.messagingDao().updateScheduledMessage(
                        msg.copy(status = if (res.isSuccess) "SENT" else "FAILED")
                    )
                } else {
                    val title = if (isArabic) "رسالة مجدولة بانتظار الإرسال" else "Scheduled SMS Ready"
                    val body = if (isArabic) "رسالة لـ ${msg.customerName} جاهزة للتنفيذ." else "Scheduled message for ${msg.customerName} requires user action."
                    repo.logNotification(NotificationType.SCHEDULED_TASK, title, body, targetRoute = "SMS_HUB", targetId = msg.id)
                }
            }

            Result.success()
        } catch (e: Exception) {
            try {
                val db = AppDatabase.getInstance(applicationContext)
                LedgerRepository(db).logTechnicalError("OverdueReminderWorker", e.message ?: "Worker error", e.stackTraceToString())
            } catch (_: Exception) {
            }
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "smart_ledger_overdue_check"

        fun schedulePeriodic(context: Context, enabled: Boolean) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<OverdueReminderWorker>(12, TimeUnit.HOURS)
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateCheck(context: Context) {
            val request = OneTimeWorkRequestBuilder<OverdueReminderWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
