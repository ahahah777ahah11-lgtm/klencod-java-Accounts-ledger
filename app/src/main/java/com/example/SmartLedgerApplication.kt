package com.example

import android.app.Application
import com.example.ai.AiImportAssistant
import com.example.backup.BackupManager
import com.example.cloud.FirestoreSyncRepository
import com.example.cloud.GoogleDriveBackupService
import com.example.cloud.SyncPreferencesStore
import com.example.database.AppDatabase
import com.example.importexport.DataImportService
import com.example.importexport.DatabaseSchemaValidator
import com.example.importexport.DocumentImportExtractor
import com.example.importexport.ImportEngine
import com.example.importexport.ItemsExcelImporter
import com.example.importexport.SqliteImporter
import com.example.importexport.TabularCodec
import com.example.notifications.NotificationHelper
import com.example.ocr.PaperInvoiceOcrModule
import com.example.reports.PdfReportGenerator
import com.example.repositories.LedgerRepository
import com.example.sms.SmsManagerService
import androidx.work.Configuration
import com.example.workers.DailyBackupSyncWorker
import com.example.workers.RecurringInvoiceWorker
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmartLedgerApplication : Application(), Configuration.Provider {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: LedgerRepository by lazy { LedgerRepository(database) }
    val backupManager: BackupManager by lazy { BackupManager(this, database) }
    val syncPreferencesStore: SyncPreferencesStore by lazy { SyncPreferencesStore(this) }
    val googleDriveBackupService: GoogleDriveBackupService by lazy { GoogleDriveBackupService(this) }
    val firestoreSyncRepository: FirestoreSyncRepository by lazy {
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this)
        }
        FirestoreSyncRepository(this, database, backupManager)
    }
    val importEngine: ImportEngine by lazy { ImportEngine(database, repository) }
    val sqliteImporter: SqliteImporter by lazy { SqliteImporter(this) }
    val tabularCodec: TabularCodec by lazy { TabularCodec(this) }
    val itemsExcelImporter: ItemsExcelImporter by lazy { ItemsExcelImporter() }
    val documentExtractor: DocumentImportExtractor by lazy { DocumentImportExtractor(this) }
    val ocrModule: PaperInvoiceOcrModule by lazy { PaperInvoiceOcrModule(this, documentExtractor) }
    val schemaValidator: DatabaseSchemaValidator by lazy { DatabaseSchemaValidator(database) }
    val dataImportService: DataImportService by lazy {
        DataImportService(
            db = database,
            repository = repository,
            sqliteImporter = sqliteImporter,
            tabularCodec = tabularCodec,
            documentExtractor = documentExtractor,
            ocrModule = ocrModule,
            schemaValidator = schemaValidator,
            importEngine = importEngine,
            backupManager = backupManager,
            protectionEngine = com.example.importexport.ImportBatchProtectionEngine(database, repository)
        )
    }
    val aiImportAssistant: AiImportAssistant by lazy { AiImportAssistant() }
    val pdfGenerator: PdfReportGenerator by lazy { PdfReportGenerator(this) }
    val smsService: SmsManagerService by lazy { SmsManagerService(this, database.messagingDao()) }
    val permissionManager: com.example.permissions.PermissionManager by lazy {
        com.example.permissions.PermissionManager(this)
    }

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        applicationScope.launch {
            runCatching {
                AppDatabase.seedDefaults(database)
                val settings = repository.getSettings()
                val syncPrefs = syncPreferencesStore.getSnapshot()
                com.example.workers.OverdueReminderWorker.schedulePeriodic(
                    context = this@SmartLedgerApplication,
                    enabled = settings.autoRemindersEnabled
                )
                DailyBackupSyncWorker.schedulePeriodic(
                    context = this@SmartLedgerApplication,
                    enabled = syncPrefs.autoDailyBackupEnabled,
                    wifiOnly = syncPrefs.wifiOnlyCloudBackup
                )
                RecurringInvoiceWorker.schedulePeriodic(this@SmartLedgerApplication, enabled = true)
            }
        }
    }
}
