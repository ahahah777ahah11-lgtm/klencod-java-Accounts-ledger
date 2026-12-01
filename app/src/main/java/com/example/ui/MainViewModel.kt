package com.example.ui

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.FileOutputStream
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SmartLedgerApplication
import com.example.cloud.CloudBackupSnapshot
import com.example.cloud.CloudSyncPreferences
import com.example.cloud.DriveAuthorizationState
import com.example.cloud.DriveBackupFile
import com.example.cloud.GoogleAuthHelper
import com.example.cloud.SyncedCustomer
import com.example.cloud.UserCloudProfile
import com.example.importexport.ItemsImportPreview
import com.example.importexport.ItemsImportReport
import com.example.importexport.SchemaValidationReport
import com.example.importexport.SqliteInspection
import com.example.importexport.TabularParseResult
import com.example.models.AiImportUiState
import com.example.ocr.OcrExtractedInvoice
import com.example.ocr.OcrStructuredResult
import com.example.workers.DailyBackupSyncWorker
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.models.AccountEntity
import com.example.models.AccountWithBalance
import com.example.models.AuditLogEntity
import com.example.models.BackupHistoryEntity
import com.example.models.BackupPreview
import com.example.models.BackupRestoreResult
import com.example.models.BatchDeletionResult
import com.example.models.BatchItemStatus
import com.example.models.BatchProtectionReport
import com.example.models.BatchProtectionResolution
import com.example.models.BatchStatus
import com.example.models.CardStyleOption
import com.example.models.CategoryBudgetEntity
import com.example.models.CurrencyEntity
import com.example.models.CustomerEntity
import com.example.models.CustomerFilter
import com.example.models.CustomerGroupEntity
import com.example.models.CustomerSort
import com.example.models.CustomerSummary
import com.example.models.DashboardMetrics
import com.example.models.DuplicateAction
import com.example.models.ExpenseIncomeEntity
import com.example.models.IconStyleOption
import com.example.models.ImportBatchAuditEntity
import com.example.models.ImportBatchEntity
import com.example.models.ImportHistoryEntity
import com.example.models.ImportMode
import com.example.models.ImportPreviewResult
import com.example.models.ImportReport
import com.example.models.InventoryMovementEntity
import com.example.models.InvoiceEntity
import com.example.models.InvoiceLineItem
import com.example.models.ListDensityOption
import com.example.models.NotificationItemEntity
import com.example.models.NotificationPreferenceEntity
import com.example.models.NotificationType
import com.example.models.ParsedImportRow
import com.example.models.ProductEntity
import com.example.models.VerifiedBackupReceipt
import com.example.models.RecurringInvoiceEntity
import com.example.models.ReminderEntity
import com.example.models.ReminderEvaluation
import com.example.models.ReminderPhase
import com.example.models.ScheduledMessageEntity
import com.example.models.SettingsEntity
import com.example.models.SmsBatchEntity
import com.example.models.SmsBatchItemEntity
import com.example.models.SmsLogEntity
import com.example.models.SmsMethod
import com.example.models.SmsPerformanceStats
import com.example.models.SmsTemplateEntity
import com.example.models.SupplierEntity
import com.example.models.TechnicalErrorLogEntity
import com.example.models.TransactionEntity
import com.example.models.TransferEntity
import com.example.models.VoucherEntity
import com.example.notifications.NotificationHelper
import com.example.reports.AccountingStatementsEngine
import com.example.reports.AccountingStatementsState
import com.example.reports.MonthlyAnalyticsEngine
import com.example.reports.ReportingDashboardState
import com.example.reports.SummaryDashboardAnalytics
import com.example.reports.SummaryDashboardState
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import com.example.sms.SmsTemplateEngine
import com.example.utils.Formatters
import com.example.workers.OverdueReminderWorker
import com.example.workers.RecurringInvoiceWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

data class InvoiceOcrDraft(
    val id: Long = System.currentTimeMillis(),
    val merchantName: String = "",
    val matchedCustomerId: Long? = null,
    val dateMillis: Long? = null,
    val dueDateMillis: Long? = null,
    val totalAmount: Double = 0.0,
    val discount: Double = 0.0,
    val tax: Double = 0.0,
    val paidAmount: Double = 0.0,
    val invoiceNumber: String = "",
    val items: List<InvoiceLineItem> = emptyList(),
    val notes: String = "",
    val summaryText: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SmartLedgerApplication
    val repo = app.repository
    val backupManager = app.backupManager
    val importEngine = app.importEngine
    val sqliteImporter = app.sqliteImporter
    val tabularCodec = app.tabularCodec
    val itemsExcelImporter = app.itemsExcelImporter
    val documentExtractor = app.documentExtractor
    val ocrModule = app.ocrModule
    val dataImportService = app.dataImportService
    val aiAssistant = app.aiImportAssistant
    val pdfGenerator = app.pdfGenerator
    val smsService = app.smsService
    val permissionManager = app.permissionManager
    val permissionUiState: StateFlow<com.example.permissions.PermissionUiState> = permissionManager.uiState
    val syncPrefsStore = app.syncPreferencesStore
    val googleDriveService = app.googleDriveBackupService

    fun refreshPermissions(activity: android.app.Activity? = null) {
        permissionManager.refreshAll(activity)
    }

    fun markPermissionRequested(permission: String) {
        permissionManager.markPermissionRequested(permission)
    }

    fun onPermissionResult(
        permission: String,
        granted: Boolean,
        activity: android.app.Activity? = null
    ): com.example.permissions.PermissionItemState? {
        return permissionManager.onPermissionResult(permission, granted, activity)
    }

    private fun cloudSyncRepoOrNull() = runCatching {
        if (FirebaseApp.getApps(app).isEmpty()) {
            FirebaseApp.initializeApp(app)
        }
        app.firestoreSyncRepository
    }.getOrNull()

    val syncPreferences: StateFlow<CloudSyncPreferences> = syncPrefsStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, CloudSyncPreferences())

    val firebaseUser: StateFlow<FirebaseUser?> = runCatching {
        if (FirebaseApp.getApps(app).isEmpty()) {
            FirebaseApp.initializeApp(app)
        }
        GoogleAuthHelper.authStateFlow(Firebase.auth)
    }.getOrElse { flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val cloudProfileState: StateFlow<CloudUiState<UserCloudProfile?>> = firebaseUser
        .flatMapLatest { user ->
            val uid = user?.uid
            val syncRepo = cloudSyncRepoOrNull()
            if (uid.isNullOrBlank() || syncRepo == null) {
                flowOf(CloudUiState.Success(null))
            } else {
                syncRepo.observeProfile(uid)
                    .map<UserCloudProfile?, CloudUiState<UserCloudProfile?>> { CloudUiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(CloudUiState.Error(rootError.message ?: "Failed to load cloud profile"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudUiState.Loading)

    @OptIn(ExperimentalCoroutinesApi::class)
    val cloudBackupsState: StateFlow<CloudUiState<List<CloudBackupSnapshot>>> = firebaseUser
        .flatMapLatest { user ->
            val uid = user?.uid
            val syncRepo = cloudSyncRepoOrNull()
            if (uid.isNullOrBlank() || syncRepo == null) {
                flowOf(CloudUiState.Success(emptyList()))
            } else {
                syncRepo.observeBackups(uid)
                    .map<List<CloudBackupSnapshot>, CloudUiState<List<CloudBackupSnapshot>>> { CloudUiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(CloudUiState.Error(rootError.message ?: "Failed to load cloud snapshots"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudUiState.Loading)

    @OptIn(ExperimentalCoroutinesApi::class)
    val cloudSyncedCustomersState: StateFlow<CloudUiState<List<SyncedCustomer>>> = firebaseUser
        .flatMapLatest { user ->
            val uid = user?.uid
            val syncRepo = cloudSyncRepoOrNull()
            if (uid.isNullOrBlank() || syncRepo == null) {
                flowOf(CloudUiState.Success(emptyList()))
            } else {
                syncRepo.observeSyncedCustomers(uid)
                    .map<List<SyncedCustomer>, CloudUiState<List<SyncedCustomer>>> { CloudUiState.Success(it) }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val rootError = firestoreError ?: error
                        emit(CloudUiState.Error(rootError.message ?: "Failed to observe synced customers"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CloudUiState.Loading)

    val settings: StateFlow<SettingsEntity> = repo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsEntity())

    val customerSummaries: StateFlow<List<CustomerSummary>> = repo.customerSummariesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dashboardMetrics: StateFlow<DashboardMetrics> = repo.dashboardMetricsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardMetrics())

    val allTransactions: StateFlow<List<TransactionEntity>> = repo.allTransactionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTransfers: StateFlow<List<TransferEntity>> = repo.allTransfersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val accountsWithBalances: StateFlow<List<AccountWithBalance>> = repo.accountsWithBalancesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currencies: StateFlow<List<CurrencyEntity>> = repo.allCurrenciesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val suppliers: StateFlow<List<SupplierEntity>> = repo.allSuppliersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val products: StateFlow<List<ProductEntity>> = repo.allProductsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val inventoryMovements: StateFlow<List<InventoryMovementEntity>> = repo.inventoryMovementsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val invoices: StateFlow<List<InvoiceEntity>> = repo.allInvoicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vouchers: StateFlow<List<VoucherEntity>> = repo.allVouchersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expensesIncome: StateFlow<List<ExpenseIncomeEntity>> = repo.allExpensesIncomeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categoryBudgets: StateFlow<List<CategoryBudgetEntity>> = repo.categoryBudgetsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recurringInvoices: StateFlow<List<RecurringInvoiceEntity>> = repo.recurringInvoicesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _reportingMonthsWindow = MutableStateFlow(6)
    val reportingMonthsWindow: StateFlow<Int> = _reportingMonthsWindow.asStateFlow()

    val reportingDashboardState: StateFlow<ReportingDashboardState> = combine(
        allTransactions,
        expensesIncome,
        vouchers,
        invoices,
        _reportingMonthsWindow,
        settings
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val txs = values[0] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val expInc = values[1] as List<ExpenseIncomeEntity>
        @Suppress("UNCHECKED_CAST")
        val vou = values[2] as List<VoucherEntity>
        @Suppress("UNCHECKED_CAST")
        val inv = values[3] as List<InvoiceEntity>
        val months = values[4] as Int
        val s = values[5] as SettingsEntity
        MonthlyAnalyticsEngine.computeReportingDashboard(
            transactions = txs,
            expensesIncome = expInc,
            vouchers = vou,
            invoices = inv,
            monthsWindow = months,
            isArabic = s.languageCode != "en"
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReportingDashboardState())

    fun setReportingMonthsWindow(months: Int) {
        _reportingMonthsWindow.value = months.coerceIn(1, 24)
    }

    private val _summaryDaysWindow = MutableStateFlow(14)
    val summaryDaysWindow: StateFlow<Int> = _summaryDaysWindow.asStateFlow()

    val summaryDashboardState: StateFlow<SummaryDashboardState> = combine(
        dashboardMetrics,
        allTransactions,
        customerSummaries,
        _summaryDaysWindow,
        settings
    ) { metrics, txs, custs, daysWindow, s ->
        SummaryDashboardAnalytics.compute(
            metrics = metrics,
            transactions = txs,
            customers = custs,
            recentDaysWindow = daysWindow,
            isArabic = s.languageCode != "en"
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SummaryDashboardState())

    fun setSummaryDaysWindow(days: Int) {
        _summaryDaysWindow.value = days.coerceIn(7, 30)
    }

    val accountingStatementsState: StateFlow<AccountingStatementsState> = combine(
        customerSummaries,
        accountsWithBalances,
        allTransactions,
        invoices,
        vouchers,
        expensesIncome,
        products,
        inventoryMovements
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        AccountingStatementsEngine.compute(
            customers = values[0] as List<CustomerSummary>,
            accounts = values[1] as List<AccountWithBalance>,
            transactions = values[2] as List<TransactionEntity>,
            invoices = values[3] as List<InvoiceEntity>,
            vouchers = values[4] as List<VoucherEntity>,
            expensesIncome = values[5] as List<ExpenseIncomeEntity>,
            products = values[6] as List<ProductEntity>,
            inventoryMovements = values[7] as List<InventoryMovementEntity>
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AccountingStatementsState())

    val smsLogs: StateFlow<List<SmsLogEntity>> = repo.allSmsLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smsTemplates: StateFlow<List<SmsTemplateEntity>> = repo.allSmsTemplatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customerGroups: StateFlow<List<CustomerGroupEntity>> = repo.customerGroupsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smsBatches: StateFlow<List<SmsBatchEntity>> = repo.smsBatchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scheduledMessages: StateFlow<List<ScheduledMessageEntity>> = repo.scheduledMessagesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderEntity>> = repo.allRemindersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val smsPerformanceStats: StateFlow<SmsPerformanceStats> = repo.smsPerformanceStatsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SmsPerformanceStats())

    val notifications: StateFlow<List<NotificationItemEntity>> = repo.notificationsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val unreadNotificationCount: StateFlow<Int> = repo.unreadNotificationCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val notificationPreferences: StateFlow<List<NotificationPreferenceEntity>> = repo.notificationPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val technicalErrors: StateFlow<List<TechnicalErrorLogEntity>> = repo.technicalErrorsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = repo.auditLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backupHistory: StateFlow<List<BackupHistoryEntity>> = repo.backupHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importHistory: StateFlow<List<ImportHistoryEntity>> = repo.importHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importBatches: StateFlow<List<ImportBatchEntity>> = repo.importBatchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val importBatchAudits: StateFlow<List<ImportBatchAuditEntity>> = repo.importBatchAuditsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Reminder Evaluations (live updated whenever customers, reminders, or settings change)
    private val _reminderEvaluations = MutableStateFlow<List<ReminderEvaluation>>(emptyList())
    val reminderEvaluations: StateFlow<List<ReminderEvaluation>> = _reminderEvaluations.asStateFlow()

    // App Lock State (PIN / Biometric)
    fun isBiometricAvailable(): Boolean =
        BiometricAuthHelper.checkBiometricStatus(app) == BiometricCapabilityStatus.AVAILABLE

    private val _isAppLocked = MutableStateFlow(isBiometricAvailable())
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()
    private var suppressNextBackgroundLock = false
    private var backgroundedAtRealtimeMs: Long = 0L

    // Batch execution state
    private var activeBatchJob: Job? = null
    private val _activeSendingBatchId = MutableStateFlow<Long?>(null)
    val activeSendingBatchId: StateFlow<Long?> = _activeSendingBatchId.asStateFlow()

    // Customer List Selection & Filter State (shared across Customer List, Groups & Batch SMS)
    private val _selectedCustomerIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedCustomerIds: StateFlow<Set<Long>> = _selectedCustomerIds.asStateFlow()

    private val _customerSearch = MutableStateFlow("")
    val customerSearch: StateFlow<String> = _customerSearch.asStateFlow()

    private val _customerFilter = MutableStateFlow(CustomerFilter.ALL)
    val customerFilter: StateFlow<CustomerFilter> = _customerFilter.asStateFlow()

    private val _customerSort = MutableStateFlow(CustomerSort.NAME_ASC)
    val customerSort: StateFlow<CustomerSort> = _customerSort.asStateFlow()

    // Global Transient Message / Busy Flag
    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    // Import & Backup State
    private val _sqliteInspection = MutableStateFlow<SqliteInspection?>(null)
    val sqliteInspection: StateFlow<SqliteInspection?> = _sqliteInspection.asStateFlow()

    private val _tabularParseResult = MutableStateFlow<TabularParseResult?>(null)
    val tabularParseResult: StateFlow<TabularParseResult?> = _tabularParseResult.asStateFlow()

    private val _importPreview = MutableStateFlow<ImportPreviewResult?>(null)
    val importPreview: StateFlow<ImportPreviewResult?> = _importPreview.asStateFlow()

    private val _lastImportReport = MutableStateFlow<ImportReport?>(null)
    val lastImportReport: StateFlow<ImportReport?> = _lastImportReport.asStateFlow()

    private val _schemaValidationReport = MutableStateFlow<SchemaValidationReport?>(null)
    val schemaValidationReport: StateFlow<SchemaValidationReport?> = _schemaValidationReport.asStateFlow()

    private val _importMode = MutableStateFlow(ImportMode.ADD_NEW)
    val importMode: StateFlow<ImportMode> = _importMode.asStateFlow()

    private val _selectedReplaceBatchId = MutableStateFlow<String?>(null)
    val selectedReplaceBatchId: StateFlow<String?> = _selectedReplaceBatchId.asStateFlow()

    private val _pdfManualReviewConfirmed = MutableStateFlow(false)
    val pdfManualReviewConfirmed: StateFlow<Boolean> = _pdfManualReviewConfirmed.asStateFlow()

    private val _pendingBatchConflictReport = MutableStateFlow<BatchProtectionReport?>(null)
    val pendingBatchConflictReport: StateFlow<BatchProtectionReport?> = _pendingBatchConflictReport.asStateFlow()

    private val _pendingDeleteBatchId = MutableStateFlow<String?>(null)
    val pendingDeleteBatchId: StateFlow<String?> = _pendingDeleteBatchId.asStateFlow()

    private var pendingDuplicateActionForConfirm: DuplicateAction? = null

    private val _lastBatchDeletionResult = MutableStateFlow<BatchDeletionResult?>(null)
    val lastBatchDeletionResult: StateFlow<BatchDeletionResult?> = _lastBatchDeletionResult.asStateFlow()

    private val _lastVerifiedBackupReceipt = MutableStateFlow<VerifiedBackupReceipt?>(null)
    val lastVerifiedBackupReceipt: StateFlow<VerifiedBackupReceipt?> = _lastVerifiedBackupReceipt.asStateFlow()

    private val _ocrStructuredResult = MutableStateFlow<OcrStructuredResult?>(null)
    val ocrStructuredResult: StateFlow<OcrStructuredResult?> = _ocrStructuredResult.asStateFlow()

    private val _pendingInvoiceOcrDraft = MutableStateFlow<InvoiceOcrDraft?>(null)
    val pendingInvoiceOcrDraft: StateFlow<InvoiceOcrDraft?> = _pendingInvoiceOcrDraft.asStateFlow()

    private val _aiImportState = MutableStateFlow<AiImportUiState>(AiImportUiState.Idle)
    val aiImportState: StateFlow<AiImportUiState> = _aiImportState.asStateFlow()

    private val _itemsExcelParseResult = MutableStateFlow<TabularParseResult?>(null)
    private val _itemsImportPreview = MutableStateFlow<ItemsImportPreview?>(null)
    val itemsImportPreview: StateFlow<ItemsImportPreview?> = _itemsImportPreview.asStateFlow()

    private val _lastItemsImportReport = MutableStateFlow<ItemsImportReport?>(null)
    val lastItemsImportReport: StateFlow<ItemsImportReport?> = _lastItemsImportReport.asStateFlow()

    private var lastDocumentPreviewBitmap: Bitmap? = null

    private val _backupPreview = MutableStateFlow<BackupPreview?>(null)
    val backupPreview: StateFlow<BackupPreview?> = _backupPreview.asStateFlow()

    private val _lastRestoreResult = MutableStateFlow<BackupRestoreResult?>(null)
    val lastRestoreResult: StateFlow<BackupRestoreResult?> = _lastRestoreResult.asStateFlow()

    private val _driveBackupFiles = MutableStateFlow<List<DriveBackupFile>>(emptyList())
    val driveBackupFiles: StateFlow<List<DriveBackupFile>> = _driveBackupFiles.asStateFlow()

    private val _driveConsentIntent = MutableStateFlow<PendingIntent?>(null)
    val driveConsentIntent: StateFlow<PendingIntent?> = _driveConsentIntent.asStateFlow()

    private val _driveConnected = MutableStateFlow(false)
    val driveConnected: StateFlow<Boolean> = _driveConnected.asStateFlow()

    private val _localDailyBackups = MutableStateFlow<List<File>>(emptyList())
    val localDailyBackups: StateFlow<List<File>> = _localDailyBackups.asStateFlow()

    init {
        viewModelScope.launch {
            val s = repo.settingsFlow.first()
            val hasPin = s.pinLockEnabled && s.pinCodeHash.isNotBlank()
            val canBio = isBiometricAvailable()
            _isAppLocked.value = hasPin || (s.biometricLockEnabled && canBio)
            refreshLocalDailyBackups()
        }
        viewModelScope.launch {
            combine(customerSummaries, reminders, settings) { _, _, _ -> Unit }.collect {
                refreshReminderEvaluations()
            }
        }
    }

    fun refreshReminderEvaluations() {
        viewModelScope.launch {
            _reminderEvaluations.value = repo.evaluateReminders()
        }
    }

    fun consumeMessage() { _uiMessage.value = null }
    fun postMessage(msg: String) { _uiMessage.value = msg }

    fun setCustomerSearch(q: String) { _customerSearch.value = q }
    fun setCustomerFilter(f: CustomerFilter) { _customerFilter.value = f }
    fun setCustomerSort(s: CustomerSort) { _customerSort.value = s }

    fun toggleCustomerSelection(id: Long) {
        _selectedCustomerIds.value = _selectedCustomerIds.value.let { current ->
            if (current.contains(id)) current - id else current + id
        }
    }

    fun selectAllCustomers(ids: List<Long>) {
        _selectedCustomerIds.value = ids.toSet()
    }

    fun addCustomersToSelection(ids: Collection<Long>) {
        _selectedCustomerIds.value = _selectedCustomerIds.value + ids
    }

    fun clearCustomerSelection() {
        _selectedCustomerIds.value = emptySet()
    }

    fun observeCustomer(customerId: Long): Flow<CustomerSummary?> = repo.observeCustomerSummary(customerId)
    fun observeCustomerTransactions(customerId: Long): Flow<List<TransactionEntity>> = repo.observeCustomerTransactions(customerId)
    fun observeBatchItems(batchId: Long): Flow<List<SmsBatchItemEntity>> = repo.observeBatchItems(batchId)

    fun currentCurrencySymbol(): String {
        val code = settings.value.defaultCurrencyCode
        return currencies.value.firstOrNull { it.code == code }?.symbol ?: code
    }

    fun updateSettings(newSettings: SettingsEntity) {
        viewModelScope.launch {
            repo.updateSettings(newSettings)
            OverdueReminderWorker.schedulePeriodic(app, newSettings.autoRemindersEnabled)
        }
    }

    fun updateMerchantProfile(
        storeName: String,
        contactPhone: String,
        merchantAddress: String,
        notifyUser: Boolean = true
    ) {
        viewModelScope.launch {
            val cleanName = storeName.trim().ifBlank { "Smart Ledger" }
            val current = settings.value
            repo.updateSettings(
                current.copy(
                    storeName = cleanName,
                    contactPhone = contactPhone.trim()
                )
            )
            syncPrefsStore.updateMerchantProfile(address = merchantAddress.trim())
            if (notifyUser) {
                postMessage(
                    if (current.languageCode != "en") "تم حفظ بيانات التاجر والمتجر" else "Merchant profile saved"
                )
            }
        }
    }

    fun setMerchantLogo(uri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                runCatching {
                    val decoded = app.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: return@runCatching null

                    val maxDim = 512
                    val scaled = if (decoded.width > maxDim || decoded.height > maxDim) {
                        val ratio = minOf(maxDim.toFloat() / decoded.width, maxDim.toFloat() / decoded.height)
                        val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
                        val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(decoded, w, h, true).also {
                            if (it !== decoded) decoded.recycle()
                        }
                    } else {
                        decoded
                    }

                    val brandingDir = File(app.filesDir, "branding").apply { mkdirs() }
                    val destFile = File(brandingDir, "merchant_logo.png")
                    FileOutputStream(destFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    scaled.recycle()
                    destFile.absolutePath
                }.getOrNull()
            }

            if (savedPath != null) {
                syncPrefsStore.updateMerchantProfile(logoPath = savedPath)
                postMessage(
                    if (settings.value.languageCode != "en") "تم حفظ شعار المتجر بنجاح" else "Merchant logo saved"
                )
            } else {
                postMessage(
                    if (settings.value.languageCode != "en") "تعذر قراءة صورة الشعار" else "Could not read logo image"
                )
            }
        }
    }

    fun clearMerchantLogo() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val currentPath = syncPreferences.value.merchantLogoPath
                    if (currentPath.isNotBlank()) File(currentPath).delete()
                    File(File(app.filesDir, "branding"), "merchant_logo.png").delete()
                }
            }
            syncPrefsStore.updateMerchantProfile(logoPath = "")
            postMessage(
                if (settings.value.languageCode != "en") "تمت إزالة شعار المتجر" else "Merchant logo removed"
            )
        }
    }

    fun restoreAppearanceDefaults() {
        val current = settings.value
        updateSettings(
            current.copy(
                themeMode = "system",
                accentTheme = "blue_turquoise",
                primaryColorHex = "#087FA8",
                secondaryColorHex = "#00D5D9",
                backgroundColorHex = "#F2F5FA",
                cardColorHex = "#FFFFFF",
                buttonColorHex = "#087FA8",
                menuColorHex = "#FFFFFF",
                debtColorHex = "#C93636",
                paymentColorHex = "#188754",
                fontScale = 1.0f,
                cardStyle = CardStyleOption.OUTLINED.name,
                cornerRadiusDp = 16,
                listDensity = ListDensityOption.COMFORTABLE.name,
                iconStyle = IconStyleOption.FILLED.name
            )
        )
        postMessage(if (current.languageCode != "en") "تمت استعادة المظهر الافتراضي" else "Appearance restored to defaults")
    }

    fun verifyPin(pin: String): Boolean {
        val hash = settings.value.pinCodeHash
        if (hash.isBlank()) return false
        val ok = Formatters.sha256Hex(pin) == hash
        if (ok) _isAppLocked.value = false
        return ok
    }

    fun unlockWithBiometric() {
        _isAppLocked.value = false
    }

    fun suppressNextBackgroundLock() {
        suppressNextBackgroundLock = true
    }

    fun onAppMovedToBackground(realtimeMs: Long) {
        if (suppressNextBackgroundLock) return
        val s = settings.value
        val hasPin = s.pinLockEnabled && s.pinCodeHash.isNotBlank()
        val canBio = isBiometricAvailable()
        if (hasPin || (s.biometricLockEnabled && canBio)) {
            backgroundedAtRealtimeMs = realtimeMs
        }
    }

    fun onAppReturnedToForeground(realtimeMs: Long) {
        if (suppressNextBackgroundLock) {
            suppressNextBackgroundLock = false
            backgroundedAtRealtimeMs = 0L
            return
        }
        if (backgroundedAtRealtimeMs > 0L && (realtimeMs - backgroundedAtRealtimeMs) >= 1_500L) {
            val s = settings.value
            val hasPin = s.pinLockEnabled && s.pinCodeHash.isNotBlank()
            val canBio = isBiometricAvailable()
            if (hasPin || (s.biometricLockEnabled && canBio)) {
                _isAppLocked.value = true
            }
        }
        backgroundedAtRealtimeMs = 0L
    }

    fun lockAppNow() {
        val s = settings.value
        if ((s.pinLockEnabled && s.pinCodeHash.isNotBlank()) || s.biometricLockEnabled) {
            _isAppLocked.value = true
        }
    }

    fun configurePinLock(enabled: Boolean, newPin: String?, biometricEnabled: Boolean) {
        configureSecurityLock(
            pinEnabled = enabled,
            newPin = newPin,
            biometricEnabled = biometricEnabled,
            requireBiometricSensitive = syncPreferences.value.requireBiometricForSensitiveActions
        )
    }

    fun configureSecurityLock(
        pinEnabled: Boolean,
        newPin: String?,
        biometricEnabled: Boolean,
        requireBiometricSensitive: Boolean,
        requireBiometricDashboard: Boolean = syncPreferences.value.requireBiometricForDashboard
    ) {
        val hash = if (!newPin.isNullOrBlank()) Formatters.sha256Hex(newPin) else settings.value.pinCodeHash
        if (pinEnabled && hash.isBlank()) {
            postMessage(if (settings.value.languageCode != "en") "أدخل رمز PIN أولاً أو فعّل البصمة وحدها" else "Enter a PIN code first or enable Biometrics standalone")
            return
        }
        if (!pinEnabled && !biometricEnabled) {
            _isAppLocked.value = false
        }
        updateSettings(
            settings.value.copy(
                pinLockEnabled = pinEnabled,
                pinCodeHash = hash,
                biometricLockEnabled = biometricEnabled
            )
        )
        viewModelScope.launch {
            syncPrefsStore.updateBackupAutomation(
                requireBiometricSensitive = requireBiometricSensitive,
                requireBiometricDashboard = requireBiometricDashboard
            )
        }
        postMessage(if (settings.value.languageCode != "en") "تم تحديث إعدادات الأمان والبصمة" else "Security & Biometric lock updated")
    }

    fun runOverdueWorkerNow() {
        OverdueReminderWorker.runImmediateCheck(app)
        refreshReminderEvaluations()
        postMessage(if (settings.value.languageCode != "en") "تم تشغيل فحص الديون والتذكيرات" else "Reminder & overdue check started")
    }

    // Customer Groups
    fun saveCustomerGroup(name: String, description: String, memberIds: Set<Long>, existingId: Long = 0L) {
        if (name.isBlank() || memberIds.isEmpty()) {
            postMessage(if (settings.value.languageCode != "en") "أدخل اسم المجموعة واختر عميلاً واحداً على الأقل" else "Enter group name and select at least one customer")
            return
        }
        viewModelScope.launch {
            repo.saveCustomerGroup(
                CustomerGroupEntity(
                    id = existingId,
                    name = name.trim(),
                    description = description.trim(),
                    memberIdsCsv = memberIds.joinToString(",")
                )
            )
            postMessage(if (settings.value.languageCode != "en") "تم حفظ المجموعة بنجاح" else "Customer group saved")
        }
    }

    fun deleteCustomerGroup(group: CustomerGroupEntity) {
        viewModelScope.launch { repo.deleteCustomerGroup(group) }
    }

    fun applyCustomerGroup(group: CustomerGroupEntity) {
        _selectedCustomerIds.value = group.memberIds()
        postMessage(
            if (settings.value.languageCode != "en")
                "تم تحديد ${group.memberIds().size} عميل من مجموعة ${group.name}"
            else
                "Selected ${group.memberIds().size} customers from ${group.name}"
        )
    }

    // Batch SMS System (<= 20 per batch, fresh live DB lookup, Pause/Resume/Retry)
    fun createSmsBatch(
        name: String,
        recipientIds: List<Long>,
        templateBody: String,
        method: SmsMethod,
        onCreated: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.createSmsBatch(name, recipientIds, templateBody, method.name)
            _isBusy.value = false
            res.onSuccess { batchId ->
                postMessage(if (settings.value.languageCode != "en") "تم تجهيز دفعات الإرسال (بحد أقصى 20 لكل دفعة)" else "SMS batches prepared (max 20 per batch)")
                onCreated(batchId)
            }.onFailure { err ->
                postMessage(err.message ?: "Error preparing batches")
            }
        }
    }

    fun startOrResumeBatch(batchId: Long, markAsReminder: Boolean = false, allowResendProcessed: Boolean = false) {
        if (_activeSendingBatchId.value != null) {
            postMessage(if (settings.value.languageCode != "en") "توجد دفعة قيد الإرسال حالياً" else "Another batch is currently running")
            return
        }
        activeBatchJob = viewModelScope.launch {
            _activeSendingBatchId.value = batchId
            val batch = repo.getBatchById(batchId)
            if (batch == null) {
                _activeSendingBatchId.value = null
                return@launch
            }

            if (allowResendProcessed) {
                repo.resetFailedBatchItems(batchId, includeAlreadyProcessed = true)
            }
            repo.updateSmsBatch(batch.copy(status = BatchStatus.RUNNING.name))

            val items = repo.getBatchItemsOnce(batchId)
            val method = runCatching { SmsMethod.valueOf(batch.method) }.getOrDefault(SmsMethod.INTENT_APP)
            val currentSettings = repo.getSettings()
            val currencySymbol = currentCurrencySymbol()

            for (item in items) {
                if (_activeSendingBatchId.value != batchId) break
                // Never resend already processed items without explicit user authorization
                if (item.status != BatchItemStatus.PENDING.name) continue

                // Fetch live fresh customer balance right before sending
                val freshSummary = repo.getFreshCustomerSummary(item.customerId)
                if (freshSummary == null || freshSummary.customer.isOptedOutSms) {
                    repo.updateBatchItem(
                        item.copy(
                            status = BatchItemStatus.SKIPPED.name,
                            errorMessage = "Customer unavailable or opted out",
                            processedAtMillis = System.currentTimeMillis()
                        )
                    )
                    continue
                }
                val liveMessage = SmsTemplateEngine.renderMessage(
                    templateBody = batch.templateBody,
                    summary = freshSummary,
                    settings = currentSettings,
                    currencySymbol = currencySymbol
                )

                val sendRes = if (method == SmsMethod.WHATSAPP) {
                    smsService.openWhatsApp(
                        customerId = freshSummary.customer.id,
                        customerName = freshSummary.customer.fullName,
                        phone = freshSummary.customer.phone,
                        message = liveMessage,
                        category = if (markAsReminder) "REMINDER" else "BULK",
                        batchItemId = item.id
                    )
                } else {
                    smsService.openMessagingApp(
                        customerId = freshSummary.customer.id,
                        customerName = freshSummary.customer.fullName,
                        phone = freshSummary.customer.phone,
                        message = liveMessage,
                        category = if (markAsReminder) "REMINDER" else "BULK",
                        batchItemId = item.id
                    )
                }

                if (sendRes.isSuccess) {
                    val newStatus = BatchItemStatus.OPENED_APP
                    repo.updateBatchItem(
                        item.copy(
                            renderedMessage = liveMessage,
                            status = newStatus.name,
                            attemptCount = item.attemptCount + 1,
                            processedAtMillis = System.currentTimeMillis()
                        )
                    )
                    if (markAsReminder) {
                        repo.markReminderSent(
                            freshSummary.customer.id,
                            freshSummary.customer.dueDateMillis ?: System.currentTimeMillis()
                        )
                    }
                } else {
                    val err = sendRes.exceptionOrNull()?.message ?: "Send failed"
                    repo.updateBatchItem(
                        item.copy(
                            renderedMessage = liveMessage,
                            status = BatchItemStatus.FAILED.name,
                            errorMessage = err,
                            attemptCount = item.attemptCount + 1,
                            processedAtMillis = System.currentTimeMillis()
                        )
                    )
                    repo.logNotification(
                        type = NotificationType.SMS_FAILED,
                        title = "فشل إرسال SMS • ${freshSummary.customer.fullName}",
                        body = err,
                        targetRoute = "BATCH_SMS",
                        targetId = batchId
                    )
                }
                repo.refreshBatchCounters(batchId, keepPausedIfRunning = false)
                delay(180)
            }

            val wasPaused = _activeSendingBatchId.value != batchId
            repo.refreshBatchCounters(batchId, keepPausedIfRunning = wasPaused)
            if (!wasPaused) {
                val updated = repo.getBatchById(batchId)
                if (updated != null) {
                    repo.logNotification(
                        type = NotificationType.SMS_SENT_RESULT,
                        title = "نتيجة دفعة الرسائل • ${updated.name}",
                        body = "Sent/Opened: ${updated.sentCount} | Failed: ${updated.failedCount}",
                        targetRoute = "BATCH_SMS",
                        targetId = batchId
                    )
                }
            }
            _activeSendingBatchId.value = null
        }
    }

    fun pauseBatchSending(batchId: Long) {
        if (_activeSendingBatchId.value == batchId) {
            _activeSendingBatchId.value = null
            activeBatchJob?.cancel()
            activeBatchJob = null
        }
        viewModelScope.launch {
            val batch = repo.getBatchById(batchId) ?: return@launch
            repo.updateSmsBatch(batch.copy(status = BatchStatus.PAUSED.name))
            postMessage(if (settings.value.languageCode != "en") "تم إيقاف الدفعة مؤقتاً" else "Batch sending paused")
        }
    }

    fun retryFailedBatchItems(batchId: Long) {
        viewModelScope.launch {
            repo.resetFailedBatchItems(batchId, includeAlreadyProcessed = false)
            startOrResumeBatch(batchId)
        }
    }

    // Scheduled Messages & Incoming Logs
    fun scheduleSmsMessage(customer: CustomerSummary, messageBody: String, scheduledAtMillis: Long, category: String = "REMINDER") {
        viewModelScope.launch {
            val fresh = repo.getFreshCustomerSummary(customer.customer.id) ?: customer
            val freshMsg = SmsTemplateEngine.renderMessage(messageBody, fresh, settings.value, currentCurrencySymbol())
            repo.saveScheduledMessage(
                ScheduledMessageEntity(
                    customerId = fresh.customer.id,
                    customerName = fresh.customer.fullName,
                    phoneNumber = fresh.customer.phone,
                    messageBody = freshMsg,
                    scheduledAtMillis = scheduledAtMillis,
                    category = category
                )
            )
            postMessage(if (settings.value.languageCode != "en") "تمت جدولة الرسالة" else "Message scheduled")
        }
    }

    fun deleteScheduledMessage(msg: ScheduledMessageEntity) {
        viewModelScope.launch { repo.deleteScheduledMessage(msg) }
    }

    fun dispatchScheduledMessage(msg: ScheduledMessageEntity, method: SmsMethod) {
        viewModelScope.launch {
            val s = settings.value
            val result = if (method == SmsMethod.WHATSAPP) {
                smsService.openWhatsApp(
                    customerId = msg.customerId,
                    customerName = msg.customerName,
                    phone = msg.phoneNumber,
                    message = msg.messageBody,
                    category = msg.category
                )
            } else {
                smsService.openMessagingApp(
                    customerId = msg.customerId,
                    customerName = msg.customerName,
                    phone = msg.phoneNumber,
                    message = msg.messageBody,
                    category = msg.category
                )
            }
            if (result.isSuccess) {
                val newStatus = "OPENED_APP"
                repo.updateScheduledMessageStatus(msg, newStatus)
                postMessage(
                    if (s.languageCode != "en") {
                        if (method == SmsMethod.WHATSAPP) "تم فتح واتساب لإرسال الرسالة المجدولة" else "تم فتح تطبيق الرسائل"
                    } else {
                        if (method == SmsMethod.WHATSAPP) "WhatsApp opened for scheduled message" else "Messaging app opened"
                    }
                )
            } else {
                repo.updateScheduledMessageStatus(msg, "FAILED")
                postMessage(result.exceptionOrNull()?.message ?: "Messaging dispatch failed")
            }
        }
    }

    fun logIncomingSms(phoneNumber: String, customerName: String, body: String, customerId: Long? = null) {
        if (phoneNumber.isBlank() || body.isBlank()) return
        viewModelScope.launch {
            repo.logIncomingSms(phoneNumber, customerName.ifBlank { phoneNumber }, body, customerId)
            postMessage(if (settings.value.languageCode != "en") "تم تسجيل الرسالة الواردة" else "Incoming SMS recorded")
        }
    }

    // Notifications Management
    fun markNotificationRead(id: Long) { viewModelScope.launch { repo.markNotificationRead(id) } }
    fun markAllNotificationsRead() { viewModelScope.launch { repo.markAllNotificationsRead() } }
    fun deleteOldNotifications(days: Int = 7) {
        viewModelScope.launch {
            repo.deleteOldNotifications(days)
            postMessage(if (settings.value.languageCode != "en") "تم حذف الإشعارات القديمة" else "Old notifications deleted")
        }
    }
    fun clearAllNotifications() { viewModelScope.launch { repo.clearAllNotifications() } }
    fun updateNotificationPreference(pref: NotificationPreferenceEntity) {
        viewModelScope.launch { repo.updateNotificationPreference(pref) }
    }
    fun sendTestNotification() {
        viewModelScope.launch {
            val s = settings.value
            val isAr = s.languageCode != "en"
            val title = if (isAr) "إشعار تجريبي - دفتر الحسابات" else "Test Notification - Smart Ledger"
            val body = if (isAr) "الإشعارات مفعلة وتعمل بشكل سليم." else "Notifications are active and configured properly."
            repo.logNotification(NotificationType.UPCOMING_REMINDER, title, body, targetRoute = "NOTIFICATIONS")
            val pref = notificationPreferences.value.firstOrNull { it.type == NotificationType.UPCOMING_REMINDER.name }
            NotificationHelper.showTypedNotification(app, NotificationType.UPCOMING_REMINDER, title, body, pref, s, targetRoute = "NOTIFICATIONS")
            postMessage(if (isAr) "تم إرسال إشعار تجريبي" else "Test notification sent")
        }
    }

    fun clearTechnicalErrors() {
        viewModelScope.launch { repo.clearTechnicalErrors() }
    }

    // Customer actions
    suspend fun findSimilarCustomers(name: String, phone: String, excludeId: Long? = null): List<CustomerEntity> =
        repo.findSimilarCustomers(name, phone, excludeId)

    fun addCustomer(customer: CustomerEntity, openingBalance: Double, onSuccess: (Long) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.addCustomer(customer, openingBalance, settings.value.defaultCurrencyCode)
            _isBusy.value = false
            res.onSuccess { id ->
                postMessage(if (settings.value.languageCode != "en") "تم حفظ العميل بنجاح" else "Customer saved")
                onSuccess(id)
            }.onFailure { err ->
                postMessage(err.message ?: "Error saving customer")
            }
        }
    }

    fun updateCustomer(customer: CustomerEntity, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repo.updateCustomer(customer)
            _isBusy.value = false
            res.onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم تحديث بيانات العميل" else "Customer updated")
                onSuccess()
            }.onFailure { err ->
                postMessage(err.message ?: "Error updating customer")
            }
        }
    }

    fun setCustomerArchived(customerId: Long, archived: Boolean) {
        viewModelScope.launch {
            repo.setCustomerArchived(customerId, archived)
            postMessage(
                if (settings.value.languageCode != "en") {
                    if (archived) "تمت أرشفة العميل مع حفظ كافة معاملاته" else "تمت استعادة العميل"
                } else {
                    if (archived) "Customer archived (records preserved)" else "Customer restored"
                }
            )
        }
    }

    // Accounting actions
    fun recordDebt(
        customerId: Long,
        amount: Double,
        dateMillis: Long,
        dueDateMillis: Long?,
        description: String,
        notes: String,
        accountId: Long?,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            val res = repo.recordDebt(
                customerId = customerId,
                amount = amount,
                dateMillis = dateMillis,
                dueDateMillis = dueDateMillis,
                description = description,
                notes = notes,
                currencyCode = settings.value.defaultCurrencyCode,
                accountId = accountId
            )
            _isBusy.value = false
            res.onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم تسجيل الدين بنجاح" else "Debt recorded")
                onSuccess()
            }.onFailure { err ->
                postMessage(err.message ?: "Error recording debt")
            }
        }
    }

    fun recordPayment(
        customerId: Long,
        amount: Double,
        dateMillis: Long,
        paymentMethod: String,
        referenceNumber: String,
        notes: String,
        accountId: Long?,
        issueReceiptBond: Boolean = false,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            val res = repo.recordPayment(
                customerId = customerId,
                amount = amount,
                dateMillis = dateMillis,
                paymentMethod = paymentMethod,
                referenceNumber = referenceNumber,
                notes = notes,
                currencyCode = settings.value.defaultCurrencyCode,
                accountId = accountId,
                issueReceiptBond = issueReceiptBond
            )
            _isBusy.value = false
            res.onSuccess {
                val msg = if (settings.value.languageCode != "en") {
                    if (issueReceiptBond) "تم تسجيل الدفعة وإصدار سند قبض رسمي بنجاح" else "تم تسجيل الدفعة بنجاح"
                } else {
                    if (issueReceiptBond) "Payment recorded & official receipt bond issued" else "Payment recorded"
                }
                postMessage(msg)
                onSuccess()
            }.onFailure { err ->
                postMessage(err.message ?: "Error recording payment")
            }
        }
    }

    // Transfers
    fun addTransfer(transfer: TransferEntity, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val res = repo.addTransfer(transfer)
            res.onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم تسجيل الحوالة كمعلقة" else "Transfer recorded as pending")
                onSuccess()
            }.onFailure { err ->
                postMessage(err.message ?: "Transfer error")
            }
        }
    }

    fun confirmTransferAsPayment(transfer: TransferEntity, customerId: Long, accountId: Long?) {
        viewModelScope.launch {
            val res = repo.confirmTransferAsPayment(transfer, customerId, accountId)
            res.onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم تأكيد الحوالة وتحويلها لدفعة" else "Transfer confirmed and converted to payment")
            }.onFailure { err ->
                postMessage(err.message ?: "Confirmation error")
            }
        }
    }

    fun rejectTransfer(transfer: TransferEntity) {
        viewModelScope.launch {
            repo.rejectTransfer(transfer)
            postMessage(if (settings.value.languageCode != "en") "تم رفض الحوالة" else "Transfer rejected")
        }
    }

    // Accounts, Currencies, Products, Inventory, Invoices, Vouchers, Expenses/Income
    fun saveAccount(account: AccountEntity) {
        viewModelScope.launch {
            repo.saveAccount(account)
            postMessage(if (settings.value.languageCode != "en") "تم حفظ الحساب" else "Account saved")
        }
    }

    fun saveCurrency(currency: CurrencyEntity) {
        viewModelScope.launch {
            repo.saveCurrency(currency)
            postMessage(if (settings.value.languageCode != "en") "تم حفظ العملة" else "Currency saved")
        }
    }

    fun saveSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            repo.saveSupplier(supplier)
            postMessage(if (settings.value.languageCode != "en") "تم حفظ المورد بنجاح" else "Supplier saved")
        }
    }

    fun deleteSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            repo.deleteSupplier(supplier)
            postMessage(if (settings.value.languageCode != "en") "تم حذف المورد" else "Supplier deleted")
        }
    }

    fun saveProduct(product: ProductEntity) {
        viewModelScope.launch {
            repo.saveProduct(product)
            postMessage(if (settings.value.languageCode != "en") "تم حفظ الصنف بنجاح" else "Item saved")
        }
    }

    fun deleteProduct(product: ProductEntity) {
        viewModelScope.launch {
            repo.deleteProduct(product)
            postMessage(if (settings.value.languageCode != "en") "تم حذف الصنف" else "Item deleted")
        }
    }

    fun adjustInventory(productId: Long, type: String, qty: Double, cost: Double, reason: String) {
        viewModelScope.launch {
            repo.adjustInventory(productId, type, qty, cost, reason)
                .onSuccess { postMessage(if (settings.value.languageCode != "en") "تم تحديث المخزون" else "Inventory updated") }
                .onFailure { postMessage(it.message ?: "Error") }
        }
    }

    fun createInvoice(
        customerId: Long?,
        customerName: String,
        items: List<InvoiceLineItem>,
        discount: Double,
        tax: Double,
        paidAmount: Double,
        dueDateMillis: Long?,
        notes: String,
        accountId: Long? = null,
        sendSms: Boolean = true,
        dateMillis: Long = System.currentTimeMillis(),
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val res = repo.createInvoice(
                customerId = customerId,
                customerName = customerName,
                items = items,
                discount = discount,
                tax = tax,
                paidAmount = paidAmount,
                currencyCode = settings.value.defaultCurrencyCode,
                dueDateMillis = dueDateMillis,
                notes = notes,
                accountId = accountId,
                dateMillis = dateMillis
            )
            res.onSuccess { invoiceId ->
                var smsFeedback = ""
                if (sendSms && customerId != null) {
                    smsFeedback = dispatchInvoiceSmsInternal(invoiceId, customerId)
                }
                val baseMsg = if (settings.value.languageCode != "en") "تم إنشاء الفاتورة بنجاح" else "Invoice created"
                postMessage(if (smsFeedback.isNotBlank()) "$baseMsg • $smsFeedback" else baseMsg)
                onSuccess()
            }.onFailure {
                postMessage(it.message ?: "Invoice error")
            }
        }
    }

    fun updateInvoice(
        invoiceId: Long,
        customerId: Long?,
        customerName: String,
        items: List<InvoiceLineItem>,
        discount: Double,
        tax: Double,
        paidAmount: Double,
        dueDateMillis: Long?,
        notes: String,
        accountId: Long? = null,
        sendSms: Boolean = false,
        dateMillis: Long? = null,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val res = repo.updateInvoice(
                invoiceId = invoiceId,
                customerId = customerId,
                customerName = customerName,
                items = items,
                discount = discount,
                tax = tax,
                paidAmount = paidAmount,
                currencyCode = settings.value.defaultCurrencyCode,
                dueDateMillis = dueDateMillis,
                notes = notes,
                accountId = accountId,
                dateMillis = dateMillis
            )
            res.onSuccess { updatedId ->
                var smsFeedback = ""
                if (sendSms && customerId != null) {
                    smsFeedback = dispatchInvoiceSmsInternal(updatedId, customerId)
                }
                val baseMsg = if (settings.value.languageCode != "en") "تم تحديث الفاتورة وتعديل الرصيد بنجاح" else "Invoice updated and balance recalculated"
                postMessage(if (smsFeedback.isNotBlank()) "$baseMsg • $smsFeedback" else baseMsg)
                onSuccess()
            }.onFailure {
                postMessage(it.message ?: "Error updating invoice")
            }
        }
    }

    fun deleteInvoice(invoiceId: Long) {
        viewModelScope.launch {
            repo.deleteInvoice(invoiceId)
                .onSuccess {
                    postMessage(if (settings.value.languageCode != "en") "تم حذف الفاتورة واسترجاع المخزون والرصيد" else "Invoice deleted; stock & balance restored")
                }
                .onFailure { postMessage(it.message ?: "Error deleting invoice") }
        }
    }

    fun sendInvoiceSms(invoiceId: Long) {
        viewModelScope.launch {
            val inv = repo.getInvoiceById(invoiceId)
            val isAr = settings.value.languageCode != "en"
            if (inv == null || inv.customerId == null) {
                postMessage(if (isAr) "الفاتورة غير مرتبطة بعميل مسجل" else "Invoice has no linked customer")
                return@launch
            }
            val msg = dispatchInvoiceSmsInternal(invoiceId, inv.customerId)
            if (msg.isNotBlank()) postMessage(msg)
        }
    }

    private suspend fun dispatchInvoiceSmsInternal(invoiceId: Long, customerId: Long): String {
        val s = repo.getSettings()
        val isAr = s.languageCode != "en"
        val inv = repo.getInvoiceById(invoiceId) ?: return ""
        val freshSummary = repo.getFreshCustomerSummary(customerId) ?: return ""
        if (freshSummary.customer.isOptedOutSms) {
            return if (isAr) "العميل ألغى رسائل SMS" else "Customer opted out of SMS"
        }
        if (!Formatters.isValidPhone(freshSummary.customer.phone)) {
            return if (isAr) "رقم هاتف العميل غير صالح للرسالة" else "Invalid customer phone for SMS"
        }
        val invoiceTpl = smsTemplates.value.firstOrNull { it.category == "INVOICE" }?.body
        val body = SmsTemplateEngine.renderInvoiceSms(
            invoice = inv,
            summary = freshSummary,
            settings = s,
            currencySymbol = currentCurrencySymbol(),
            customTemplate = invoiceTpl
        )
        val useWhatsApp = s.defaultSmsMethod == SmsMethod.WHATSAPP.name
        val res = if (useWhatsApp) {
            smsService.openWhatsApp(
                customerId = freshSummary.customer.id,
                customerName = freshSummary.customer.fullName,
                phone = freshSummary.customer.phone,
                message = body,
                category = "INVOICE"
            )
        } else {
            smsService.openMessagingApp(
                customerId = freshSummary.customer.id,
                customerName = freshSummary.customer.fullName,
                phone = freshSummary.customer.phone,
                message = body,
                category = "INVOICE"
            )
        }
        return res.fold(
            onSuccess = {
                if (useWhatsApp) {
                    if (isAr) "تم فتح واتساب برسالة الفاتورة والرصيد المستحق" else "Opened WhatsApp with invoice & total balance"
                } else {
                    if (isAr) "تم تجهيز رسالة الفاتورة والرصيد في تطبيق الرسائل" else "Prepared invoice & balance SMS in Messaging App"
                }
            },
            onFailure = { err ->
                err.message ?: (if (isAr) "تعذر فتح تطبيق المراسلة" else "Messaging launch failed")
            }
        )
    }

    fun editCustomerBalance(
        customerId: Long,
        newTargetBalance: Double,
        reason: String,
        notes: String = "",
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.editCustomerBalance(
                customerId = customerId,
                newTargetBalance = newTargetBalance,
                reason = reason,
                notes = notes,
                currencyCode = settings.value.defaultCurrencyCode
            ).onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم تعديل رصيد العميل بنجاح" else "Customer balance updated")
                onSuccess()
            }.onFailure { err ->
                postMessage(err.message ?: "Error updating balance")
            }
        }
    }

    fun recordBalanceAdjustment(
        customerId: Long,
        amount: Double,
        isDebit: Boolean,
        reason: String,
        notes: String = "",
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.recordBalanceAdjustment(
                customerId = customerId,
                amount = amount,
                isDebit = isDebit,
                reason = reason,
                notes = notes,
                currencyCode = settings.value.defaultCurrencyCode
            ).onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم تسجيل تسوية الرصيد" else "Balance adjustment recorded")
                onSuccess()
            }.onFailure { err ->
                postMessage(err.message ?: "Error adjusting balance")
            }
        }
    }

    fun editTransaction(
        txId: Long,
        newAmount: Double,
        newDateMillis: Long,
        newDescription: String,
        newNotes: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.editTransaction(txId, newAmount, newDateMillis, newDescription, newNotes)
                .onSuccess {
                    postMessage(if (settings.value.languageCode != "en") "تم تعديل المعاملة وإعادة احتساب الرصيد" else "Transaction updated & balance recalculated")
                    onSuccess()
                }
                .onFailure { postMessage(it.message ?: "Error editing transaction") }
        }
    }

    fun deleteTransaction(txId: Long) {
        viewModelScope.launch {
            repo.deleteTransaction(txId)
                .onSuccess { postMessage(if (settings.value.languageCode != "en") "تم حذف المعاملة وتحديث الرصيد" else "Transaction deleted & balance updated") }
                .onFailure { postMessage(it.message ?: "Error deleting transaction") }
        }
    }

    fun transferBetweenAccounts(
        fromAccountId: Long,
        toAccountId: Long,
        amount: Double,
        notes: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.transferBetweenAccounts(fromAccountId, toAccountId, amount, notes)
                .onSuccess {
                    postMessage(if (settings.value.languageCode != "en") "تم التحويل بين الحسابات بنجاح" else "Account transfer completed")
                    onSuccess()
                }
                .onFailure { postMessage(it.message ?: "Transfer error") }
        }
    }

    fun createVoucher(
        type: String,
        partyName: String,
        customerId: Long?,
        accountId: Long?,
        amount: Double,
        method: String,
        description: String,
        notes: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            repo.createVoucher(
                type = type,
                partyName = partyName,
                customerId = customerId,
                accountId = accountId,
                amount = amount,
                currencyCode = settings.value.defaultCurrencyCode,
                paymentMethod = method,
                description = description,
                notes = notes
            ).onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم حفظ السند بنجاح" else "Voucher saved")
                onSuccess()
            }.onFailure {
                postMessage(it.message ?: "Voucher error")
            }
        }
    }

    fun saveExpenseIncome(item: ExpenseIncomeEntity) {
        viewModelScope.launch {
            repo.saveExpenseIncomeWithBudgetCheck(item)
                .onSuccess { (_, alert) ->
                    if (alert != null) {
                        val s = settings.value
                        val pref = notificationPreferences.value.firstOrNull { it.type == alert.notificationType.name }
                        NotificationHelper.showTypedNotification(
                            context = app,
                            type = alert.notificationType,
                            title = alert.title,
                            body = alert.body,
                            preference = pref,
                            settings = s,
                            targetRoute = "SETTINGS"
                        )
                        postMessage("${alert.title}: ${alert.body}")
                    } else {
                        postMessage(if (settings.value.languageCode != "en") "تم الحفظ بنجاح" else "Saved")
                    }
                }
                .onFailure { postMessage(it.message ?: "Error") }
        }
    }

    fun saveCategoryBudget(
        categoryName: String,
        monthlyLimit: Double,
        warningThresholdPct: Int,
        enabled: Boolean = true,
        existingId: Long = 0L,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.saveCategoryBudget(
                categoryName = categoryName,
                monthlyLimit = monthlyLimit,
                warningThresholdPct = warningThresholdPct,
                enabled = enabled,
                existingId = existingId
            ).onSuccess { (_, alert) ->
                if (alert != null) {
                    val s = settings.value
                    val pref = notificationPreferences.value.firstOrNull { it.type == alert.notificationType.name }
                    NotificationHelper.showTypedNotification(
                        context = app,
                        type = alert.notificationType,
                        title = alert.title,
                        body = alert.body,
                        preference = pref,
                        settings = s,
                        targetRoute = "SETTINGS"
                    )
                    postMessage(alert.title)
                } else {
                    postMessage(if (settings.value.languageCode != "en") "تم حفظ حد الإنفاق للفئة" else "Category spending limit saved")
                }
                onSaved()
            }.onFailure { postMessage(it.message ?: "Error saving budget limit") }
        }
    }

    fun deleteCategoryBudget(id: Long) {
        viewModelScope.launch {
            repo.deleteCategoryBudget(id)
            postMessage(if (settings.value.languageCode != "en") "تم حذف حد الإنفاق" else "Spending limit deleted")
        }
    }

    fun saveRecurringInvoice(
        title: String,
        customerId: Long?,
        customerName: String,
        dayOfMonth: Int,
        items: List<InvoiceLineItem>,
        discount: Double,
        tax: Double,
        notes: String,
        enabled: Boolean = true,
        existingId: Long = 0L,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repo.saveRecurringInvoice(
                title = title,
                customerId = customerId,
                customerName = customerName,
                dayOfMonth = dayOfMonth,
                items = items,
                discount = discount,
                tax = tax,
                notes = notes,
                currencyCode = settings.value.defaultCurrencyCode,
                enabled = enabled,
                existingId = existingId
            ).onSuccess {
                RecurringInvoiceWorker.schedulePeriodic(app, enabled = true)
                postMessage(if (settings.value.languageCode != "en") "تم حفظ جدول الفاتورة الشهرية" else "Monthly recurring invoice schedule saved")
                onSaved()
            }.onFailure { postMessage(it.message ?: "Error saving schedule") }
        }
    }

    fun toggleRecurringInvoice(id: Long, enabled: Boolean) {
        viewModelScope.launch { repo.toggleRecurringInvoice(id, enabled) }
    }

    fun deleteRecurringInvoice(id: Long) {
        viewModelScope.launch {
            repo.deleteRecurringInvoice(id)
            postMessage(if (settings.value.languageCode != "en") "تم حذف الجدول الشهري" else "Recurring schedule deleted")
        }
    }

    fun runRecurringInvoicesNow() {
        viewModelScope.launch {
            _isBusy.value = true
            val createdIds = withContext(Dispatchers.IO) { repo.processDueRecurringInvoices(System.currentTimeMillis()) }
            _isBusy.value = false
            RecurringInvoiceWorker.runImmediateCheck(app)
            val isAr = settings.value.languageCode != "en"
            postMessage(
                if (createdIds.isNotEmpty()) {
                    if (isAr) "تم إصدار ${createdIds.size} فاتورة دورية مستحقة" else "Generated ${createdIds.size} due recurring invoice(s)"
                } else {
                    if (isAr) "تم فحص الفواتير الدورية (لا توجد فواتير مستحقة الآن)" else "Recurring check finished (none due today)"
                }
            )
        }
    }

    fun deleteExpenseIncome(item: ExpenseIncomeEntity) {
        viewModelScope.launch {
            repo.deleteExpenseIncome(item)
            postMessage(if (settings.value.languageCode != "en") "تم حذف السجل" else "Record deleted")
        }
    }

    // Single SMS & Live-Balance Reminder Sending
    fun sendSmsToCustomer(
        summary: CustomerSummary,
        message: String,
        method: SmsMethod,
        markAsReminder: Boolean = false,
        reminderPhase: ReminderPhase = ReminderPhase.AFTER_DUE,
        templateToRenderFresh: String? = null
    ) {
        viewModelScope.launch {
            val s = repo.getSettings()
            val freshSummary = repo.getFreshCustomerSummary(summary.customer.id) ?: summary
            val finalMessage = if (templateToRenderFresh != null) {
                SmsTemplateEngine.renderMessage(templateToRenderFresh, freshSummary, s, currentCurrencySymbol())
            } else {
                message
            }

            if (markAsReminder) {
                val allowed = repo.canSendReminderNow(
                    freshSummary.customer.id,
                    s.minReminderIntervalHours,
                    s.maxReminderCount
                )
                if (!allowed) {
                    postMessage(
                        if (s.languageCode != "en")
                            "التذكير محظور (مسدد أو تجاوز الحد الأقصى أو ضمن فترة الحماية)"
                        else
                            "Reminder blocked (settled, max count reached, or cooldown active)"
                    )
                    return@launch
                }
            }

            val category = if (markAsReminder) "REMINDER" else "GENERAL"
            val result = if (method == SmsMethod.WHATSAPP) {
                smsService.openWhatsApp(freshSummary.customer.id, freshSummary.customer.fullName, freshSummary.customer.phone, finalMessage, category = category)
            } else {
                smsService.openMessagingApp(freshSummary.customer.id, freshSummary.customer.fullName, freshSummary.customer.phone, finalMessage, category = category)
            }

            result.onSuccess {
                if (markAsReminder) {
                    repo.markReminderSent(
                        freshSummary.customer.id,
                        freshSummary.customer.dueDateMillis ?: System.currentTimeMillis(),
                        phase = reminderPhase
                    )
                    refreshReminderEvaluations()
                }
                postMessage(
                    if (s.languageCode != "en") {
                        if (method == SmsMethod.WHATSAPP) "تم فتح واتساب لإرسال الرسالة" else "تم فتح تطبيق الرسائل"
                    } else {
                        if (method == SmsMethod.WHATSAPP) "WhatsApp opened for message" else "Messaging app opened"
                    }
                )
            }.onFailure { err ->
                postMessage(err.message ?: "Messaging error")
            }
        }
    }

    fun sendBulkDirectSms(items: List<Pair<CustomerSummary, String>>, markAsReminder: Boolean = false) {
        viewModelScope.launch {
            _isBusy.value = true
            var opened = 0
            var skippedCooldown = 0
            var failed = 0
            val s = repo.getSettings()
            val useWhatsApp = s.defaultSmsMethod == SmsMethod.WHATSAPP.name
            for ((summary, body) in items) {
                val fresh = repo.getFreshCustomerSummary(summary.customer.id) ?: summary
                if (markAsReminder && !repo.canSendReminderNow(fresh.customer.id, s.minReminderIntervalHours, s.maxReminderCount)) {
                    skippedCooldown++
                    continue
                }
                val res = if (useWhatsApp) {
                    smsService.openWhatsApp(
                        fresh.customer.id,
                        fresh.customer.fullName,
                        fresh.customer.phone,
                        body,
                        category = if (markAsReminder) "REMINDER" else "BULK"
                    )
                } else {
                    smsService.openMessagingApp(
                        fresh.customer.id,
                        fresh.customer.fullName,
                        fresh.customer.phone,
                        body,
                        category = if (markAsReminder) "REMINDER" else "BULK"
                    )
                }
                if (res.isSuccess) {
                    opened++
                    if (markAsReminder) {
                        repo.markReminderSent(fresh.customer.id, fresh.customer.dueDateMillis ?: System.currentTimeMillis())
                    }
                } else {
                    failed++
                }
            }
            _isBusy.value = false
            refreshReminderEvaluations()
            postMessage(
                if (settings.value.languageCode != "en")
                    "تم تجهيز الرسائل: فُتح $opened | فشل $failed | محمي $skippedCooldown"
                else
                    "Reminders prepared: Opened $opened | Failed $failed | Skipped $skippedCooldown"
            )
        }
    }

    fun saveSmsTemplate(template: SmsTemplateEntity) {
        viewModelScope.launch {
            repo.saveSmsTemplate(template)
            postMessage(if (settings.value.languageCode != "en") "تم حفظ القالب" else "Template saved")
        }
    }

    fun deleteSmsTemplate(template: SmsTemplateEntity) {
        viewModelScope.launch { repo.deleteSmsTemplate(template) }
    }

    fun setDefaultSmsTemplate(templateId: Long) {
        viewModelScope.launch { repo.setDefaultSmsTemplate(templateId) }
    }

    // DB Import
    fun inspectSqliteFile(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            _sqliteInspection.value = null
            _importPreview.value = null
            _lastImportReport.value = null
            _pdfManualReviewConfirmed.value = false
            _pendingBatchConflictReport.value = null
            _aiImportState.value = AiImportUiState.Idle
            val name = resolveFileName(app, uri)
            val res = withContext(Dispatchers.IO) { sqliteImporter.inspectDatabaseUri(uri, name) }
            _isBusy.value = false
            res.onSuccess { insp ->
                _sqliteInspection.value = insp
                if (!insp.integrityOk) {
                    postMessage(
                        if (settings.value.languageCode != "en")
                            "تحذير فحص السلامة: ${insp.integrityMessage}"
                        else
                            "SQLite integrity warning: ${insp.integrityMessage}"
                    )
                } else if (insp.deletedPreviousFilesCount > 0) {
                    postMessage(
                        if (settings.value.languageCode != "en")
                            "تم حذف ${insp.deletedPreviousFilesCount} ملف مستورد سابق وتجهيز قاعدة البيانات الجديدة"
                        else
                            "Deleted ${insp.deletedPreviousFilesCount} previously imported DB file(s)"
                    )
                }
                selectSqliteTable(insp.recommendedPrimaryTable)
            }.onFailure { err ->
                repo.logTechnicalError("inspectSqliteFile", err.message ?: "Invalid SQLite file", err.stackTraceToString())
                repo.logNotification(NotificationType.IMPORT_FAILED, "فشل استيراد قاعدة بيانات", err.message ?: "SQLite error", targetRoute = "IMPORT_LOGS")
                postMessage(err.message ?: "Invalid SQLite file")
            }
        }
    }

    private suspend fun publishPreviewWithValidation(preview: ImportPreviewResult) {
        _importPreview.value = preview
        val sqliteInsp = if (preview.fileType == "SQLITE") _sqliteInspection.value else null
        val allowReview = !preview.parsedRows.any { it.requiresManualReview && !it.isManuallyEditedInPreview } ||
            _pdfManualReviewConfirmed.value
        _schemaValidationReport.value = dataImportService.validateBeforeMerge(
            preview = preview,
            sqliteInspection = sqliteInsp,
            allowUneditedPdfReview = allowReview
        )
    }

    fun setImportMode(mode: ImportMode) {
        _importMode.value = mode
        if (mode == ImportMode.ADD_NEW) {
            _selectedReplaceBatchId.value = null
        } else if (_selectedReplaceBatchId.value.isNullOrBlank()) {
            _selectedReplaceBatchId.value = importBatches.value
                .firstOrNull { it.status == "ACTIVE" }
                ?.batchId
        }
        rebuildPreviewForBatchMode()
    }

    fun selectReplaceBatchId(batchId: String?) {
        _selectedReplaceBatchId.value = batchId
        rebuildPreviewForBatchMode()
    }

    private fun rebuildPreviewForBatchMode() {
        val current = _importPreview.value ?: return
        val targetId = if (_importMode.value == ImportMode.REPLACE_BATCH) _selectedReplaceBatchId.value else null
        viewModelScope.launch {
            val rebuilt = importEngine.buildPreview(
                fileName = current.fileName,
                fileType = current.fileType,
                availableTables = current.availableTables,
                selectedTable = current.selectedTable,
                columns = current.columns,
                rawRows = current.rawRows,
                columnMapping = current.columnMapping,
                rawExtractedText = current.rawExtractedText,
                sourceFileSha256 = current.sourceFileSha256,
                targetReplaceBatchId = targetId
            )
            publishPreviewWithValidation(rebuilt)
        }
    }

    fun setPdfManualReviewConfirmed(confirmed: Boolean) {
        _pdfManualReviewConfirmed.value = confirmed
        val current = _importPreview.value ?: return
        viewModelScope.launch {
            publishPreviewWithValidation(current)
        }
    }

    fun updateImportPreviewRow(editedRow: ParsedImportRow) {
        val current = _importPreview.value ?: return
        viewModelScope.launch {
            val updated = importEngine.updatePreviewRow(current, editedRow)
            if (updated.manualReviewCount == 0) {
                _pdfManualReviewConfirmed.value = true
            }
            publishPreviewWithValidation(updated)
        }
    }

    fun markAllPdfRowsReviewed() {
        val current = _importPreview.value ?: return
        viewModelScope.launch {
            _pdfManualReviewConfirmed.value = true
            publishPreviewWithValidation(importEngine.markAllPreviewRowsReviewed(current))
        }
    }

    fun selectSqliteTable(tableName: String) {
        val insp = _sqliteInspection.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = dataImportService.buildSqliteTablePreview(insp, tableName)
            res.onSuccess { preview ->
                publishPreviewWithValidation(preview)
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to read table")
            }
            _isBusy.value = false
        }
    }

    fun importRelationalSqliteCombined() {
        val insp = _sqliteInspection.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = dataImportService.buildSqliteRelationalPreview(insp)
            res.onSuccess { preview ->
                publishPreviewWithValidation(preview)
                postMessage(
                    if (settings.value.languageCode != "en")
                        "تم ربط جداول العملاء والديون والمدفوعات (${preview.rawRows.size} صف)"
                    else
                        "Linked Customers, Debts & Payments (${preview.rawRows.size} rows)"
                )
            }.onFailure { err ->
                postMessage(err.message ?: "Unable to link tables relationally")
            }
            _isBusy.value = false
        }
    }

    // Excel / CSV / JSON / PDF / OCR Import
    fun inspectTabularFile(uri: Uri) {
        val name = resolveFileName(app, uri)
        val mime = runCatching { app.contentResolver.getType(uri).orEmpty().lowercase() }.getOrDefault("")
        val lower = name.lowercase()
        when {
            lower.endsWith(".pdf") || mime == "application/pdf" -> {
                inspectPdfFile(uri, name)
                return
            }
            lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".webp") || lower.endsWith(".bmp") || mime.startsWith("image/") -> {
                inspectOcrImageFile(uri, name)
                return
            }
        }

        viewModelScope.launch {
            _isBusy.value = true
            _importPreview.value = null
            _schemaValidationReport.value = null
            _lastImportReport.value = null
            _pdfManualReviewConfirmed.value = false
            _pendingBatchConflictReport.value = null
            _aiImportState.value = AiImportUiState.Idle
            val res = dataImportService.inspectTabularUri(uri, name)
            res.onSuccess { (parsed, preview) ->
                _tabularParseResult.value = parsed
                publishPreviewWithValidation(preview)
            }.onFailure { err ->
                repo.logTechnicalError("inspectTabularFile", err.message ?: "Tabular import error", err.stackTraceToString())
                repo.logNotification(NotificationType.IMPORT_FAILED, "فشل استيراد ملف البيانات", err.message ?: "Import error", targetRoute = "IMPORT_LOGS")
                postMessage(err.message ?: "Failed to parse file")
            }
            _isBusy.value = false
        }
    }

    fun selectTabularSection(sectionName: String) {
        val currentParsed = _tabularParseResult.value ?: return
        val bytes = currentParsed.rawBytes ?: return
        val targetId = if (_importMode.value == ImportMode.REPLACE_BATCH) _selectedReplaceBatchId.value else null
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) {
                tabularCodec.parseBytes(bytes, currentParsed.fileName, currentParsed.fileName.lowercase(), sectionName)
            }
            res.onSuccess { parsed ->
                _tabularParseResult.value = parsed
                val mapping = importEngine.autoMapColumns(parsed.columns)
                val preview = importEngine.buildPreview(
                    fileName = parsed.fileName,
                    fileType = parsed.fileType,
                    availableTables = parsed.availableSections,
                    selectedTable = parsed.selectedSection,
                    columns = parsed.columns,
                    rawRows = parsed.rows,
                    columnMapping = mapping,
                    rawExtractedText = parsed.rawText,
                    sourceFileSha256 = parsed.fileSha256,
                    targetReplaceBatchId = targetId
                )
                publishPreviewWithValidation(preview)
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to load section")
            }
            _isBusy.value = false
        }
    }

    fun inspectPdfFile(uri: Uri, resolvedName: String? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            _importPreview.value = null
            _schemaValidationReport.value = null
            _lastImportReport.value = null
            _pdfManualReviewConfirmed.value = false
            _pendingBatchConflictReport.value = null
            _aiImportState.value = AiImportUiState.Idle
            val name = resolvedName ?: resolveFileName(app, uri)
            val res = dataImportService.inspectPdfUri(uri, name)
            res.onSuccess { (doc, preview) ->
                lastDocumentPreviewBitmap = doc.previewBitmap
                publishPreviewWithValidation(preview)
                enhanceDocumentPreviewWithAi(doc.fileName, doc.fileType, doc.rawText, doc.previewBitmap, doc.fileSha256)
            }.onFailure { err ->
                repo.logTechnicalError("inspectPdfFile", err.message ?: "PDF extraction error", err.stackTraceToString())
                repo.logNotification(NotificationType.IMPORT_FAILED, "فشل قراءة ملف PDF", err.message ?: "PDF error", targetRoute = "IMPORT_LOGS")
                postMessage(err.message ?: "Failed to extract PDF")
            }
            _isBusy.value = false
        }
    }

    fun inspectOcrImageFile(uri: Uri, resolvedName: String? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            _importPreview.value = null
            _schemaValidationReport.value = null
            _lastImportReport.value = null
            _pdfManualReviewConfirmed.value = false
            _pendingBatchConflictReport.value = null
            _aiImportState.value = AiImportUiState.Idle
            val name = resolvedName ?: resolveFileName(app, uri)
            val res = dataImportService.processOcrUriToPreview(uri, name)
            res.onSuccess { (ocr, preview) ->
                _ocrStructuredResult.value = ocr
                lastDocumentPreviewBitmap = ocr.previewBitmap
                publishPreviewWithValidation(preview)
                enhanceDocumentPreviewWithAi(ocr.sourceName, "OCR", ocr.rawText, ocr.previewBitmap, "")
            }.onFailure { err ->
                repo.logTechnicalError("inspectOcrImageFile", err.message ?: "OCR extraction error", err.stackTraceToString())
                repo.logNotification(NotificationType.IMPORT_FAILED, "فشل التعرف الضوئي OCR", err.message ?: "OCR error", targetRoute = "IMPORT_LOGS")
                postMessage(err.message ?: "OCR failed")
            }
            _isBusy.value = false
        }
    }

    // Dedicated Paper Invoice & Record OCR Scanner Module Actions
    fun createOcrCameraCaptureUri(): Uri = ocrModule.createCameraCaptureUri().first

    fun scanPaperDocumentUri(uri: Uri, resolvedName: String? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            _pdfManualReviewConfirmed.value = false
            _aiImportState.value = AiImportUiState.Idle
            val name = resolvedName ?: resolveFileName(app, uri)
            val res = ocrModule.processImageUri(uri, name)
            _isBusy.value = false
            res.onSuccess { ocr ->
                _ocrStructuredResult.value = ocr
                lastDocumentPreviewBitmap = ocr.previewBitmap
                val preview = dataImportService.buildPreviewFromOcr(ocr)
                publishPreviewWithValidation(preview)
            }.onFailure { err ->
                repo.logTechnicalError("scanPaperDocumentUri", err.message ?: "OCR scan error", err.stackTraceToString())
                postMessage(err.message ?: "OCR recognition failed")
            }
        }
    }

    fun updateOcrExtractedInvoice(updated: OcrExtractedInvoice) {
        val current = _ocrStructuredResult.value ?: return
        _ocrStructuredResult.value = current.copy(invoice = updated)
    }

    fun consumeInvoiceOcrDraft() {
        _pendingInvoiceOcrDraft.value = null
    }

    fun scanReceiptForNewInvoice(uri: Uri, resolvedName: String? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            val name = resolvedName ?: resolveFileName(app, uri)
            val res = ocrModule.processImageUri(uri, name)
            _isBusy.value = false
            res.onSuccess { ocr ->
                _ocrStructuredResult.value = ocr
                lastDocumentPreviewBitmap = ocr.previewBitmap
                prepareNewInvoiceFromOcr(ocr.invoice, ocr.confidenceNotes)
                val isAr = settings.value.languageCode != "en"
                val merchant = ocr.invoice.merchantName.ifBlank { ocr.invoice.partyName }.ifBlank { "—" }
                val totalStr = if (ocr.invoice.totalAmount > 0.0) {
                    Formatters.formatAmount(ocr.invoice.totalAmount, currentCurrencySymbol())
                } else "0"
                postMessage(
                    if (isAr) "تمت قراءة الإيصال وتعبئة الفاتورة: $merchant ($totalStr)"
                    else "Receipt scanned & invoice populated: $merchant ($totalStr)"
                )
            }.onFailure { err ->
                repo.logTechnicalError("scanReceiptForNewInvoice", err.message ?: "Receipt OCR error", err.stackTraceToString())
                postMessage(err.message ?: "Receipt OCR failed")
            }
        }
    }

    fun prepareNewInvoiceFromOcr(
        extracted: OcrExtractedInvoice,
        summaryText: String = ""
    ) {
        viewModelScope.launch {
            val isAr = settings.value.languageCode != "en"
            val effectiveMerchant = extracted.merchantName.trim()
                .ifBlank { extracted.partyName.trim() }
            val partyLookup = extracted.partyName.trim().ifBlank { effectiveMerchant }
            val matchedCustomer = withContext(Dispatchers.IO) {
                val matches = repo.findSimilarCustomers(partyLookup, extracted.phone)
                matches.firstOrNull()?.id
            }

            val draftTotal = when {
                extracted.totalAmount > 0.0 -> extracted.totalAmount
                extracted.items.isNotEmpty() -> (extracted.items.sumOf { it.lineTotal } - extracted.discount + extracted.tax).coerceAtLeast(0.0)
                else -> extracted.paidAmount
            }

            val draftItems = if (extracted.items.isNotEmpty()) {
                extracted.items.map { it.toInvoiceLineItem() }
            } else if (draftTotal > 0.0) {
                val computedUnit = (draftTotal + extracted.discount - extracted.tax).coerceAtLeast(draftTotal)
                val itemLabel = when {
                    effectiveMerchant.isNotBlank() && extracted.invoiceNumber.isNotBlank() ->
                        "$effectiveMerchant (#${extracted.invoiceNumber})"
                    effectiveMerchant.isNotBlank() ->
                        if (isAr) "مشتريات / فاتورة - $effectiveMerchant" else "Receipt - $effectiveMerchant"
                    extracted.invoiceNumber.isNotBlank() ->
                        if (isAr) "إيصال رقم #${extracted.invoiceNumber}" else "Receipt #${extracted.invoiceNumber}"
                    else -> if (isAr) "إيصال ممسوح ضوئياً" else "Scanned Receipt"
                }
                listOf(
                    InvoiceLineItem(
                        productId = null,
                        name = itemLabel,
                        quantity = 1.0,
                        unitPrice = computedUnit
                    )
                )
            } else {
                emptyList()
            }

            val combinedNotes = buildString {
                if (effectiveMerchant.isNotBlank()) {
                    append(if (isAr) "التاجر: $effectiveMerchant" else "Merchant: $effectiveMerchant")
                }
                if (extracted.invoiceNumber.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(if (isAr) "المرجع: #${extracted.invoiceNumber}" else "Ref #${extracted.invoiceNumber}")
                }
                if (extracted.notes.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append(extracted.notes)
                }
            }.trim()

            _pendingInvoiceOcrDraft.value = InvoiceOcrDraft(
                id = System.nanoTime(),
                merchantName = effectiveMerchant,
                matchedCustomerId = matchedCustomer,
                dateMillis = extracted.dateMillis,
                dueDateMillis = extracted.dueDateMillis,
                totalAmount = draftTotal,
                discount = extracted.discount,
                tax = extracted.tax,
                paidAmount = extracted.paidAmount,
                invoiceNumber = extracted.invoiceNumber,
                items = draftItems,
                notes = combinedNotes,
                summaryText = summaryText
            )
        }
    }

    fun saveOcrInvoiceToRoom(
        editedInvoice: OcrExtractedInvoice,
        existingCustomerId: Long?,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = dataImportService.saveOcrInvoiceToRoom(
                extracted = editedInvoice,
                existingCustomerId = existingCustomerId,
                currencyCode = settings.value.defaultCurrencyCode
            )
            _isBusy.value = false
            res.onSuccess { invId ->
                postMessage(
                    if (settings.value.languageCode != "en")
                        "تم حفظ الفاتورة #$invId من المسح الضوئي في قاعدة البيانات"
                    else
                        "Saved scanned invoice #$invId to Room ledger"
                )
                onSaved()
            }.onFailure { err ->
                postMessage(err.message ?: "Unable to save scanned invoice")
            }
        }
    }

    fun mergeOcrStructuredRowsToRoom(duplicateAction: DuplicateAction = DuplicateAction.UPDATE_EXISTING) {
        val ocr = _ocrStructuredResult.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val preview = dataImportService.buildPreviewFromOcr(ocr)
            publishPreviewWithValidation(preview)
            val (validation, report) = dataImportService.validateAndMergeWithRoom(
                preview = preview,
                defaultCurrencyCode = settings.value.defaultCurrencyCode,
                defaultDuplicateAction = duplicateAction
            )
            _schemaValidationReport.value = validation
            _lastImportReport.value = report
            _isBusy.value = false
            if (report.success) {
                postMessage(
                    if (settings.value.languageCode != "en")
                        "تم دمج سجلات OCR بنجاح: +${report.importedCustomers} عميل، +${report.importedTransactions} معاملة"
                    else
                        "Merged OCR data: +${report.importedCustomers} customers, +${report.importedTransactions} transactions"
                )
            } else {
                postMessage(validation.summary)
            }
        }
    }

    private fun enhanceDocumentPreviewWithAi(
        fileName: String,
        fileType: String,
        rawText: String,
        bitmap: Bitmap?,
        sourceFileSha256: String = ""
    ) {
        viewModelScope.launch {
            val isAr = settings.value.languageCode != "en"
            _aiImportState.value = AiImportUiState.Loading(
                if (isAr) "تحليل وتنظيم $fileType بالذكاء الاصطناعي..." else "Structuring $fileType with AI..."
            )
            val aiRes = aiAssistant.structureDocumentWithAi(fileName, fileType, rawText, bitmap)
            aiRes.onSuccess { (summary, tablePair) ->
                val (cols, rows) = tablePair
                val mapping = importEngine.autoMapColumns(cols)
                val targetId = if (_importMode.value == ImportMode.REPLACE_BATCH) _selectedReplaceBatchId.value else null
                val preview = importEngine.buildPreview(
                    fileName = fileName,
                    fileType = fileType,
                    availableTables = emptyList(),
                    selectedTable = "AI_STRUCTURED_$fileType",
                    columns = cols,
                    rawRows = rows,
                    columnMapping = mapping,
                    rawExtractedText = rawText,
                    sourceFileSha256 = sourceFileSha256,
                    targetReplaceBatchId = targetId
                )
                publishPreviewWithValidation(preview)
                _aiImportState.value = AiImportUiState.Success(summary)
            }.onFailure { err ->
                _aiImportState.value = AiImportUiState.Error(
                    err.localizedMessage ?: "AI structuring failed (showing offline extracted rows)"
                )
            }
        }
    }

    fun runAiAutoMapAndClassify() {
        val current = _importPreview.value ?: return
        viewModelScope.launch {
            val isAr = settings.value.languageCode != "en"
            _aiImportState.value = AiImportUiState.Loading(
                if (isAr) "تصنيف الجداول ومطابقة الأعمدة ذكياً..." else "AI classifying & mapping columns..."
            )
            val profiles = _sqliteInspection.value?.tableProfiles.orEmpty()
            val res = aiAssistant.classifyAndSuggestMapping(
                fileName = current.fileName,
                tableName = current.selectedTable,
                columns = current.columns,
                sampleRows = current.rawRows.take(5),
                sqliteProfiles = profiles
            )
            res.onSuccess { suggestion ->
                val mergedMap = current.columnMapping.toMutableMap().apply {
                    putAll(suggestion.mapping)
                }
                val targetId = if (_importMode.value == ImportMode.REPLACE_BATCH) _selectedReplaceBatchId.value else null
                val preview = importEngine.buildPreview(
                    fileName = current.fileName,
                    fileType = current.fileType,
                    availableTables = current.availableTables,
                    selectedTable = current.selectedTable,
                    columns = current.columns,
                    rawRows = current.rawRows,
                    columnMapping = mergedMap,
                    rawExtractedText = current.rawExtractedText,
                    sourceFileSha256 = current.sourceFileSha256,
                    targetReplaceBatchId = targetId
                )
                publishPreviewWithValidation(preview)
                val roleLabel = suggestion.detectedRole?.let {
                    if (isAr) it.labelAr else it.labelEn
                }.orEmpty()
                val msg = buildString {
                    if (roleLabel.isNotBlank()) append("$roleLabel • ")
                    append(suggestion.reasoning.ifBlank {
                        if (isAr) "تم تحديث مطابقة ${suggestion.mapping.size} أعمدة" else "Mapped ${suggestion.mapping.size} columns"
                    })
                }
                _aiImportState.value = AiImportUiState.Success(msg)
            }.onFailure { err ->
                _aiImportState.value = AiImportUiState.Error(
                    err.localizedMessage ?: "AI auto-mapping failed"
                )
            }
        }
    }

    fun runAiErrorCorrection() {
        val current = _importPreview.value ?: return
        viewModelScope.launch {
            val isAr = settings.value.languageCode != "en"
            val locallyCleaned = importEngine.applyLocalErrorCleanup(current)
            publishPreviewWithValidation(locallyCleaned)

            val rowsNeedingAi = locallyCleaned.parsedRows.filter {
                !it.isValid || it.phone.isBlank() ||
                    (it.amount == 0.0 && it.openingBalance == 0.0 && it.totalDebt == 0.0 && it.totalPayments == 0.0)
            }
            if (rowsNeedingAi.isEmpty()) {
                _aiImportState.value = AiImportUiState.Success(
                    if (isAr) "تم تصحيح ${locallyCleaned.aiCorrectedCount} سجل، جميع البيانات جاهزة للاستيراد"
                    else "Fixed ${locallyCleaned.aiCorrectedCount} record(s); all rows valid"
                )
                return@launch
            }

            _aiImportState.value = AiImportUiState.Loading(
                if (isAr) "إصلاح الأخطاء تلقائياً لـ ${rowsNeedingAi.size} سجل بالذكاء الاصطناعي..."
                else "AI repairing ${rowsNeedingAi.size} malformed record(s)..."
            )
            val res = aiAssistant.correctMalformedRows(rowsNeedingAi, locallyCleaned.rawRows)
            res.onSuccess { (summary, corrections) ->
                val merged = importEngine.applyAiCorrections(locallyCleaned, corrections)
                publishPreviewWithValidation(merged)
                _aiImportState.value = AiImportUiState.Success(
                    "$summary (${merged.aiCorrectedCount} fixed, ${merged.validCount}/${merged.parsedRows.size} valid)"
                )
            }.onFailure { err ->
                _aiImportState.value = AiImportUiState.Error(
                    err.localizedMessage ?: "AI error correction failed"
                )
            }
        }
    }

    fun dismissAiState() {
        _aiImportState.value = AiImportUiState.Idle
    }

    fun updateImportMapping(fieldKey: String, sourceColumn: String?) {
        val current = _importPreview.value ?: return
        val targetId = if (_importMode.value == ImportMode.REPLACE_BATCH) _selectedReplaceBatchId.value else null
        viewModelScope.launch {
            val newMap = current.columnMapping.toMutableMap()
            if (sourceColumn.isNullOrBlank()) newMap.remove(fieldKey) else newMap[fieldKey] = sourceColumn
            val preview = importEngine.buildPreview(
                fileName = current.fileName,
                fileType = current.fileType,
                availableTables = current.availableTables,
                selectedTable = current.selectedTable,
                columns = current.columns,
                rawRows = current.rawRows,
                columnMapping = newMap,
                rawExtractedText = current.rawExtractedText,
                sourceFileSha256 = current.sourceFileSha256,
                targetReplaceBatchId = targetId
            )
            publishPreviewWithValidation(preview)
        }
    }

    fun confirmExecuteImport(defaultDuplicateAction: DuplicateAction? = null) {
        executeImportWithProtectionCheck(defaultDuplicateAction)
    }

    fun executeImportWithProtectionCheck(defaultDuplicateAction: DuplicateAction? = null) {
        val current = _importPreview.value ?: return
        val isAr = settings.value.languageCode != "en"
        val mode = _importMode.value
        val targetBatchId = _selectedReplaceBatchId.value
        if (mode == ImportMode.REPLACE_BATCH && targetBatchId.isNullOrBlank()) {
            postMessage(
                if (isAr) "اختر دفعة استيراد سابقة لاستبدالها أو استخدم وضع الإضافة الجديدة"
                else "Select a prior import batch to replace or switch to Add New mode"
            )
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val sqliteInsp = if (current.fileType == "SQLITE") _sqliteInspection.value else null
            val allowReview = !current.parsedRows.any { it.requiresManualReview && !it.isManuallyEditedInPreview } ||
                _pdfManualReviewConfirmed.value
            val validation = dataImportService.validateBeforeMerge(
                preview = current,
                sqliteInspection = sqliteInsp,
                allowUneditedPdfReview = allowReview
            )
            _schemaValidationReport.value = validation
            if (!validation.isSafeToMerge) {
                _isBusy.value = false
                postMessage(validation.summary)
                return@launch
            }
            if (mode == ImportMode.REPLACE_BATCH && !targetBatchId.isNullOrBlank()) {
                val report = dataImportService.analyzeBatchProtection(targetBatchId, "REPLACE")
                pendingDuplicateActionForConfirm = defaultDuplicateAction
                _pendingBatchConflictReport.value = report
                _isBusy.value = false
                return@launch
            }
            executeValidatedImport(
                current = current,
                defaultDuplicateAction = defaultDuplicateAction,
                conflictResolution = BatchProtectionResolution.KEEP_PROTECTED_REPLACE_REST,
                userConfirmedBatchAction = true
            )
        }
    }

    fun resolveReplaceConflictAndExecute(resolution: BatchProtectionResolution) {
        val current = _importPreview.value
        val dupAction = pendingDuplicateActionForConfirm
        _pendingBatchConflictReport.value = null
        pendingDuplicateActionForConfirm = null
        if (resolution == BatchProtectionResolution.CANCEL || current == null) {
            postMessage(if (settings.value.languageCode != "en") "تم إلغاء استبدال الدفعة" else "Batch replacement cancelled")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            executeValidatedImport(
                current = current,
                defaultDuplicateAction = dupAction,
                conflictResolution = resolution,
                userConfirmedBatchAction = true
            )
        }
    }

    private suspend fun executeValidatedImport(
        current: ImportPreviewResult,
        defaultDuplicateAction: DuplicateAction?,
        conflictResolution: BatchProtectionResolution,
        userConfirmedBatchAction: Boolean
    ) {
        val sqliteInsp = if (current.fileType == "SQLITE") _sqliteInspection.value else null
        val allowReview = !current.parsedRows.any { it.requiresManualReview && !it.isManuallyEditedInPreview } ||
            _pdfManualReviewConfirmed.value
        val (validation, report) = dataImportService.validateAndMergeWithRoom(
            preview = current,
            defaultCurrencyCode = settings.value.defaultCurrencyCode,
            defaultDuplicateAction = defaultDuplicateAction,
            sqliteInspection = sqliteInsp,
            importMode = _importMode.value,
            targetReplaceBatchId = if (_importMode.value == ImportMode.REPLACE_BATCH) _selectedReplaceBatchId.value else null,
            conflictResolution = conflictResolution,
            allowUneditedPdfReview = allowReview,
            userConfirmedBatchAction = userConfirmedBatchAction
        )
        _schemaValidationReport.value = validation
        _lastImportReport.value = report
        _isBusy.value = false
        val isAr = settings.value.languageCode != "en"
        postMessage(
            if (!report.success) {
                report.errors.firstOrNull() ?: validation.summary
            } else if (isAr) {
                "اكتمل الاستيراد الموثق (${report.operationType}): +${report.importedCustomers} عميل، +${report.importedTransactions} معاملة"
            } else {
                "Verified ${report.operationType} complete: +${report.importedCustomers} customers, +${report.importedTransactions} transactions"
            }
        )
    }

    fun requestDeleteImportBatch(batchId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val report = dataImportService.analyzeBatchProtection(batchId, "DELETE")
            _pendingDeleteBatchId.value = batchId
            _pendingBatchConflictReport.value = report
            _isBusy.value = false
        }
    }

    fun dismissBatchActionDialog() {
        _pendingDeleteBatchId.value = null
        _pendingBatchConflictReport.value = null
        pendingDuplicateActionForConfirm = null
    }

    fun confirmDeleteImportBatch(
        batchId: String,
        resolution: BatchProtectionResolution = BatchProtectionResolution.KEEP_PROTECTED_REPLACE_REST
    ) {
        _pendingDeleteBatchId.value = null
        _pendingBatchConflictReport.value = null
        if (resolution == BatchProtectionResolution.CANCEL) {
            postMessage(if (settings.value.languageCode != "en") "تم إلغاء حذف الدفعة" else "Batch deletion cancelled")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = dataImportService.deleteImportBatchSafely(
                batchId = batchId,
                userConfirmed = true,
                resolution = resolution
            )
            _lastBatchDeletionResult.value = result
            _isBusy.value = false
            postMessage(result.message)
        }
    }

    fun clearImportState() {
        viewModelScope.launch(Dispatchers.IO) {
            sqliteImporter.clearPreviouslyImportedFiles()
        }
        _sqliteInspection.value = null
        _tabularParseResult.value = null
        _importPreview.value = null
        _schemaValidationReport.value = null
        _ocrStructuredResult.value = null
        _lastImportReport.value = null
        _pdfManualReviewConfirmed.value = false
        _pendingBatchConflictReport.value = null
        _pendingDeleteBatchId.value = null
        _aiImportState.value = AiImportUiState.Idle
        lastDocumentPreviewBitmap = null
    }

    // Excel / CSV Items Import
    fun inspectItemsExcelUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            _itemsImportPreview.value = null
            _lastItemsImportReport.value = null
            val name = resolveFileName(app, uri)
            val res = withContext(Dispatchers.IO) { tabularCodec.parseUri(uri, name) }
            _isBusy.value = false
            res.onSuccess { parsed ->
                _itemsExcelParseResult.value = parsed
                val mapping = itemsExcelImporter.autoMapColumns(parsed.columns)
                _itemsImportPreview.value = itemsExcelImporter.buildPreview(
                    fileName = parsed.fileName,
                    fileType = parsed.fileType,
                    availableSheets = parsed.availableSections,
                    selectedSheet = parsed.selectedSection,
                    columns = parsed.columns,
                    rawRows = parsed.rows,
                    columnMapping = mapping,
                    existingProducts = products.value
                )
            }.onFailure { err ->
                repo.logTechnicalError("inspectItemsExcelUri", err.message ?: "Failed to read Excel items file", err.stackTraceToString())
                postMessage(err.message ?: "Failed to parse Excel/CSV items file")
            }
        }
    }

    fun selectItemsExcelSheet(sheetName: String) {
        val prev = _itemsExcelParseResult.value ?: return
        val rawBytes = prev.rawBytes ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) {
                tabularCodec.parseBytes(rawBytes, prev.fileName, prev.fileName.lowercase(), sheetName)
            }
            _isBusy.value = false
            res.onSuccess { parsed ->
                _itemsExcelParseResult.value = parsed
                val mapping = itemsExcelImporter.autoMapColumns(parsed.columns)
                _itemsImportPreview.value = itemsExcelImporter.buildPreview(
                    fileName = parsed.fileName,
                    fileType = parsed.fileType,
                    availableSheets = parsed.availableSections,
                    selectedSheet = parsed.selectedSection,
                    columns = parsed.columns,
                    rawRows = parsed.rows,
                    columnMapping = mapping,
                    existingProducts = products.value
                )
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to load sheet")
            }
        }
    }

    fun updateItemsImportMapping(fieldKey: String, sourceColumn: String?) {
        val current = _itemsImportPreview.value ?: return
        val newMap = current.columnMapping.toMutableMap()
        if (sourceColumn.isNullOrBlank()) newMap.remove(fieldKey) else newMap[fieldKey] = sourceColumn
        _itemsImportPreview.value = itemsExcelImporter.buildPreview(
            fileName = current.fileName,
            fileType = current.fileType,
            availableSheets = current.availableSheets,
            selectedSheet = current.selectedSheet,
            columns = current.columns,
            rawRows = current.rawRows,
            columnMapping = newMap,
            existingProducts = products.value
        )
    }

    fun confirmExecuteItemsImport(
        duplicateAction: DuplicateAction,
        defaultSupplierId: Long? = null,
        autoCreateSuppliers: Boolean = true,
        importMode: ImportMode = ImportMode.ADD_NEW,
        targetReplaceBatchId: String? = null
    ) {
        val preview = _itemsImportPreview.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val backupRes = withContext(Dispatchers.IO) {
                backupManager.createAndVerifyPreOperationBackup("items_import")
            }
            if (backupRes.isFailure) {
                _isBusy.value = false
                postMessage(
                    if (settings.value.languageCode != "en")
                        "تعذر إنشاء النسخة الاحتياطية الموثقة قبل الاستيراد: ${backupRes.exceptionOrNull()?.message}"
                    else
                        "Aborted items import: verified pre-operation backup failed (${backupRes.exceptionOrNull()?.message})"
                )
                return@launch
            }
            val receipt = backupRes.getOrThrow()
            _lastVerifiedBackupReceipt.value = receipt
            val report = withContext(Dispatchers.IO) {
                repo.importProductsBatch(
                    preview = preview,
                    duplicateAction = duplicateAction,
                    defaultSupplierId = defaultSupplierId,
                    autoCreateSuppliers = autoCreateSuppliers,
                    importMode = importMode,
                    targetReplaceBatchId = targetReplaceBatchId,
                    backupReference = receipt.fileName,
                    fileSha256 = _itemsExcelParseResult.value?.fileSha256.orEmpty()
                )
            }
            _lastItemsImportReport.value = report
            _isBusy.value = false
            postMessage(
                if (settings.value.languageCode != "en")
                    "تم استيراد ${report.importedCount} صنف وتحديث ${report.updatedCount} صنف"
                else
                    "Imported ${report.importedCount} items & updated ${report.updatedCount} items"
            )
        }
    }

    fun exportItemsTemplateXlsx(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        itemsExcelImporter.writeSampleTemplateXlsx(tabularCodec, out)
                    } ?: error("Unable to open destination file")
                }
            }
            _isBusy.value = false
            res.onSuccess {
                postMessage(if (settings.value.languageCode != "en") "تم حفظ نموذج الأصناف بصيغة Excel" else "Sample Excel items template saved")
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to save template")
            }
        }
    }

    fun clearItemsImportState() {
        _itemsExcelParseResult.value = null
        _itemsImportPreview.value = null
        _lastItemsImportReport.value = null
    }

    // Backup & Restore
    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) { backupManager.exportBackupToUri(uri) }
            _isBusy.value = false
            res.onSuccess { prev ->
                _backupPreview.value = prev
                postMessage(if (settings.value.languageCode != "en") "تم إنشاء النسخة الاحتياطية بنجاح" else "Backup created successfully")
            }.onFailure { err ->
                postMessage(err.message ?: "Backup export failed")
            }
        }
    }

    fun inspectBackupUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            _lastRestoreResult.value = null
            val name = resolveFileName(app, uri)
            val res = withContext(Dispatchers.IO) { backupManager.inspectBackupFromUri(uri, name) }
            _isBusy.value = false
            res.onSuccess { preview ->
                _backupPreview.value = preview
            }.onFailure { err ->
                postMessage(err.message ?: "Invalid backup file")
            }
        }
    }

    fun confirmRestoreBackup() {
        val preview = _backupPreview.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val result = withContext(Dispatchers.IO) { backupManager.restoreFromPreview(preview) }
            _lastRestoreResult.value = result
            _isBusy.value = false
            postMessage(result.message)
        }
    }

    fun refreshLocalDailyBackups() {
        viewModelScope.launch {
            _localDailyBackups.value = withContext(Dispatchers.IO) { backupManager.listDailyLocalBackups() }
        }
    }

    fun inspectLocalDailyBackupFile(file: File) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) { backupManager.inspectBackupFile(file) }
            _isBusy.value = false
            res.onSuccess { prev ->
                _backupPreview.value = prev
                postMessage(if (settings.value.languageCode != "en") "تمت معاينة النسخة المحلية بنجاح" else "Local daily snapshot inspected")
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to inspect local backup")
            }
        }
    }

    fun updateBackupSyncAutomation(
        autoDaily: Boolean? = null,
        autoFirestore: Boolean? = null,
        autoDrive: Boolean? = null,
        wifiOnly: Boolean? = null,
        requireBiometricSensitive: Boolean? = null,
        requireBiometricDashboard: Boolean? = null
    ) {
        viewModelScope.launch {
            syncPrefsStore.updateBackupAutomation(
                autoDaily = autoDaily,
                autoFirestore = autoFirestore,
                autoDrive = autoDrive,
                wifiOnly = wifiOnly,
                requireBiometricSensitive = requireBiometricSensitive,
                requireBiometricDashboard = requireBiometricDashboard
            )
            val updated = syncPrefsStore.getSnapshot()
            DailyBackupSyncWorker.schedulePeriodic(app, updated.autoDailyBackupEnabled, updated.wifiOnlyCloudBackup)
        }
    }

    fun syncNowToFirestore() {
        val syncRepo = cloudSyncRepoOrNull()
        if (syncRepo == null) {
            postMessage(if (settings.value.languageCode != "en") "خدمة السحابة غير مهيأة" else "Firestore not initialized")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) { syncRepo.syncRoomToFirestore() }
            _isBusy.value = false
            res.onSuccess { summary ->
                syncPrefsStore.recordSyncTimestamps(
                    firestoreSyncMillis = summary.syncedAtMillis,
                    statusMessage = "Firestore: ${summary.syncedCustomers} customers, ${summary.syncedTransactions} tx synced"
                )
                postMessage(
                    if (settings.value.languageCode != "en")
                        "تمت مزامنة ${summary.syncedCustomers} عميل و ${summary.syncedTransactions} معاملة مع السحابة"
                    else
                        "Synced ${summary.syncedCustomers} customers & ${summary.syncedTransactions} transactions to Firestore"
                )
            }.onFailure { err ->
                syncPrefsStore.recordSyncTimestamps(statusMessage = err.message ?: "Firestore sync failed")
                postMessage(err.message ?: "Firestore sync failed")
            }
        }
    }

    fun restoreFromCloudBackup(backupId: String) {
        val syncRepo = cloudSyncRepoOrNull() ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) { syncRepo.restoreFromCloudBackup(backupId) }
            _isBusy.value = false
            res.onSuccess { result ->
                _lastRestoreResult.value = result
                postMessage(
                    if (settings.value.languageCode != "en")
                        "تمت استعادة ${result.customersRestored} عميل و ${result.transactionsRestored} معاملة من السحابة"
                    else
                        result.message
                )
            }.onFailure { err ->
                postMessage(err.message ?: "Cloud restore failed")
            }
        }
    }

    fun clearDriveConsentPrompt() {
        _driveConsentIntent.value = null
    }

    fun syncWithGoogleDrive(uploadBackup: Boolean = true, activity: Activity? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            val authState = googleDriveService.requestOrCheckDriveAuthorization(activity)
            when (authState) {
                is DriveAuthorizationState.NeedsConsent -> {
                    _isBusy.value = false
                    _driveConsentIntent.value = authState.pendingIntent
                }
                is DriveAuthorizationState.Authorized -> {
                    _driveConnected.value = true
                    executeDriveOperationsWithToken(authState.accessToken, uploadBackup)
                }
                is DriveAuthorizationState.Error -> {
                    _isBusy.value = false
                    syncPrefsStore.recordSyncTimestamps(statusMessage = authState.message)
                    postMessage(authState.message)
                }
            }
        }
    }

    fun onGoogleDriveConsentResult(data: Intent?, uploadBackup: Boolean = true, activity: Activity? = null) {
        _driveConsentIntent.value = null
        val tokenRes = googleDriveService.extractTokenFromConsentResult(activity, data)
        tokenRes.onSuccess { token ->
            _driveConnected.value = true
            viewModelScope.launch {
                _isBusy.value = true
                syncPrefsStore.updateBackupAutomation(autoDrive = true)
                val email = firebaseUser.value?.email.orEmpty()
                if (email.isNotBlank()) syncPrefsStore.recordSyncTimestamps(driveEmail = email)
                executeDriveOperationsWithToken(token, uploadBackup)
            }
        }.onFailure { err ->
            postMessage(err.message ?: "Google Drive authorization cancelled")
        }
    }

    private suspend fun executeDriveOperationsWithToken(accessToken: String, uploadBackup: Boolean) {
        val isArabic = settings.value.languageCode != "en"
        if (uploadBackup) {
            val (jsonText, payload) = withContext(Dispatchers.IO) { backupManager.buildBackupJson() }
            val stamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(payload.exportedAtMillis))
            val uploadRes = googleDriveService.uploadOrUpdateBackup(
                accessToken = accessToken,
                fileName = com.example.backup.BackupManager.DEFAULT_BACKUP_FILENAME,
                jsonContent = jsonText
            )
            googleDriveService.uploadOrUpdateBackup(
                accessToken = accessToken,
                fileName = "SmartLedger-daily-$stamp.json",
                jsonContent = jsonText
            )
            uploadRes.onSuccess {
                syncPrefsStore.recordSyncTimestamps(
                    driveSyncMillis = System.currentTimeMillis(),
                    statusMessage = "Google Drive synced: ${it.name}"
                )
                repo.logBackupHistory(
                    fileName = "gdrive/${it.name}",
                    action = "DRIVE_SYNC",
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    status = "SUCCESS",
                    message = "Uploaded to Google Drive AppData"
                )
                postMessage(if (isArabic) "تم رفع النسخة الاحتياطية إلى Google Drive بنجاح" else "Uploaded backup to Google Drive")
            }.onFailure { err ->
                syncPrefsStore.recordSyncTimestamps(statusMessage = err.message ?: "Drive upload failed")
                postMessage(err.message ?: "Google Drive upload failed")
            }
        }
        val listRes = googleDriveService.listBackups(accessToken)
        listRes.onSuccess { files -> _driveBackupFiles.value = files }
        _isBusy.value = false
    }

    fun restoreFromGoogleDriveFile(file: DriveBackupFile, activity: Activity? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val authState = googleDriveService.requestOrCheckDriveAuthorization(activity)) {
                is DriveAuthorizationState.NeedsConsent -> {
                    _isBusy.value = false
                    _driveConsentIntent.value = authState.pendingIntent
                }
                is DriveAuthorizationState.Authorized -> {
                    _driveConnected.value = true
                    val jsonRes = googleDriveService.downloadBackupJson(authState.accessToken, file.id)
                    jsonRes.onSuccess { jsonText ->
                        val previewRes = withContext(Dispatchers.IO) {
                            backupManager.inspectBackupFromJson(jsonText, file.name)
                        }
                        previewRes.onSuccess { preview ->
                            val result = withContext(Dispatchers.IO) { backupManager.restoreFromPreview(preview) }
                            _lastRestoreResult.value = result
                            postMessage(result.message)
                        }.onFailure { err ->
                            postMessage(err.message ?: "Invalid backup data on Google Drive")
                        }
                    }.onFailure { err ->
                        postMessage(err.message ?: "Failed to download from Google Drive")
                    }
                    _isBusy.value = false
                }
                is DriveAuthorizationState.Error -> {
                    _isBusy.value = false
                    postMessage(authState.message)
                }
            }
        }
    }

    fun runDailyBackupAndSyncNow() {
        viewModelScope.launch {
            _isBusy.value = true
            val res = withContext(Dispatchers.IO) { backupManager.saveDailyLocalBackup(maxRetainedFiles = 7) }
            val now = System.currentTimeMillis()
            if (res.isSuccess) {
                syncPrefsStore.recordSyncTimestamps(
                    autoBackupMillis = now,
                    statusMessage = "Local daily snapshot saved"
                )
                refreshLocalDailyBackups()
            }
            if (firebaseUser.value != null && syncPreferences.value.autoFirestoreSyncEnabled) {
                cloudSyncRepoOrNull()?.syncRoomToFirestore()?.onSuccess { summary ->
                    syncPrefsStore.recordSyncTimestamps(
                        firestoreSyncMillis = summary.syncedAtMillis,
                        statusMessage = "Local + Firestore daily sync completed"
                    )
                }
            }
            if (syncPreferences.value.autoDriveSyncEnabled) {
                val authState = googleDriveService.requestOrCheckDriveAuthorization()
                if (authState is DriveAuthorizationState.Authorized) {
                    _driveConnected.value = true
                    val (jsonText, _) = withContext(Dispatchers.IO) { backupManager.buildBackupJson() }
                    googleDriveService.uploadOrUpdateBackup(
                        authState.accessToken,
                        com.example.backup.BackupManager.DEFAULT_BACKUP_FILENAME,
                        jsonText
                    ).onSuccess {
                        syncPrefsStore.recordSyncTimestamps(
                            driveSyncMillis = System.currentTimeMillis(),
                            statusMessage = "Local + Cloud + Drive daily sync completed"
                        )
                    }
                }
            }
            _isBusy.value = false
            postMessage(if (settings.value.languageCode != "en") "تم تنفيذ النسخ الاحتياطي والمزامنة اليومية" else "Daily backup & sync completed")
        }
    }

    val allEmployeesFlow = repo.allEmployeesFlow
    val allSupplierInvoicesFlow = repo.allSupplierInvoicesFlow
    val allInventoryClosuresFlow = repo.allInventoryClosuresFlow

    fun addEmployee(name: String, position: String, baseSalary: Double, phone: String, notes: String) {
        viewModelScope.launch {
            repo.addEmployee(name, position, baseSalary, phone, notes)
            postMessage("تمت إضافة الموظف بنجاح")
        }
    }

    fun recordEmployeeSalary(employeeName: String, amount: Double, notes: String) {
        viewModelScope.launch {
            repo.recordEmployeeSalary(employeeName, amount, notes)
            postMessage("تم صرف الراتب بنجاح")
        }
    }

    fun addSupplierInvoice(supplierId: Long, supplierName: String, invoiceNumber: String, amount: Double, photoPath: String, notes: String) {
        viewModelScope.launch {
            repo.addSupplierInvoice(supplierId, supplierName, invoiceNumber, amount, photoPath, notes)
            postMessage("تمت إضافة وتصوير فاتورة المورد بنجاح")
        }
    }

    fun closeAnnualInventory(fiscalYear: String, notes: String) {
        viewModelScope.launch {
            repo.closeAnnualInventory(fiscalYear, notes)
            postMessage("تم إغلاق الجرد السنوي بنجاح")
        }
    }

    companion object {
        fun resolveFileName(context: Context, uri: Uri): String {
            var name = uri.lastPathSegment ?: "selected_file"
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && cursor.moveToFirst()) {
                        name = cursor.getString(idx) ?: name
                    }
                }
            } catch (_: Exception) {
            }
            return name
        }
    }
}
