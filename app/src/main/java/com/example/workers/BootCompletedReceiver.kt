package com.example.workers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.cloud.SyncPreferencesStore
import com.example.database.AppDatabase
import com.example.notifications.NotificationHelper
import com.example.repositories.LedgerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores WorkManager schedules (overdue reminders, recurring monthly invoices, and daily cloud/local backup)
 * after device reboot or app update without performing silent SMS or intrusive background actions.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationHelper.ensureChannels(appContext)
                val db = AppDatabase.getInstance(appContext)
                val settings = LedgerRepository(db).getSettings()
                val syncPrefs = SyncPreferencesStore(appContext).getSnapshot()

                OverdueReminderWorker.schedulePeriodic(
                    context = appContext,
                    enabled = settings.autoRemindersEnabled
                )
                RecurringInvoiceWorker.schedulePeriodic(
                    context = appContext,
                    enabled = true
                )
                DailyBackupSyncWorker.schedulePeriodic(
                    context = appContext,
                    enabled = syncPrefs.autoDailyBackupEnabled,
                    wifiOnly = syncPrefs.wifiOnlyCloudBackup
                )
            } catch (_: Exception) {
                // Avoid crashing system broadcast; WorkManager will re-schedule on next app launch.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
