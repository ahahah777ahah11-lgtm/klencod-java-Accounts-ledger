package com.example.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.models.BackupHistoryEntity
import com.example.models.ImportBatchAuditEntity
import com.example.models.ImportBatchEntity
import com.example.models.ImportHistoryEntity
import com.example.models.NotificationItemEntity
import com.example.models.NotificationPreferenceEntity
import com.example.models.SettingsEntity
import com.example.models.TechnicalErrorLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SystemDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observeSettings(): Flow<SettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettingsOnce(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: SettingsEntity)

    @Query("SELECT * FROM backup_history ORDER BY timestampMillis DESC")
    fun observeBackupHistory(): Flow<List<BackupHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackupHistory(item: BackupHistoryEntity): Long

    @Query("SELECT * FROM import_history ORDER BY timestampMillis DESC")
    fun observeImportHistory(): Flow<List<ImportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImportHistory(item: ImportHistoryEntity): Long

    // Import Batches & Audits
    @Query("SELECT * FROM import_batches ORDER BY importedAtMillis DESC")
    fun observeImportBatches(): Flow<List<ImportBatchEntity>>

    @Query("SELECT * FROM import_batches ORDER BY importedAtMillis DESC")
    suspend fun getAllImportBatchesOnce(): List<ImportBatchEntity>

    @Query("SELECT * FROM import_batches WHERE batchId = :batchId LIMIT 1")
    suspend fun getImportBatchByBatchId(batchId: String): ImportBatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImportBatch(batch: ImportBatchEntity): Long

    @Update
    suspend fun updateImportBatch(batch: ImportBatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllImportBatchesReplace(items: List<ImportBatchEntity>)

    @Query("DELETE FROM import_batches")
    suspend fun deleteAllImportBatches()

    @Query("SELECT * FROM import_batch_audits ORDER BY timestampMillis DESC LIMIT 300")
    fun observeImportBatchAudits(): Flow<List<ImportBatchAuditEntity>>

    @Query("SELECT * FROM import_batch_audits ORDER BY id ASC")
    suspend fun getAllImportBatchAuditsOnce(): List<ImportBatchAuditEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImportBatchAudit(audit: ImportBatchAuditEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllImportBatchAuditsReplace(items: List<ImportBatchAuditEntity>)

    @Query("DELETE FROM import_batch_audits")
    suspend fun deleteAllImportBatchAudits()

    // Notifications History & Preferences
    @Query("SELECT * FROM notifications_history ORDER BY createdAtMillis DESC LIMIT 200")
    fun observeNotifications(): Flow<List<NotificationItemEntity>>

    @Query("SELECT COUNT(*) FROM notifications_history WHERE isRead = 0")
    fun observeUnreadNotificationCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNotification(item: NotificationItemEntity): Long

    @Query("UPDATE notifications_history SET isRead = 1 WHERE id = :id")
    suspend fun markNotificationRead(id: Long)

    @Query("UPDATE notifications_history SET isRead = 1")
    suspend fun markAllNotificationsRead()

    @Query("DELETE FROM notifications_history WHERE createdAtMillis < :beforeMillis")
    suspend fun deleteOldNotifications(beforeMillis: Long)

    @Query("DELETE FROM notifications_history")
    suspend fun clearAllNotifications()

    @Query("SELECT * FROM notification_preferences ORDER BY type ASC")
    fun observeNotificationPreferences(): Flow<List<NotificationPreferenceEntity>>

    @Query("SELECT * FROM notification_preferences WHERE type = :type LIMIT 1")
    suspend fun getNotificationPreference(type: String): NotificationPreferenceEntity?

    @Query("SELECT * FROM notification_preferences")
    suspend fun getAllNotificationPreferencesOnce(): List<NotificationPreferenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotificationPreference(pref: NotificationPreferenceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllNotificationPreferencesReplace(prefs: List<NotificationPreferenceEntity>)

    // Technical Error Logs
    @Query("SELECT * FROM technical_error_logs ORDER BY timestampMillis DESC LIMIT 200")
    fun observeTechnicalErrors(): Flow<List<TechnicalErrorLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTechnicalError(err: TechnicalErrorLogEntity): Long

    @Query("DELETE FROM technical_error_logs")
    suspend fun clearTechnicalErrors()
}
