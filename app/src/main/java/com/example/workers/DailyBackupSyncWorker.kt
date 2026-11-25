package com.example.workers

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.backup.BackupManager
import com.example.cloud.DriveAuthorizationState
import com.example.cloud.FirestoreSyncRepository
import com.example.cloud.GoogleDriveBackupService
import com.example.cloud.SyncPreferencesStore
import com.example.database.AppDatabase
import com.example.models.BackupHistoryEntity
import com.example.models.NotificationType
import com.example.notifications.NotificationHelper
import com.example.repositories.LedgerRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class DailyBackupSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getInstance(applicationContext)
            val repo = LedgerRepository(db)
            val backupManager = BackupManager(applicationContext, db)
            val prefsStore = SyncPreferencesStore(applicationContext)
            val syncPrefs = prefsStore.getSnapshot()
            val settings = repo.getSettings()
            val isArabic = settings.languageCode != "en"
            val now = System.currentTimeMillis()

            val notes = mutableListOf<String>()
            var localTimestamp: Long? = null
            var firestoreTimestamp: Long? = null
            var driveTimestamp: Long? = null

            // 1. Always save checksummed rolling local backup snapshot (offline resilient)
            val localResult = backupManager.saveDailyLocalBackup(maxRetainedFiles = 7)
            if (localResult.isSuccess) {
                localTimestamp = now
                notes += if (isArabic) "تم حفظ النسخة المحلية اليومية" else "Local daily snapshot saved"
            }

            val (jsonText, payload) = backupManager.buildBackupJson()

            // 2. Automatic Firestore Cloud Sync when signed in with Google
            if (syncPrefs.autoFirestoreSyncEnabled && Firebase.auth.currentUser != null) {
                val firestoreRepo = FirestoreSyncRepository(applicationContext, db, backupManager)
                val cloudRes = firestoreRepo.syncRoomToFirestore()
                cloudRes.onSuccess {
                    firestoreTimestamp = System.currentTimeMillis()
                    notes += if (isArabic) "تمت مزامنة Firestore" else "Firestore cloud synced"
                }.onFailure { err ->
                    notes += "Firestore: ${err.message ?: "sync error"}"
                }
            }

            // 3. Automatic Google Drive Sync (appDataFolder) when authorized & enabled
            if (syncPrefs.autoDriveSyncEnabled) {
                val driveService = GoogleDriveBackupService(applicationContext)
                when (val authState = driveService.requestOrCheckDriveAuthorization()) {
                    is DriveAuthorizationState.Authorized -> {
                        val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
                        val latestRes = driveService.uploadOrUpdateBackup(
                            accessToken = authState.accessToken,
                            fileName = BackupManager.DEFAULT_BACKUP_FILENAME,
                            jsonContent = jsonText
                        )
                        driveService.uploadOrUpdateBackup(
                            accessToken = authState.accessToken,
                            fileName = "SmartLedger-daily-$stamp.json",
                            jsonContent = jsonText
                        )
                        latestRes.onSuccess {
                            driveTimestamp = System.currentTimeMillis()
                            db.systemDao().insertBackupHistory(
                                BackupHistoryEntity(
                                    fileName = "gdrive/${BackupManager.DEFAULT_BACKUP_FILENAME}",
                                    action = "DRIVE_SYNC",
                                    customerCount = payload.customers.size,
                                    transactionCount = payload.transactions.size,
                                    status = "SUCCESS",
                                    message = "Automatic daily Google Drive sync completed"
                                )
                            )
                            notes += if (isArabic) "تمت المزامنة مع Google Drive" else "Google Drive synced"
                        }.onFailure { err ->
                            notes += "Drive: ${err.message ?: "upload error"}"
                        }
                    }
                    is DriveAuthorizationState.NeedsConsent -> {
                        notes += if (isArabic) "Google Drive يحتاج تأكيد الصلاحية من الشاشة" else "Google Drive requires interactive consent"
                    }
                    is DriveAuthorizationState.Error -> {
                        notes += "Drive: ${authState.message}"
                    }
                }
            }

            val summaryText = notes.joinToString(" • ").ifBlank {
                if (isArabic) "تم النسخ الاحتياطي اليومي" else "Daily backup finished"
            }

            prefsStore.recordSyncTimestamps(
                autoBackupMillis = localTimestamp,
                firestoreSyncMillis = firestoreTimestamp,
                driveSyncMillis = driveTimestamp,
                statusMessage = summaryText
            )

            val notifPrefs = db.systemDao().getAllNotificationPreferencesOnce().associateBy { it.type }
            val title = if (isArabic) "النسخ الاحتياطي التلقائي اليومي" else "Automatic Daily Backup"
            repo.logNotification(NotificationType.BACKUP_COMPLETED, title, summaryText, targetRoute = "BACKUP")
            NotificationHelper.showTypedNotification(
                context = applicationContext,
                type = NotificationType.BACKUP_COMPLETED,
                title = title,
                body = summaryText,
                preference = notifPrefs[NotificationType.BACKUP_COMPLETED.name],
                settings = settings,
                targetRoute = "BACKUP"
            )

            Result.success()
        } catch (e: Exception) {
            try {
                val db = AppDatabase.getInstance(applicationContext)
                LedgerRepository(db).logTechnicalError(
                    "DailyBackupSyncWorker",
                    e.message ?: "Daily backup worker error",
                    e.stackTraceToString()
                )
            } catch (_: Exception) {
            }
            Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_BACKUP_WORK_NAME = "smart_ledger_daily_backup_sync"

        fun schedulePeriodic(context: Context, enabled: Boolean, wifiOnly: Boolean = false) {
            val wm = WorkManager.getInstance(context)
            if (!enabled) {
                wm.cancelUniqueWork(PERIODIC_BACKUP_WORK_NAME)
                return
            }
            val constraints = if (wifiOnly) {
                Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
            } else {
                Constraints.Builder().build()
            }
            val request = PeriodicWorkRequestBuilder<DailyBackupSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                PERIODIC_BACKUP_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun runImmediateBackupSync(context: Context) {
            val request = OneTimeWorkRequestBuilder<DailyBackupSyncWorker>().build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
