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
import com.example.notifications.NotificationHelper
import com.example.repositories.LedgerRepository
import java.util.concurrent.TimeUnit

class RecurringInvoiceWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val repo = LedgerRepository(db)
            val createdIds = repo.processDueRecurringInvoices(System.currentTimeMillis())
            if (createdIds.isNotEmpty()) {
                val settings = repo.getSettings()
                val isArabic = settings.languageCode != "en"
                val prefs = db.systemDao().getAllNotificationPreferencesOnce().associateBy { it.type }
                val title = if (isArabic) "فواتير شهرية مجدولة" else "Recurring Monthly Invoices"
                val body = if (isArabic) {
                    "تم توليد ${createdIds.size} فاتورة دورية مستحقة لهذا الشهر."
                } else {
                    "Generated ${createdIds.size} due recurring monthly invoice(s)."
                }
                NotificationHelper.showTypedNotification(
                    context = applicationContext,
                    type = NotificationType.RECURRING_INVOICE,
                    title = title,
                    body = body,
                    preference = prefs[NotificationType.RECURRING_INVOICE.name],
                    settings = settings,
                    targetRoute = "INVOICES"
                )
            }
            Result.success()
        } catch (e: Exception) {
            try {
                val db = AppDatabase.getInstance(applicationContext)
                LedgerRepository(db).logTechnicalError(
                    "RecurringInvoiceWorker",
                    e.message ?: "Recurring invoice worker error",
                    e.stackTraceToString()
                )
            } catch (_: Exception) {
            }
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "smart_ledger_recurring_invoices"

        fun schedulePeriodic(context: Context, enabled: Boolean = true) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<RecurringInvoiceWorker>(24, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateCheck(context: Context) {
            val request = OneTimeWorkRequestBuilder<RecurringInvoiceWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
