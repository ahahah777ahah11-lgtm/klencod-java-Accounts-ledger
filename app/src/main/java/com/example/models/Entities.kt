package com.example.models

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "customers",
    indices = [
        Index(value = ["phone"]),
        Index(value = ["fullName"]),
        Index(value = ["status"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fullName: String,
    val phone: String,
    val altPhone: String = "",
    val address: String = "",
    val companyName: String = "",
    val notes: String = "",
    val category: String = "General",
    val status: String = CustomerStatus.ACTIVE.name,
    val creditLimit: Double = 0.0,
    val dueDateMillis: Long? = null,
    val lastTransactionDateMillis: Long? = null,
    val isOptedOutSms: Boolean = false,
    val accountNumber: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "customer_groups",
    indices = [Index(value = ["name"])]
)
data class CustomerGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val memberIdsCsv: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun memberIds(): Set<Long> = memberIdsCsv
        .split(",")
        .mapNotNull { it.trim().toLongOrNull() }
        .toSet()
}

@Serializable
@Entity(
    tableName = "accounts",
    indices = [Index(value = ["name"])]
)
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String = AccountType.CASH.name,
    val currencyCode: String = "SAR",
    val initialBalance: Double = 0.0,
    val accountNumber: String = "",
    val notes: String = "",
    val isDefault: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "currencies",
    indices = [Index(value = ["code"], unique = true)]
)
data class CurrencyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val nameAr: String,
    val nameEn: String,
    val symbol: String,
    val exchangeRateToBase: Double = 1.0,
    val isBase: Boolean = false,
    val isActive: Boolean = true
)

@Serializable
@Entity(
    tableName = "debts",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["dateMillis"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class DebtEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val accountId: Long? = null,
    val currencyCode: String = "SAR",
    val amount: Double,
    val dateMillis: Long = System.currentTimeMillis(),
    val dueDateMillis: Long? = null,
    val description: String = "",
    val notes: String = "",
    val referenceNumber: String = "",
    val invoiceId: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "payments",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["dateMillis"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class PaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val accountId: Long? = null,
    val currencyCode: String = "SAR",
    val amount: Double,
    val dateMillis: Long = System.currentTimeMillis(),
    val paymentMethod: String = PaymentMethod.CASH.name,
    val referenceNumber: String = "",
    val transferId: Long? = null,
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "opening_balances",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class OpeningBalanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val currencyCode: String = "SAR",
    val amount: Double,
    val dateMillis: Long = System.currentTimeMillis(),
    val sourceDescription: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "adjustments",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class AdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val currencyCode: String = "SAR",
    val amount: Double,
    val isDebit: Boolean = true,
    val dateMillis: Long = System.currentTimeMillis(),
    val reason: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["dateMillis"]),
        Index(value = ["type"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val type: String,
    val sourceId: Long = 0,
    val accountId: Long? = null,
    val currencyCode: String = "SAR",
    val amount: Double,
    val balanceAfter: Double,
    val dateMillis: Long = System.currentTimeMillis(),
    val description: String = "",
    val referenceNumber: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "transfers",
    indices = [
        Index(value = ["company", "referenceNumber"], unique = true),
        Index(value = ["linkedCustomerId"]),
        Index(value = ["status"])
    ]
)
data class TransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val company: String,
    val referenceNumber: String,
    val senderName: String,
    val beneficiaryName: String,
    val phone: String = "",
    val amount: Double,
    val currencyCode: String = "SAR",
    val dateMillis: Long = System.currentTimeMillis(),
    val linkedCustomerId: Long? = null,
    val status: String = TransferStatus.PENDING.name,
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "sms_logs",
    indices = [Index(value = ["customerId"]), Index(value = ["sentAtMillis"])]
)
data class SmsLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long? = null,
    val customerName: String,
    val phoneNumber: String,
    val messageBody: String,
    val method: String = SmsMethod.INTENT_APP.name,
    val status: String = SmsLogStatus.PREPARED_OPENED_APP.name,
    val errorMessage: String = "",
    val sentAtMillis: Long = System.currentTimeMillis(),
    val direction: String = "OUTGOING", // OUTGOING, INCOMING
    val category: String = "GENERAL", // REMINDER, RECEIPT, BULK, GENERAL
    val batchItemId: Long? = null
)

@Serializable
@Entity(tableName = "sms_batches")
data class SmsBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val totalRecipients: Int,
    val batchSize: Int = 20,
    val totalBatches: Int,
    val currentBatchIndex: Int = 1,
    val status: String = BatchStatus.READY.name,
    val templateBody: String,
    val method: String = SmsMethod.DIRECT_SMS.name,
    val sentCount: Int = 0,
    val failedCount: Int = 0,
    val skippedCount: Int = 0,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "sms_batch_items",
    indices = [Index(value = ["batchId"]), Index(value = ["customerId"])]
)
data class SmsBatchItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: Long,
    val batchNumber: Int,
    val customerId: Long,
    val customerName: String,
    val phoneNumber: String,
    val renderedMessage: String,
    val status: String = BatchItemStatus.PENDING.name,
    val errorMessage: String = "",
    val attemptCount: Int = 0,
    val processedAtMillis: Long? = null
)

@Serializable
@Entity(
    tableName = "scheduled_messages",
    indices = [Index(value = ["customerId"]), Index(value = ["scheduledAtMillis"])]
)
data class ScheduledMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long? = null,
    val customerName: String,
    val phoneNumber: String,
    val messageBody: String,
    val scheduledAtMillis: Long,
    val category: String = "REMINDER",
    val status: String = "PENDING", // PENDING, SENT, CANCELLED, FAILED
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "sms_templates")
data class SmsTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val body: String,
    val isDefault: Boolean = false,
    val category: String = "REMINDER",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "reminders",
    indices = [Index(value = ["customerId"])]
)
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerId: Long,
    val dueDateMillis: Long,
    val overdueDaysThreshold: Int = 0,
    val lastRemindedAtMillis: Long? = null,
    val reminderCount: Int = 0,
    val status: String = "SCHEDULED", // SCHEDULED, SENT, STOPPED_PAID, DISMISSED
    val notes: String = "",
    val timingPhase: String = ReminderPhase.AFTER_DUE.name,
    val scheduledForMillis: Long? = null
)

@Serializable
@Entity(tableName = "app_settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val storeName: String = "Smart Ledger",
    val contactPhone: String = "",
    val defaultCurrencyCode: String = "SAR",
    val allowCreditBalances: Boolean = false,
    val overdueDaysGrace: Int = 0,
    val minReminderIntervalHours: Int = 24,
    val defaultSmsMethod: String = SmsMethod.INTENT_APP.name,
    val themeMode: String = "system",
    val languageCode: String = "ar",
    val accentTheme: String = "blue_turquoise",
    val autoRemindersEnabled: Boolean = false,
    // v2 customization & advanced settings
    val primaryColorHex: String = "#087FA8",
    val secondaryColorHex: String = "#00D5D9",
    val backgroundColorHex: String = "#F2F5FA",
    val cardColorHex: String = "#FFFFFF",
    val buttonColorHex: String = "#087FA8",
    val menuColorHex: String = "#FFFFFF",
    val debtColorHex: String = "#C93636",
    val paymentColorHex: String = "#188754",
    val fontScale: Float = 1.0f,
    val cardStyle: String = CardStyleOption.OUTLINED.name,
    val cornerRadiusDp: Int = 16,
    val listDensity: String = ListDensityOption.COMFORTABLE.name,
    val iconStyle: String = IconStyleOption.FILLED.name,
    val batchSizeLimit: Int = 20,
    val maxReminderCount: Int = 3,
    val reminderDaysBeforeDue: Int = 2,
    val reminderHourOfDay: Int = 9,
    val dndStartHour: Int = 22,
    val dndEndHour: Int = 7,
    val notificationSoundEnabled: Boolean = true,
    val notificationVibrationEnabled: Boolean = true,
    val notificationImportance: String = "DEFAULT",
    val pinLockEnabled: Boolean = false,
    val pinCodeHash: String = "",
    val biometricLockEnabled: Boolean = true,
    val homeShortcutsJson: String = "[]"
)

@Serializable
@Entity(
    tableName = "notifications_history",
    indices = [Index(value = ["createdAtMillis"]), Index(value = ["type"])]
)
data class NotificationItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // NotificationType
    val title: String,
    val body: String,
    val targetRoute: String = "",
    val targetId: Long = -1L,
    val isRead: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "notification_preferences")
data class NotificationPreferenceEntity(
    @PrimaryKey val type: String,
    val enabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val importance: String = "DEFAULT"
)

@Serializable
@Entity(
    tableName = "technical_error_logs",
    indices = [Index(value = ["timestampMillis"])]
)
data class TechnicalErrorLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val message: String,
    val stackTrace: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "audit_logs",
    indices = [Index(value = ["timestampMillis"])]
)
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actionType: String,
    val entityType: String,
    val entityId: Long = 0,
    val summary: String,
    val details: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "backup_history")
data class BackupHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val fileUri: String = "",
    val action: String,
    val customerCount: Int = 0,
    val transactionCount: Int = 0,
    val status: String,
    val message: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "import_history")
data class ImportHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val fileType: String,
    val totalRows: Int = 0,
    val importedCustomers: Int = 0,
    val importedTransactions: Int = 0,
    val skippedDuplicates: Int = 0,
    val errorCount: Int = 0,
    val errorDetails: String = "",
    val status: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "import_batches",
    indices = [
        Index(value = ["batchId"], unique = true),
        Index(value = ["importedAtMillis"]),
        Index(value = ["status"])
    ]
)
data class ImportBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: String,
    val fileName: String,
    val fileFormat: String,
    val fileSha256: String = "",
    val importedAtMillis: Long = System.currentTimeMillis(),
    val operationMode: String = "ADD_NEW", // ADD_NEW, REPLACE_BATCH
    val replacedBatchId: String = "",
    val totalDetected: Int = 0,
    val insertedCount: Int = 0,
    val updatedCount: Int = 0,
    val skippedDuplicates: Int = 0,
    val invalidCount: Int = 0,
    val manualReviewCount: Int = 0,
    val replacedCount: Int = 0,
    val deletedCount: Int = 0,
    val preservedCount: Int = 0,
    val status: String = "ACTIVE", // ACTIVE, REPLACED, DELETED, PARTIALLY_DELETED, FAILED
    val backupReference: String = "",
    val notes: String = "",
    val deletedAtMillis: Long? = null
)

@Serializable
@Entity(
    tableName = "import_batch_audits",
    indices = [
        Index(value = ["batchId"]),
        Index(value = ["timestampMillis"])
    ]
)
data class ImportBatchAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batchId: String,
    val sourceFileName: String,
    val operationType: String, // ADD, REPLACE, DELETE
    val timestampMillis: Long = System.currentTimeMillis(),
    val insertedCount: Int = 0,
    val updatedCount: Int = 0,
    val skippedCount: Int = 0,
    val deletedCount: Int = 0,
    val preservedCount: Int = 0,
    val failedCount: Int = 0,
    val errorDetails: String = "",
    val userConfirmed: Boolean = true,
    val backupReference: String = "",
    val details: String = ""
)

@Serializable
@Entity(
    tableName = "suppliers",
    indices = [Index(value = ["name"]), Index(value = ["phone"])]
)
data class SupplierEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    val companyName: String = "",
    val email: String = "",
    val address: String = "",
    val taxNumber: String = "",
    val openingBalance: Double = 0.0,
    val notes: String = "",
    val status: String = "ACTIVE",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "products",
    indices = [
        Index(value = ["name"]),
        Index(value = ["sku"]),
        Index(value = ["supplierId"]),
        Index(value = ["importSourceKey"]),
        Index(value = ["importBatchId"])
    ]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sku: String = "",
    val barcode: String = "",
    val name: String,
    val category: String = "General",
    val unit: String = "PCS",
    val costPrice: Double = 0.0,
    val sellPrice: Double = 0.0,
    val stockQuantity: Double = 0.0,
    val minStockAlert: Double = 5.0,
    val supplierId: Long? = null,
    val supplierName: String = "",
    val notes: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val importSourceKey: String = "",
    val importBatchId: String = "",
    val isManuallyModified: Boolean = false
)

@Serializable
@Entity(
    tableName = "inventory_movements",
    foreignKeys = [
        ForeignKey(
            entity = ProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["productId"]), Index(value = ["dateMillis"])]
)
data class InventoryMovementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long,
    val type: String,
    val quantity: Double,
    val unitCost: Double = 0.0,
    val reason: String = "",
    val dateMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "invoices",
    indices = [Index(value = ["customerId"]), Index(value = ["invoiceNumber"])]
)
data class InvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val invoiceNumber: String,
    val customerId: Long? = null,
    val customerName: String = "",
    val dateMillis: Long = System.currentTimeMillis(),
    val dueDateMillis: Long? = null,
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val tax: Double = 0.0,
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val currencyCode: String = "SAR",
    val status: String = "UNPAID",
    val itemsJson: String = "[]",
    val notes: String = "",
    val createdDebtId: Long? = null
)

@Serializable
@Entity(
    tableName = "vouchers",
    indices = [Index(value = ["customerId"]), Index(value = ["dateMillis"])]
)
data class VoucherEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val voucherNumber: String,
    val type: String,
    val partyName: String,
    val customerId: Long? = null,
    val accountId: Long? = null,
    val amount: Double,
    val currencyCode: String = "SAR",
    val paymentMethod: String = PaymentMethod.CASH.name,
    val dateMillis: Long = System.currentTimeMillis(),
    val description: String = "",
    val notes: String = ""
)

@Serializable
@Entity(
    tableName = "expenses_income",
    indices = [Index(value = ["dateMillis"]), Index(value = ["type"])]
)
data class ExpenseIncomeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val category: String,
    val accountId: Long? = null,
    val amount: Double,
    val currencyCode: String = "SAR",
    val dateMillis: Long = System.currentTimeMillis(),
    val title: String,
    val notes: String = ""
)

@Serializable
@Entity(
    tableName = "category_budgets",
    indices = [Index(value = ["categoryName"], unique = true)]
)
data class CategoryBudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryName: String,
    val monthlyLimit: Double,
    val warningThresholdPct: Int = 80,
    val enabled: Boolean = true,
    val lastAlertMonthKey: String = "",
    val lastAlertLevel: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "recurring_invoices",
    indices = [Index(value = ["customerId"]), Index(value = ["enabled"])]
)
data class RecurringInvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val customerId: Long? = null,
    val customerName: String,
    val dayOfMonth: Int = 1,
    val itemsJson: String = "[]",
    val discount: Double = 0.0,
    val tax: Double = 0.0,
    val notes: String = "",
    val currencyCode: String = "SAR",
    val enabled: Boolean = true,
    val lastGeneratedMonthKey: String = "",
    val lastGeneratedAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "employees",
    indices = [Index(value = ["name"])]
)
data class EmployeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: String = "",
    val baseSalary: Double = 0.0,
    val phone: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "supplier_invoices",
    indices = [Index(value = ["supplierId"]), Index(value = ["invoiceNumber"])]
)
data class SupplierInvoiceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val supplierId: Long,
    val supplierName: String,
    val invoiceNumber: String,
    val dateMillis: Long = System.currentTimeMillis(),
    val amount: Double = 0.0,
    val photoPath: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "annual_inventory_closures",
    indices = [Index(value = ["fiscalYear"], unique = true)]
)
data class AnnualInventoryClosureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fiscalYear: String,
    val totalStockValue: Double = 0.0,
    val totalProductsCount: Int = 0,
    val totalSalesAmount: Double = 0.0,
    val totalExpensesAmount: Double = 0.0,
    val netProfit: Double = 0.0,
    val closedAtMillis: Long = System.currentTimeMillis(),
    val notes: String = ""
)

