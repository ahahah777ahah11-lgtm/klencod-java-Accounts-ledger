package com.example.cloud

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.syncPrefsDataStore by preferencesDataStore(name = "smart_ledger_sync_prefs")

data class CloudSyncPreferences(
    val autoDailyBackupEnabled: Boolean = true,
    val autoFirestoreSyncEnabled: Boolean = true,
    val autoDriveSyncEnabled: Boolean = false,
    val wifiOnlyCloudBackup: Boolean = false,
    val backupHourOfDay: Int = 2,
    val requireBiometricForSensitiveActions: Boolean = false,
    val requireBiometricForDashboard: Boolean = false,
    val lastAutoBackupMillis: Long = 0L,
    val lastFirestoreSyncMillis: Long = 0L,
    val lastDriveSyncMillis: Long = 0L,
    val lastCloudSyncStatus: String = "",
    val driveAccountEmail: String = "",
    val merchantAddress: String = "",
    val merchantLogoPath: String = ""
)

class SyncPreferencesStore(private val context: Context) {

    private object Keys {
        val AUTO_DAILY_BACKUP = booleanPreferencesKey("auto_daily_backup_enabled")
        val AUTO_FIRESTORE_SYNC = booleanPreferencesKey("auto_firestore_sync_enabled")
        val AUTO_DRIVE_SYNC = booleanPreferencesKey("auto_drive_sync_enabled")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_cloud_backup")
        val BACKUP_HOUR = intPreferencesKey("backup_hour_of_day")
        val BIOMETRIC_SENSITIVE = booleanPreferencesKey("require_biometric_sensitive_actions")
        val BIOMETRIC_DASHBOARD = booleanPreferencesKey("require_biometric_dashboard")
        val LAST_AUTO_BACKUP = longPreferencesKey("last_auto_backup_millis")
        val LAST_FIRESTORE_SYNC = longPreferencesKey("last_firestore_sync_millis")
        val LAST_DRIVE_SYNC = longPreferencesKey("last_drive_sync_millis")
        val LAST_CLOUD_STATUS = stringPreferencesKey("last_cloud_sync_status")
        val DRIVE_EMAIL = stringPreferencesKey("drive_account_email")
        val MERCHANT_ADDRESS = stringPreferencesKey("merchant_address")
        val MERCHANT_LOGO_PATH = stringPreferencesKey("merchant_logo_path")
    }

    val preferencesFlow: Flow<CloudSyncPreferences> = context.syncPrefsDataStore.data.map { prefs ->
        CloudSyncPreferences(
            autoDailyBackupEnabled = prefs[Keys.AUTO_DAILY_BACKUP] ?: true,
            autoFirestoreSyncEnabled = prefs[Keys.AUTO_FIRESTORE_SYNC] ?: true,
            autoDriveSyncEnabled = prefs[Keys.AUTO_DRIVE_SYNC] ?: false,
            wifiOnlyCloudBackup = prefs[Keys.WIFI_ONLY] ?: false,
            backupHourOfDay = (prefs[Keys.BACKUP_HOUR] ?: 2).coerceIn(0, 23),
            requireBiometricForSensitiveActions = prefs[Keys.BIOMETRIC_SENSITIVE] ?: false,
            requireBiometricForDashboard = prefs[Keys.BIOMETRIC_DASHBOARD] ?: false,
            lastAutoBackupMillis = prefs[Keys.LAST_AUTO_BACKUP] ?: 0L,
            lastFirestoreSyncMillis = prefs[Keys.LAST_FIRESTORE_SYNC] ?: 0L,
            lastDriveSyncMillis = prefs[Keys.LAST_DRIVE_SYNC] ?: 0L,
            lastCloudSyncStatus = prefs[Keys.LAST_CLOUD_STATUS] ?: "",
            driveAccountEmail = prefs[Keys.DRIVE_EMAIL] ?: "",
            merchantAddress = prefs[Keys.MERCHANT_ADDRESS] ?: "",
            merchantLogoPath = prefs[Keys.MERCHANT_LOGO_PATH] ?: ""
        )
    }

    suspend fun getSnapshot(): CloudSyncPreferences = preferencesFlow.first()

    suspend fun updateMerchantProfile(
        address: String? = null,
        logoPath: String? = null
    ) {
        context.syncPrefsDataStore.edit { prefs ->
            address?.let { prefs[Keys.MERCHANT_ADDRESS] = it.take(300) }
            logoPath?.let { prefs[Keys.MERCHANT_LOGO_PATH] = it.take(500) }
        }
    }

    suspend fun updateBackupAutomation(
        autoDaily: Boolean? = null,
        autoFirestore: Boolean? = null,
        autoDrive: Boolean? = null,
        wifiOnly: Boolean? = null,
        backupHour: Int? = null,
        requireBiometricSensitive: Boolean? = null,
        requireBiometricDashboard: Boolean? = null
    ) {
        context.syncPrefsDataStore.edit { prefs ->
            autoDaily?.let { prefs[Keys.AUTO_DAILY_BACKUP] = it }
            autoFirestore?.let { prefs[Keys.AUTO_FIRESTORE_SYNC] = it }
            autoDrive?.let { prefs[Keys.AUTO_DRIVE_SYNC] = it }
            wifiOnly?.let { prefs[Keys.WIFI_ONLY] = it }
            backupHour?.let { prefs[Keys.BACKUP_HOUR] = it.coerceIn(0, 23) }
            requireBiometricSensitive?.let { prefs[Keys.BIOMETRIC_SENSITIVE] = it }
            requireBiometricDashboard?.let { prefs[Keys.BIOMETRIC_DASHBOARD] = it }
        }
    }

    suspend fun recordSyncTimestamps(
        autoBackupMillis: Long? = null,
        firestoreSyncMillis: Long? = null,
        driveSyncMillis: Long? = null,
        statusMessage: String? = null,
        driveEmail: String? = null
    ) {
        context.syncPrefsDataStore.edit { prefs ->
            autoBackupMillis?.let { prefs[Keys.LAST_AUTO_BACKUP] = it }
            firestoreSyncMillis?.let { prefs[Keys.LAST_FIRESTORE_SYNC] = it }
            driveSyncMillis?.let { prefs[Keys.LAST_DRIVE_SYNC] = it }
            statusMessage?.let { prefs[Keys.LAST_CLOUD_STATUS] = it.take(300) }
            driveEmail?.let { prefs[Keys.DRIVE_EMAIL] = it.take(200) }
        }
    }
}
