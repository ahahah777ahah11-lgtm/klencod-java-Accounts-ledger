package com.example.models

import kotlinx.serialization.Serializable

enum class CustomerStatus { ACTIVE, ARCHIVED }

enum class BalanceStatus { OUTSTANDING, SETTLED, CREDIT }

enum class DebtTier { NONE, LOW, MEDIUM, HIGH, CRITICAL }

enum class TransactionType {
    OPENING_BALANCE,
    DEBT,
    PAYMENT,
    ADJUSTMENT_DEBIT,
    ADJUSTMENT_CREDIT,
    TRANSFER_PAYMENT
}

enum class AccountType { CASH, BANK, WALLET }

enum class PaymentMethod { CASH, BANK_TRANSFER, TRANSFER_COMPANY, CARD, CHECK }

enum class TransferCompany(val labelEn: String, val labelAr: String) {
    AL_NAJM("Al-Najm", "النجم"),
    AL_IMTIAZ("Al-Imtiaz Express", "الامتياز إكسبرس"),
    DADIEH("Dadieh", "دادية"),
    AL_AKOU("Al-Akou' Money", "الأكوع موني"),
    HP("HP", "إتش بي")
}

enum class TransferStatus { PENDING, CONFIRMED, REJECTED }

enum class SmsMethod { INTENT_APP, WHATSAPP, DIRECT_SMS }

enum class SmsLogStatus {
    PREPARED_OPENED_APP,
    SENT_REQUESTED,
    DELIVERED,
    FAILED,
    SKIPPED_INVALID,
    SKIPPED_OPT_OUT,
    SKIPPED_ARCHIVED
}

enum class BatchStatus { READY, RUNNING, PAUSED, COMPLETED, CANCELLED }

enum class BatchItemStatus { PENDING, SENT_REQUESTED, DELIVERED, FAILED, SKIPPED, OPENED_APP }

enum class ReminderPhase { BEFORE_DUE, ON_DUE, AFTER_DUE }

enum class CardStyleOption { FLAT, OUTLINED, ELEVATED }

enum class ListDensityOption { COMPACT, COMFORTABLE }

enum class IconStyleOption { FILLED, OUTLINED, ROUNDED, TWO_TONE }

enum class NotificationType(val labelAr: String, val labelEn: String) {
    DUE_DATE_SOON("تذكير قبل موعد الاستحقاق", "Payment Due Soon"),
    OVERDUE_ALERT("تنبيه دين متأخر", "Overdue Debt Alert"),
    NEW_DEBT("تسجيل دين جديد", "New Debt Recorded"),
    NEW_PAYMENT("تسجيل دفعة جديدة", "New Payment Recorded"),
    BALANCE_SETTLED("انخفاض أو تصفير الرصيد", "Balance Reduced / Zeroed"),
    INCOMING_TRANSFER("حوالة واردة جديدة", "Incoming Transfer"),
    SMS_SENT_RESULT("نتيجة إرسال SMS", "SMS Sending Result"),
    SMS_FAILED("فشل إرسال SMS", "SMS Failed"),
    BACKUP_COMPLETED("اكتمال النسخ الاحتياطي", "Backup Completed"),
    IMPORT_FAILED("فشل استيراد البيانات", "Data Import Failure"),
    SCHEDULED_TASK("مهمة مجدولة", "Scheduled Task"),
    UPCOMING_REMINDER("تذكير قادم", "Upcoming Reminder"),
    BUDGET_WARNING("تحذير حد الإنفاق", "Spending Limit Warning"),
    BUDGET_EXCEEDED("تجاوز حد الإنفاق", "Spending Limit Exceeded"),
    RECURRING_INVOICE("فاتورة دورية شهرية", "Recurring Monthly Invoice")
}

enum class CustomerFilter { ALL, OUTSTANDING, OVERDUE, SETTLED, CREDIT, ARCHIVED }

enum class CustomerSort { NAME_ASC, BALANCE_DESC, BALANCE_ASC, RECENT_DESC }

enum class DuplicateAction { SKIP, UPDATE_EXISTING, IMPORT_NEW }

enum class ImportMode { ADD_NEW, REPLACE_BATCH }

enum class BatchProtectionResolution {
    CANCEL,
    KEEP_PROTECTED_REPLACE_REST,
    DETACH_PROTECTED_KEEP_RECORDS
}

enum class ConflictReason(val labelEn: String, val labelAr: String) {
    MANUALLY_MODIFIED("Manually modified by user", "تم تعديله يدوياً"),
    SHARED_WITH_OTHER_BATCH("Shared with another import batch", "مشترك مع دفعة استيراد أخرى"),
    HAS_MANUAL_TRANSACTIONS("Has manual transactions", "يحتوي على معاملات يدوية"),
    LINKED_INVOICE("Linked to invoices", "مرتبط بفواتير"),
    LINKED_VOUCHER("Linked to vouchers", "مرتبط بسندات"),
    LINKED_TRANSFER("Linked to transfers", "مرتبط بحوالات")
}

@Serializable
data class ProtectedRecordConflict(
    val entityType: String,
    val recordId: Long,
    val label: String,
    val reasons: List<ConflictReason>,
    val details: String
)

@Serializable
data class BatchProtectionReport(
    val targetBatchId: String,
    val targetFileName: String,
    val operationType: String,
    val totalBatchCustomers: Int,
    val totalBatchTransactions: Int,
    val totalBatchProducts: Int,
    val eligibleDeleteCustomers: Int,
    val eligibleDeleteTransactions: Int,
    val eligibleDeleteProducts: Int,
    val conflicts: List<ProtectedRecordConflict> = emptyList()
) {
    val hasProtectedRecords: Boolean get() = conflicts.isNotEmpty()
}

@Serializable
data class VerifiedBackupReceipt(
    val fileName: String,
    val absolutePath: String,
    val sha256: String,
    val byteCount: Long,
    val createdAtMillis: Long,
    val customerCount: Int,
    val transactionCount: Int,
    val verified: Boolean
)

@Serializable
data class BatchDeletionResult(
    val batchId: String,
    val success: Boolean,
    val deletedCustomers: Int = 0,
    val deletedTransactions: Int = 0,
    val deletedProducts: Int = 0,
    val preservedRecords: Int = 0,
    val backupReference: String = "",
    val message: String = "",
    val protectionReport: BatchProtectionReport? = null
)

@Serializable
data class InvoiceLineItem(
    val productId: Long? = null,
    val name: String,
    val quantity: Double,
    val unitPrice: Double
) {
    val lineTotal: Double get() = quantity * unitPrice
}

data class CustomerSummary(
    val customer: CustomerEntity,
    val totalDebts: Double,
    val totalPayments: Double,
    val currentBalance: Double,
    val lastPaymentDateMillis: Long?,
    val transactionCount: Int,
    val isOverdue: Boolean,
    val overdueDays: Int
) {
    val balanceStatus: BalanceStatus
        get() = when {
            currentBalance > 0.005 -> BalanceStatus.OUTSTANDING
            currentBalance < -0.005 -> BalanceStatus.CREDIT
            else -> BalanceStatus.SETTLED
        }

    val debtTier: DebtTier
        get() = when {
            currentBalance <= 0.005 -> DebtTier.NONE
            isOverdue && currentBalance >= 2000.0 -> DebtTier.CRITICAL
            currentBalance >= 5000.0 -> DebtTier.HIGH
            currentBalance >= 1000.0 -> DebtTier.MEDIUM
            else -> DebtTier.LOW
        }
}

data class DashboardMetrics(
    val totalDebts: Double = 0.0,
    val totalPayments: Double = 0.0,
    val outstandingBalances: Double = 0.0,
    val totalCreditBalances: Double = 0.0,
    val totalCustomers: Int = 0,
    val customersWithOutstandingDebts: Int = 0,
    val overdueCustomersCount: Int = 0,
    val fullySettledAccounts: Int = 0,
    val creditBalanceAccounts: Int = 0,
    val pendingTransfersCount: Int = 0,
    val pendingTransfersAmount: Double = 0.0
)

data class AccountWithBalance(
    val account: AccountEntity,
    val currentBalance: Double
)

data class SmsRecipientValidation(
    val customer: CustomerSummary,
    val isEligible: Boolean,
    val skipReason: String? = null,
    val renderedMessage: String = ""
)

data class SmsBatchDivisionResult(
    val totalSelected: Int,
    val batchSize: Int,
    val batches: List<List<SmsRecipientValidation>>
) {
    val totalBatches: Int get() = batches.size
}

data class ReminderEvaluation(
    val summary: CustomerSummary,
    val phase: ReminderPhase,
    val daysDelta: Int, // negative = days before due, 0 = on due date, positive = overdue days
    val existingReminder: ReminderEntity?,
    val canSendNow: Boolean,
    val blockedReason: String = ""
)

data class SmsPerformanceStats(
    val totalAttempts: Int = 0,
    val deliveredOrOpened: Int = 0,
    val requested: Int = 0,
    val failed: Int = 0,
    val skipped: Int = 0
)

enum class SqliteTableRole(val labelAr: String, val labelEn: String) {
    CUSTOMERS("جدول العملاء", "Customer Table"),
    DEBTS("جدول الديون", "Debt Table"),
    PAYMENTS("جدول المدفوعات", "Payment Table"),
    TRANSACTIONS("جدول المعاملات", "Transaction Table"),
    INVOICES("جدول الفواتير", "Invoice Table"),
    TRANSFERS("جدول الحوالات", "Transfer Table"),
    OTHER("جدول آخر", "Other Table")
}

data class SqliteColumnInfo(
    val name: String,
    val type: String,
    val notNull: Boolean,
    val isPrimaryKey: Boolean
)

data class SqliteForeignKeyInfo(
    val fromColumn: String,
    val targetTable: String,
    val toColumn: String
)

data class SqliteTableProfile(
    val name: String,
    val rowCount: Int,
    val role: SqliteTableRole,
    val roleConfidenceReason: String,
    val columns: List<SqliteColumnInfo>,
    val foreignKeys: List<SqliteForeignKeyInfo>,
    val sampleRows: List<Map<String, String>>
)

sealed interface AiImportUiState {
    data object Idle : AiImportUiState
    data class Loading(val stepLabel: String) : AiImportUiState
    data class Success(val summary: String) : AiImportUiState
    data class Error(val message: String) : AiImportUiState
}

data class ParsedImportRow(
    val rowIndex: Int,
    val externalCustomerId: String = "",
    val customerName: String,
    val phone: String,
    val openingBalance: Double = 0.0,
    val totalDebt: Double = 0.0,
    val totalPayments: Double = 0.0,
    val amount: Double = 0.0,
    val transactionType: String = "",
    val dateMillis: Long? = null,
    val dueDateMillis: Long? = null,
    val description: String = "",
    val referenceNumber: String = "",
    val notes: String = "",
    val isValid: Boolean = true,
    val validationError: String = "",
    val duplicateOfCustomerId: Long? = null,
    val duplicateReason: String = "",
    val isTransactionOnlyForExisting: Boolean = false,
    val aiFixed: Boolean = false,
    val aiFixNote: String = "",
    var chosenAction: DuplicateAction = DuplicateAction.SKIP,
    val currencyCode: String = "",
    val requiresManualReview: Boolean = false,
    val isManuallyEditedInPreview: Boolean = false
)

data class ImportPreviewResult(
    val fileName: String,
    val fileType: String,
    val availableTables: List<String> = emptyList(),
    val selectedTable: String = "",
    val columns: List<String> = emptyList(),
    val rawRows: List<Map<String, String>> = emptyList(),
    val columnMapping: Map<String, String> = emptyMap(),
    val parsedRows: List<ParsedImportRow> = emptyList(),
    val validCount: Int = 0,
    val invalidCount: Int = 0,
    val duplicateCount: Int = 0,
    val aiCorrectedCount: Int = 0,
    val rawExtractedText: String = "",
    val fatalError: String? = null,
    val sourceFileSha256: String = "",
    val manualReviewCount: Int = 0
)

data class ImportReport(
    val fileName: String,
    val fileType: String,
    val totalRows: Int,
    val importedCustomers: Int,
    val updatedCustomers: Int,
    val importedTransactions: Int,
    val skippedDuplicates: Int,
    val invalidRows: Int,
    val errors: List<String> = emptyList(),
    val success: Boolean = true,
    val batchId: String = "",
    val operationType: String = "ADD",
    val replacedBatchId: String = "",
    val replacedCount: Int = 0,
    val deletedCount: Int = 0,
    val preservedCount: Int = 0,
    val manualReviewRows: Int = 0,
    val protectedConflictsCount: Int = 0,
    val backupReference: String = "",
    val warnings: List<String> = emptyList()
)

@Serializable
data class AppBackupPayload(
    val schemaVersion: Int = 4,
    val appId: String = "SmartLedger",
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val checksum: String = "",
    val customers: List<CustomerEntity> = emptyList(),
    val customerGroups: List<CustomerGroupEntity> = emptyList(),
    val accounts: List<AccountEntity> = emptyList(),
    val currencies: List<CurrencyEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val payments: List<PaymentEntity> = emptyList(),
    val openingBalances: List<OpeningBalanceEntity> = emptyList(),
    val adjustments: List<AdjustmentEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val transfers: List<TransferEntity> = emptyList(),
    val smsLogs: List<SmsLogEntity> = emptyList(),
    val smsTemplates: List<SmsTemplateEntity> = emptyList(),
    val smsBatches: List<SmsBatchEntity> = emptyList(),
    val smsBatchItems: List<SmsBatchItemEntity> = emptyList(),
    val scheduledMessages: List<ScheduledMessageEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val settings: SettingsEntity? = null,
    val auditLogs: List<AuditLogEntity> = emptyList(),
    val notificationPreferences: List<NotificationPreferenceEntity> = emptyList(),
    val products: List<ProductEntity> = emptyList(),
    val inventoryMovements: List<InventoryMovementEntity> = emptyList(),
    val invoices: List<InvoiceEntity> = emptyList(),
    val vouchers: List<VoucherEntity> = emptyList(),
    val expensesIncome: List<ExpenseIncomeEntity> = emptyList(),
    val categoryBudgets: List<CategoryBudgetEntity> = emptyList(),
    val recurringInvoices: List<RecurringInvoiceEntity> = emptyList(),
    val suppliers: List<SupplierEntity> = emptyList(),
    val importBatches: List<ImportBatchEntity> = emptyList(),
    val importBatchAudits: List<ImportBatchAuditEntity> = emptyList()
)

data class BackupPreview(
    val fileName: String,
    val exportedAtMillis: Long,
    val schemaVersion: Int,
    val isChecksumValid: Boolean,
    val customerCount: Int,
    val transactionCount: Int,
    val transferCount: Int,
    val invoiceCount: Int,
    val productCount: Int,
    val payload: AppBackupPayload
)

data class BackupRestoreResult(
    val success: Boolean,
    val customersRestored: Int = 0,
    val transactionsRestored: Int = 0,
    val message: String = ""
)
