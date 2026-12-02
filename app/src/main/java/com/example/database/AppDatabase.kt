package com.example.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.dao.AccountingDao
import com.example.dao.CustomerDao
import com.example.dao.MessagingDao
import com.example.dao.OperationsDao
import com.example.dao.SystemDao
import com.example.models.AccountEntity
import com.example.models.AccountType
import com.example.models.AdjustmentEntity
import com.example.models.AuditLogEntity
import com.example.models.BackupHistoryEntity
import com.example.models.CategoryBudgetEntity
import com.example.models.CurrencyEntity
import com.example.models.CustomerEntity
import com.example.models.CustomerGroupEntity
import com.example.models.DebtEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.ImportBatchAuditEntity
import com.example.models.ImportBatchEntity
import com.example.models.ImportHistoryEntity
import com.example.models.InventoryMovementEntity
import com.example.models.InvoiceEntity
import com.example.models.NotificationItemEntity
import com.example.models.NotificationPreferenceEntity
import com.example.models.NotificationType
import com.example.models.OpeningBalanceEntity
import com.example.models.PaymentEntity
import com.example.models.ProductEntity
import com.example.models.RecurringInvoiceEntity
import com.example.models.ReminderEntity
import com.example.models.ScheduledMessageEntity
import com.example.models.SettingsEntity
import com.example.models.SmsBatchEntity
import com.example.models.SmsBatchItemEntity
import com.example.models.SmsLogEntity
import com.example.models.SmsTemplateEntity
import com.example.models.SupplierEntity
import com.example.models.EmployeeEntity
import com.example.models.SupplierInvoiceEntity
import com.example.models.AnnualInventoryClosureEntity
import com.example.models.TechnicalErrorLogEntity
import com.example.models.TransactionEntity
import com.example.models.TransferEntity
import com.example.models.VoucherEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        CustomerEntity::class,
        CustomerGroupEntity::class,
        AccountEntity::class,
        CurrencyEntity::class,
        DebtEntity::class,
        PaymentEntity::class,
        OpeningBalanceEntity::class,
        AdjustmentEntity::class,
        TransactionEntity::class,
        TransferEntity::class,
        SmsLogEntity::class,
        SmsBatchEntity::class,
        SmsBatchItemEntity::class,
        ScheduledMessageEntity::class,
        SmsTemplateEntity::class,
        ReminderEntity::class,
        SettingsEntity::class,
        NotificationItemEntity::class,
        NotificationPreferenceEntity::class,
        TechnicalErrorLogEntity::class,
        AuditLogEntity::class,
        BackupHistoryEntity::class,
        ImportHistoryEntity::class,
        ImportBatchEntity::class,
        ImportBatchAuditEntity::class,
        ProductEntity::class,
        InventoryMovementEntity::class,
        InvoiceEntity::class,
        VoucherEntity::class,
        ExpenseIncomeEntity::class,
        CategoryBudgetEntity::class,
        RecurringInvoiceEntity::class,
        SupplierEntity::class,
        EmployeeEntity::class,
        SupplierInvoiceEntity::class,
        AnnualInventoryClosureEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun accountingDao(): AccountingDao
    abstract fun operationsDao(): OperationsDao
    abstract fun messagingDao(): MessagingDao
    abstract fun systemDao(): SystemDao

    companion object {
        const val DATABASE_NAME = "smart_ledger_db"
        const val DATABASE_VERSION = 7

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Expand app_settings non-destructively
                db.execSQL("ALTER TABLE app_settings ADD COLUMN primaryColorHex TEXT NOT NULL DEFAULT '#087FA8'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN secondaryColorHex TEXT NOT NULL DEFAULT '#00D5D9'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN backgroundColorHex TEXT NOT NULL DEFAULT '#F2F5FA'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN cardColorHex TEXT NOT NULL DEFAULT '#FFFFFF'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN buttonColorHex TEXT NOT NULL DEFAULT '#087FA8'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN menuColorHex TEXT NOT NULL DEFAULT '#FFFFFF'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN debtColorHex TEXT NOT NULL DEFAULT '#C93636'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN paymentColorHex TEXT NOT NULL DEFAULT '#188754'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN fontScale REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN cardStyle TEXT NOT NULL DEFAULT 'OUTLINED'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN cornerRadiusDp INTEGER NOT NULL DEFAULT 16")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN listDensity TEXT NOT NULL DEFAULT 'COMFORTABLE'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN iconStyle TEXT NOT NULL DEFAULT 'FILLED'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN batchSizeLimit INTEGER NOT NULL DEFAULT 20")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN maxReminderCount INTEGER NOT NULL DEFAULT 3")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN reminderDaysBeforeDue INTEGER NOT NULL DEFAULT 2")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN reminderHourOfDay INTEGER NOT NULL DEFAULT 9")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN dndStartHour INTEGER NOT NULL DEFAULT 22")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN dndEndHour INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN notificationSoundEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN notificationVibrationEnabled INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN notificationImportance TEXT NOT NULL DEFAULT 'DEFAULT'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN pinLockEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN pinCodeHash TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN biometricLockEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN homeShortcutsJson TEXT NOT NULL DEFAULT '[]'")

                // 2. Expand sms_logs & reminders non-destructively
                db.execSQL("ALTER TABLE sms_logs ADD COLUMN direction TEXT NOT NULL DEFAULT 'OUTGOING'")
                db.execSQL("ALTER TABLE sms_logs ADD COLUMN category TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE sms_logs ADD COLUMN batchItemId INTEGER")

                db.execSQL("ALTER TABLE reminders ADD COLUMN timingPhase TEXT NOT NULL DEFAULT 'AFTER_DUE'")
                db.execSQL("ALTER TABLE reminders ADD COLUMN scheduledForMillis INTEGER")

                // 3. Create new v2 tables
                db.execSQL("CREATE TABLE IF NOT EXISTS `customer_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `memberIdsCsv` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_groups_name` ON `customer_groups` (`name`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `sms_batches` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `totalRecipients` INTEGER NOT NULL, `batchSize` INTEGER NOT NULL, `totalBatches` INTEGER NOT NULL, `currentBatchIndex` INTEGER NOT NULL, `status` TEXT NOT NULL, `templateBody` TEXT NOT NULL, `method` TEXT NOT NULL, `sentCount` INTEGER NOT NULL, `failedCount` INTEGER NOT NULL, `skippedCount` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `sms_batch_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchId` INTEGER NOT NULL, `batchNumber` INTEGER NOT NULL, `customerId` INTEGER NOT NULL, `customerName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `renderedMessage` TEXT NOT NULL, `status` TEXT NOT NULL, `errorMessage` TEXT NOT NULL, `attemptCount` INTEGER NOT NULL, `processedAtMillis` INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_batch_items_batchId` ON `sms_batch_items` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_batch_items_customerId` ON `sms_batch_items` (`customerId`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `scheduled_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `customerName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `messageBody` TEXT NOT NULL, `scheduledAtMillis` INTEGER NOT NULL, `category` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_messages_customerId` ON `scheduled_messages` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_messages_scheduledAtMillis` ON `scheduled_messages` (`scheduledAtMillis`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `notifications_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `title` TEXT NOT NULL, `body` TEXT NOT NULL, `targetRoute` TEXT NOT NULL, `targetId` INTEGER NOT NULL, `isRead` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notifications_history_createdAtMillis` ON `notifications_history` (`createdAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notifications_history_type` ON `notifications_history` (`type`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `notification_preferences` (`type` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `soundEnabled` INTEGER NOT NULL, `vibrationEnabled` INTEGER NOT NULL, `importance` TEXT NOT NULL, PRIMARY KEY(`type`))")

                db.execSQL("CREATE TABLE IF NOT EXISTS `technical_error_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `source` TEXT NOT NULL, `message` TEXT NOT NULL, `stackTrace` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_technical_error_logs_timestampMillis` ON `technical_error_logs` (`timestampMillis`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `category_budgets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryName` TEXT NOT NULL, `monthlyLimit` REAL NOT NULL, `warningThresholdPct` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `lastAlertMonthKey` TEXT NOT NULL, `lastAlertLevel` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_category_budgets_categoryName` ON `category_budgets` (`categoryName`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `recurring_invoices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `customerId` INTEGER, `customerName` TEXT NOT NULL, `dayOfMonth` INTEGER NOT NULL, `itemsJson` TEXT NOT NULL, `discount` REAL NOT NULL, `tax` REAL NOT NULL, `notes` TEXT NOT NULL, `currencyCode` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `lastGeneratedMonthKey` TEXT NOT NULL, `lastGeneratedAtMillis` INTEGER, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_invoices_customerId` ON `recurring_invoices` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_invoices_enabled` ON `recurring_invoices` (`enabled`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE app_settings SET biometricLockEnabled = 1")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `suppliers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `phone` TEXT NOT NULL, `companyName` TEXT NOT NULL, `email` TEXT NOT NULL, `address` TEXT NOT NULL, `taxNumber` TEXT NOT NULL, `openingBalance` REAL NOT NULL, `notes` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_name` ON `suppliers` (`name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_phone` ON `suppliers` (`phone`)")

                db.execSQL("ALTER TABLE products ADD COLUMN barcode TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN supplierId INTEGER")
                db.execSQL("ALTER TABLE products ADD COLUMN supplierName TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_products_supplierId` ON `products` (`supplierId`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_importSourceKey` ON `customers` (`importSourceKey`)")

                db.execSQL("ALTER TABLE debts ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_importSourceKey` ON `debts` (`importSourceKey`)")

                db.execSQL("ALTER TABLE payments ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_importSourceKey` ON `payments` (`importSourceKey`)")

                db.execSQL("ALTER TABLE opening_balances ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_opening_balances_importSourceKey` ON `opening_balances` (`importSourceKey`)")

                db.execSQL("ALTER TABLE adjustments ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adjustments_importSourceKey` ON `adjustments` (`importSourceKey`)")

                db.execSQL("ALTER TABLE transactions ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_importSourceKey` ON `transactions` (`importSourceKey`)")

                db.execSQL("ALTER TABLE products ADD COLUMN importSourceKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_products_importSourceKey` ON `products` (`importSourceKey`)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE customers ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE customers ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_importBatchId` ON `customers` (`importBatchId`)")

                db.execSQL("ALTER TABLE debts ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE debts ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_importBatchId` ON `debts` (`importBatchId`)")

                db.execSQL("ALTER TABLE payments ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE payments ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_importBatchId` ON `payments` (`importBatchId`)")

                db.execSQL("ALTER TABLE opening_balances ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE opening_balances ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_opening_balances_importBatchId` ON `opening_balances` (`importBatchId`)")

                db.execSQL("ALTER TABLE adjustments ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE adjustments ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_adjustments_importBatchId` ON `adjustments` (`importBatchId`)")

                db.execSQL("ALTER TABLE transactions ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transactions ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_importBatchId` ON `transactions` (`importBatchId`)")

                db.execSQL("ALTER TABLE products ADD COLUMN importBatchId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE products ADD COLUMN isManuallyModified INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_products_importBatchId` ON `products` (`importBatchId`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `import_batches` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchId` TEXT NOT NULL, `fileName` TEXT NOT NULL, `fileFormat` TEXT NOT NULL, `fileSha256` TEXT NOT NULL, `importedAtMillis` INTEGER NOT NULL, `operationMode` TEXT NOT NULL, `replacedBatchId` TEXT NOT NULL, `totalDetected` INTEGER NOT NULL, `insertedCount` INTEGER NOT NULL, `updatedCount` INTEGER NOT NULL, `skippedDuplicates` INTEGER NOT NULL, `invalidCount` INTEGER NOT NULL, `manualReviewCount` INTEGER NOT NULL, `replacedCount` INTEGER NOT NULL, `deletedCount` INTEGER NOT NULL, `preservedCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `backupReference` TEXT NOT NULL, `notes` TEXT NOT NULL, `deletedAtMillis` INTEGER)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_import_batches_batchId` ON `import_batches` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_importedAtMillis` ON `import_batches` (`importedAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batches_status` ON `import_batches` (`status`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `import_batch_audits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `batchId` TEXT NOT NULL, `sourceFileName` TEXT NOT NULL, `operationType` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, `insertedCount` INTEGER NOT NULL, `updatedCount` INTEGER NOT NULL, `skippedCount` INTEGER NOT NULL, `deletedCount` INTEGER NOT NULL, `preservedCount` INTEGER NOT NULL, `failedCount` INTEGER NOT NULL, `errorDetails` TEXT NOT NULL, `userConfirmed` INTEGER NOT NULL, `backupReference` TEXT NOT NULL, `details` TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batch_audits_batchId` ON `import_batch_audits` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_batch_audits_timestampMillis` ON `import_batch_audits` (`timestampMillis`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `employees` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `position` TEXT NOT NULL, `baseSalary` REAL NOT NULL, `phone` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employees_name` ON `employees` (`name`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `supplier_invoices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `supplierId` INTEGER NOT NULL, `supplierName` TEXT NOT NULL, `invoiceNumber` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `amount` REAL NOT NULL, `photoPath` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_invoices_supplierId` ON `supplier_invoices` (`supplierId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_invoices_invoiceNumber` ON `supplier_invoices` (`invoiceNumber`)")

                db.execSQL("CREATE TABLE IF NOT EXISTS `annual_inventory_closures` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fiscalYear` TEXT NOT NULL, `totalStockValue` REAL NOT NULL, `totalProductsCount` INTEGER NOT NULL, `totalSalesAmount` REAL NOT NULL, `totalExpensesAmount` REAL NOT NULL, `netProfit` REAL NOT NULL, `closedAtMillis` INTEGER NOT NULL, `notes` TEXT NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_annual_inventory_closures_fiscalYear` ON `annual_inventory_closures` (`fiscalYear`)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): AppDatabase {
            lateinit var db: AppDatabase
            db = Room.databaseBuilder(appContext, AppDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            seedDefaults(INSTANCE ?: return@launch)
                        }
                    }
                })
                .build()
            return db
        }

        suspend fun seedDefaults(db: AppDatabase) {
            val systemDao = db.systemDao()
            if (systemDao.getSettingsOnce() == null) {
                systemDao.upsertSettings(SettingsEntity())
            }
            val existingPrefs = systemDao.getAllNotificationPreferencesOnce().map { it.type }.toSet()
            val missingPrefs = NotificationType.entries
                .filter { it.name !in existingPrefs }
                .map { NotificationPreferenceEntity(type = it.name) }
            if (missingPrefs.isNotEmpty()) {
                systemDao.insertAllNotificationPreferencesReplace(missingPrefs)
            }
            val opsDao = db.operationsDao()
            if (opsDao.getAllCurrenciesOnce().isEmpty()) {
                opsDao.insertAllCurrenciesReplace(
                    listOf(
                        CurrencyEntity(code = "SAR", nameAr = "ريال سعودي", nameEn = "Saudi Riyal", symbol = "ر.س", exchangeRateToBase = 1.0, isBase = true, isActive = true),
                        CurrencyEntity(code = "YER", nameAr = "ريال يمني", nameEn = "Yemeni Rial", symbol = "ر.ي", exchangeRateToBase = 0.007, isBase = false, isActive = true),
                        CurrencyEntity(code = "USD", nameAr = "دولار أمريكي", nameEn = "US Dollar", symbol = "$", exchangeRateToBase = 3.75, isBase = false, isActive = true),
                        CurrencyEntity(code = "AED", nameAr = "درهم إماراتي", nameEn = "UAE Dirham", symbol = "د.إ", exchangeRateToBase = 1.02, isBase = false, isActive = true),
                        CurrencyEntity(code = "EGP", nameAr = "جنيه مصري", nameEn = "Egyptian Pound", symbol = "ج.م", exchangeRateToBase = 0.077, isBase = false, isActive = true)
                    )
                )
            }
            if (opsDao.getAllAccountsOnce().isEmpty()) {
                opsDao.insertAllAccountsReplace(
                    listOf(
                        AccountEntity(name = "الصندوق الرئيسي / Main Cash", type = AccountType.CASH.name, currencyCode = "SAR", initialBalance = 0.0, isDefault = true),
                        AccountEntity(name = "الحساب البنكي / Bank Account", type = AccountType.BANK.name, currencyCode = "SAR", initialBalance = 0.0, isDefault = false)
                    )
                )
            }
            val msgDao = db.messagingDao()
            if (msgDao.getAllTemplatesOnce().isEmpty()) {
                msgDao.insertAllTemplatesReplace(
                    listOf(
                        SmsTemplateEntity(
                            name = "تذكير رصيد مستحق (افتراضي)",
                            body = "مرحبًا {اسم_العميل}، نود تذكيرك بأن رصيدك المستحق هو {الرصيد}. يرجى التواصل معنا لتسوية الحساب. شكرًا لك.",
                            isDefault = true,
                            category = "REMINDER"
                        ),
                        SmsTemplateEntity(
                            name = "تذكير قبل موعد الاستحقاق",
                            body = "عزيزي {اسم_العميل}، نود تذكيرك بقرب موعد استحقاق رصيدك البالغ {الرصيد} بتاريخ {تاريخ_الاستحقاق}. تحيات {اسم_المتجر}.",
                            isDefault = false,
                            category = "BEFORE_DUE"
                        ),
                        SmsTemplateEntity(
                            name = "إشعار تأخر سداد",
                            body = "عزيزي {اسم_العميل}، نذكرك بتجاوز موعد استحقاق رصيدك البالغ {الرصيد} (تاريخ الاستحقاق: {تاريخ_الاستحقاق}). للتواصل: {رقم_التواصل} - {اسم_المتجر}.",
                            isDefault = false,
                            category = "AFTER_DUE"
                        ),
                        SmsTemplateEntity(
                            name = "شكر على السداد",
                            body = "شكرًا لك {اسم_العميل} على سدادك. إجمالي المدفوعات: {إجمالي_المدفوعات}، والرصيد المتبقي: {الرصيد}. تحيات {اسم_المتجر}.",
                            isDefault = false,
                            category = "PAYMENT_THANKS"
                        ),
                        SmsTemplateEntity(
                            name = "English Reminder (Default)",
                            body = "Hello {اسم_العميل}, This is a friendly reminder that your outstanding balance with us is {الرصيد}. We kindly ask you to settle your account. Thank you for your business.",
                            isDefault = false,
                            category = "REMINDER"
                        )
                    )
                )
            }
        }
    }
}
