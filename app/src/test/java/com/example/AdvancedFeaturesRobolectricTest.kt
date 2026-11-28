package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.models.BatchItemStatus
import com.example.models.CardStyleOption
import com.example.models.CustomerEntity
import com.example.models.CustomerGroupEntity
import com.example.models.IconStyleOption
import com.example.models.NotificationPreferenceEntity
import com.example.models.NotificationType
import com.example.models.PaymentMethod
import com.example.models.ReminderPhase
import com.example.models.ScheduledMessageEntity
import com.example.models.SettingsEntity
import com.example.models.SmsMethod
import com.example.notifications.NotificationHelper
import com.example.repositories.LedgerRepository
import com.example.sms.SmsTemplateEngine
import com.example.utils.Formatters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdvancedFeaturesRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `room MIGRATION_1_2 preserves existing v1 customers transactions and settings`() : Unit = runBlocking {
        val dbFile = File(context.cacheDir, "v1_migration_test_${System.nanoTime()}.db").apply { delete() }
        try {
            val v1 = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            v1.execSQL("CREATE TABLE IF NOT EXISTS `customers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fullName` TEXT NOT NULL, `phone` TEXT NOT NULL, `altPhone` TEXT NOT NULL, `address` TEXT NOT NULL, `companyName` TEXT NOT NULL, `notes` TEXT NOT NULL, `category` TEXT NOT NULL, `status` TEXT NOT NULL, `creditLimit` REAL NOT NULL, `dueDateMillis` INTEGER, `lastTransactionDateMillis` INTEGER, `isOptedOutSms` INTEGER NOT NULL, `accountNumber` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `updatedAtMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_phone` ON `customers` (`phone`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_fullName` ON `customers` (`fullName`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_status` ON `customers` (`status`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `currencyCode` TEXT NOT NULL, `initialBalance` REAL NOT NULL, `accountNumber` TEXT NOT NULL, `notes` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_accounts_name` ON `accounts` (`name`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `currencies` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `code` TEXT NOT NULL, `nameAr` TEXT NOT NULL, `nameEn` TEXT NOT NULL, `symbol` TEXT NOT NULL, `exchangeRateToBase` REAL NOT NULL, `isBase` INTEGER NOT NULL, `isActive` INTEGER NOT NULL)")
            v1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_currencies_code` ON `currencies` (`code`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `debts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `accountId` INTEGER, `currencyCode` TEXT NOT NULL, `amount` REAL NOT NULL, `dateMillis` INTEGER NOT NULL, `dueDateMillis` INTEGER, `description` TEXT NOT NULL, `notes` TEXT NOT NULL, `referenceNumber` TEXT NOT NULL, `invoiceId` INTEGER, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_customerId` ON `debts` (`customerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_dateMillis` ON `debts` (`dateMillis`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `accountId` INTEGER, `currencyCode` TEXT NOT NULL, `amount` REAL NOT NULL, `dateMillis` INTEGER NOT NULL, `paymentMethod` TEXT NOT NULL, `referenceNumber` TEXT NOT NULL, `transferId` INTEGER, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_customerId` ON `payments` (`customerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_payments_dateMillis` ON `payments` (`dateMillis`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `opening_balances` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `amount` REAL NOT NULL, `dateMillis` INTEGER NOT NULL, `sourceDescription` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_opening_balances_customerId` ON `opening_balances` (`customerId`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `adjustments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `amount` REAL NOT NULL, `isDebit` INTEGER NOT NULL, `dateMillis` INTEGER NOT NULL, `reason` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_adjustments_customerId` ON `adjustments` (`customerId`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `transactions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `type` TEXT NOT NULL, `sourceId` INTEGER NOT NULL, `accountId` INTEGER, `currencyCode` TEXT NOT NULL, `amount` REAL NOT NULL, `balanceAfter` REAL NOT NULL, `dateMillis` INTEGER NOT NULL, `description` TEXT NOT NULL, `referenceNumber` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_customerId` ON `transactions` (`customerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_dateMillis` ON `transactions` (`dateMillis`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_type` ON `transactions` (`type`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `transfers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `company` TEXT NOT NULL, `referenceNumber` TEXT NOT NULL, `senderName` TEXT NOT NULL, `beneficiaryName` TEXT NOT NULL, `phone` TEXT NOT NULL, `amount` REAL NOT NULL, `currencyCode` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `linkedCustomerId` INTEGER, `status` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transfers_company_referenceNumber` ON `transfers` (`company`, `referenceNumber`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_linkedCustomerId` ON `transfers` (`linkedCustomerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_transfers_status` ON `transfers` (`status`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `sms_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER, `customerName` TEXT NOT NULL, `phoneNumber` TEXT NOT NULL, `messageBody` TEXT NOT NULL, `method` TEXT NOT NULL, `status` TEXT NOT NULL, `errorMessage` TEXT NOT NULL, `sentAtMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_logs_customerId` ON `sms_logs` (`customerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_sms_logs_sentAtMillis` ON `sms_logs` (`sentAtMillis`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `sms_templates` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `body` TEXT NOT NULL, `isDefault` INTEGER NOT NULL, `category` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `customerId` INTEGER NOT NULL, `dueDateMillis` INTEGER NOT NULL, `overdueDaysThreshold` INTEGER NOT NULL, `lastRemindedAtMillis` INTEGER, `reminderCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `notes` TEXT NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_customerId` ON `reminders` (`customerId`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `app_settings` (`id` INTEGER NOT NULL, `storeName` TEXT NOT NULL, `contactPhone` TEXT NOT NULL, `defaultCurrencyCode` TEXT NOT NULL, `allowCreditBalances` INTEGER NOT NULL, `overdueDaysGrace` INTEGER NOT NULL, `minReminderIntervalHours` INTEGER NOT NULL, `defaultSmsMethod` TEXT NOT NULL, `themeMode` TEXT NOT NULL, `languageCode` TEXT NOT NULL, `accentTheme` TEXT NOT NULL, `autoRemindersEnabled` INTEGER NOT NULL, PRIMARY KEY(`id`))")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `audit_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `actionType` TEXT NOT NULL, `entityType` TEXT NOT NULL, `entityId` INTEGER NOT NULL, `summary` TEXT NOT NULL, `details` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_audit_logs_timestampMillis` ON `audit_logs` (`timestampMillis`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `backup_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fileName` TEXT NOT NULL, `fileUri` TEXT NOT NULL, `action` TEXT NOT NULL, `customerCount` INTEGER NOT NULL, `transactionCount` INTEGER NOT NULL, `status` TEXT NOT NULL, `message` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE TABLE IF NOT EXISTS `import_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fileName` TEXT NOT NULL, `fileType` TEXT NOT NULL, `totalRows` INTEGER NOT NULL, `importedCustomers` INTEGER NOT NULL, `importedTransactions` INTEGER NOT NULL, `skippedDuplicates` INTEGER NOT NULL, `errorCount` INTEGER NOT NULL, `errorDetails` TEXT NOT NULL, `status` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `products` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sku` TEXT NOT NULL, `name` TEXT NOT NULL, `category` TEXT NOT NULL, `unit` TEXT NOT NULL, `costPrice` REAL NOT NULL, `sellPrice` REAL NOT NULL, `stockQuantity` REAL NOT NULL, `minStockAlert` REAL NOT NULL, `notes` TEXT NOT NULL, `updatedAtMillis` INTEGER NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_products_name` ON `products` (`name`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_products_sku` ON `products` (`sku`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `inventory_movements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `productId` INTEGER NOT NULL, `type` TEXT NOT NULL, `quantity` REAL NOT NULL, `unitCost` REAL NOT NULL, `reason` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, FOREIGN KEY(`productId`) REFERENCES `products`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_movements_productId` ON `inventory_movements` (`productId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_inventory_movements_dateMillis` ON `inventory_movements` (`dateMillis`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `invoices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceNumber` TEXT NOT NULL, `customerId` INTEGER, `customerName` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `dueDateMillis` INTEGER, `subtotal` REAL NOT NULL, `discount` REAL NOT NULL, `tax` REAL NOT NULL, `totalAmount` REAL NOT NULL, `paidAmount` REAL NOT NULL, `currencyCode` TEXT NOT NULL, `status` TEXT NOT NULL, `itemsJson` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdDebtId` INTEGER)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_invoices_customerId` ON `invoices` (`customerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_invoices_invoiceNumber` ON `invoices` (`invoiceNumber`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `vouchers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `voucherNumber` TEXT NOT NULL, `type` TEXT NOT NULL, `partyName` TEXT NOT NULL, `customerId` INTEGER, `accountId` INTEGER, `amount` REAL NOT NULL, `currencyCode` TEXT NOT NULL, `paymentMethod` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `description` TEXT NOT NULL, `notes` TEXT NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_vouchers_customerId` ON `vouchers` (`customerId`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_vouchers_dateMillis` ON `vouchers` (`dateMillis`)")

            v1.execSQL("CREATE TABLE IF NOT EXISTS `expenses_income` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `category` TEXT NOT NULL, `accountId` INTEGER, `amount` REAL NOT NULL, `currencyCode` TEXT NOT NULL, `dateMillis` INTEGER NOT NULL, `title` TEXT NOT NULL, `notes` TEXT NOT NULL)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_income_dateMillis` ON `expenses_income` (`dateMillis`)")
            v1.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_income_type` ON `expenses_income` (`type`)")

            // Insert sample v1 data
            val now = System.currentTimeMillis()
            v1.execSQL("INSERT INTO customers (id, fullName, phone, altPhone, address, companyName, notes, category, status, creditLimit, dueDateMillis, lastTransactionDateMillis, isOptedOutSms, accountNumber, createdAtMillis, updatedAtMillis) VALUES (1, 'عميل قديم', '0509988776', '', 'صنعاء', '', '', 'VIP', 'ACTIVE', 0.0, NULL, $now, 0, 'ACC-0001', $now, $now)")
            v1.execSQL("INSERT INTO transactions (id, customerId, type, sourceId, accountId, currencyCode, amount, balanceAfter, dateMillis, description, referenceNumber, notes, createdAtMillis) VALUES (1, 1, 'DEBT', 1, NULL, 'SAR', 1500.0, 1500.0, $now, 'دين سابق', '', '', $now)")
            v1.execSQL("INSERT INTO app_settings (id, storeName, contactPhone, defaultCurrencyCode, allowCreditBalances, overdueDaysGrace, minReminderIntervalHours, defaultSmsMethod, themeMode, languageCode, accentTheme, autoRemindersEnabled) VALUES (1, 'متجر الأصيل', '0501112233', 'SAR', 0, 2, 24, 'INTENT_APP', 'light', 'ar', 'blue_turquoise', 1)")
            v1.version = 1
            v1.close()

            val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6)
                .allowMainThreadQueries()
                .build()
            try {
                val customers = migratedDb.customerDao().getAllCustomersOnce()
                assertEquals(1, customers.size)
                assertEquals("عميل قديم", customers.first().fullName)

                val migratedRepo = LedgerRepository(migratedDb)
                assertEquals(1500.0, migratedRepo.computeCurrentBalanceInternal(1L), 0.01)

                val settings = migratedDb.systemDao().getSettingsOnce()!!
                assertEquals("متجر الأصيل", settings.storeName)
                assertEquals(20, settings.batchSizeLimit)
                assertEquals("FILLED", settings.iconStyle)
                assertTrue(settings.biometricLockEnabled)

                // New v2 & v5 tables work seamlessly
                val groupId = migratedRepo.saveCustomerGroup(CustomerGroupEntity(name = "كبار العملاء", memberIdsCsv = "1"))
                assertTrue(groupId > 0)
                val supplierId = migratedRepo.saveSupplier(com.example.models.SupplierEntity(name = "مورد النخبة", phone = "0550001122"))
                assertTrue(supplierId > 0)
            } finally {
                migratedDb.close()
            }
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun `batch division enforces max 20 recipients per batch and substitutes due date`() : Unit = runBlocking {
        val now = System.currentTimeMillis()
        val dueDate = now + TimeUnit.DAYS.toMillis(3)
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "سعيد", phone = "0501234500", dueDateMillis = dueDate),
            openingBalance = 420.0
        ).getOrThrow()

        val summary = repo.getFreshCustomerSummary(cid)!!
        val settings = SettingsEntity(storeName = "متجر الخير", contactPhone = "0509999999", languageCode = "ar")
        val template = "مرحباً {اسم_العميل} رصيدك {الرصيد} يستحق في {تاريخ_الاستحقاق} - {اسم_المتجر}"
        val rendered = SmsTemplateEngine.renderMessage(template, summary, settings, "ر.س", now)
        assertTrue(rendered.contains("سعيد"))
        assertTrue(rendered.contains("420"))
        assertTrue(rendered.contains("متجر الخير"))
        assertFalse(rendered.contains("{تاريخ_الاستحقاق}"))

        fun buildValidations(count: Int) = (1..count).map { idx ->
            val fake = summary.copy(customer = summary.customer.copy(id = idx.toLong(), fullName = "عميل $idx", phone = "050000${idx.toString().padStart(4, '0')}"))
            SmsTemplateEngine.validateRecipients(listOf(fake), template, settings, "ر.س").first()
        }

        val d1 = SmsTemplateEngine.divideIntoBatches(buildValidations(1), 50)
        assertEquals(20, d1.batchSize)
        assertEquals(1, d1.totalBatches)

        val d20 = SmsTemplateEngine.divideIntoBatches(buildValidations(20), 20)
        assertEquals(1, d20.totalBatches)
        assertEquals(20, d20.batches.first().size)

        val d40 = SmsTemplateEngine.divideIntoBatches(buildValidations(40), 20)
        assertEquals(2, d40.totalBatches)
        assertEquals(20, d40.batches[0].size)
        assertEquals(20, d40.batches[1].size)

        val d100 = SmsTemplateEngine.divideIntoBatches(buildValidations(100), 99)
        assertEquals(5, d100.totalBatches)
        assertTrue(d100.batches.all { it.size <= SmsTemplateEngine.MAX_BATCH_SIZE })
    }

    @Test
    fun `createSmsBatch and duplicate resend guard with retry failed work properly`() : Unit = runBlocking {
        val ids = (1..25).map { idx ->
            repo.addCustomer(
                CustomerEntity(fullName = "عميل دفعة $idx", phone = "055000${idx.toString().padStart(4, '0')}"),
                openingBalance = 100.0 + idx
            ).getOrThrow()
        }

        val batchId = repo.createSmsBatch(
            name = "حملة اختبارية",
            recipientIds = ids,
            templateBody = "مرحباً {اسم_العميل}، رصيدك {الرصيد}",
            method = SmsMethod.DIRECT_SMS.name
        ).getOrThrow()

        val batch = db.messagingDao().getSmsBatchById(batchId)!!
        assertEquals(25, batch.totalRecipients)
        assertEquals(2, batch.totalBatches)

        val items = db.messagingDao().getBatchItemsOnce(batchId)
        assertEquals(20, items.count { it.batchNumber == 1 })
        assertEquals(5, items.count { it.batchNumber == 2 })

        // Mark item 0 as SENT_REQUESTED and item 1 as FAILED
        repo.updateBatchItem(items[0].copy(status = BatchItemStatus.SENT_REQUESTED.name, attemptCount = 1))
        repo.updateBatchItem(items[1].copy(status = BatchItemStatus.FAILED.name, attemptCount = 1, errorMessage = "Radio off"))
        repo.refreshBatchCounters(batchId)

        // Retry only failed (must NOT resend item 0)
        repo.resetFailedBatchItems(batchId, includeAlreadyProcessed = false)
        val afterRetry = db.messagingDao().getBatchItemsOnce(batchId)
        assertEquals(BatchItemStatus.SENT_REQUESTED.name, afterRetry[0].status)
        assertEquals(BatchItemStatus.PENDING.name, afterRetry[1].status)

        // Explicit authorization to resend already processed items
        repo.resetFailedBatchItems(batchId, includeAlreadyProcessed = true)
        val afterAuthorizedResend = db.messagingDao().getBatchItemsOnce(batchId)
        assertEquals(BatchItemStatus.PENDING.name, afterAuthorizedResend[0].status)
    }

    @Test
    fun `three phase reminders evaluate BEFORE_DUE ON_DUE AFTER_DUE and auto stop on full payment`() : Unit = runBlocking {
        val now = System.currentTimeMillis()
        repo.updateSettings(
            repo.getSettings().copy(
                overdueDaysGrace = 0,
                reminderDaysBeforeDue = 3,
                maxReminderCount = 3,
                minReminderIntervalHours = 0
            )
        )

        val cBefore = repo.addCustomer(
            CustomerEntity(fullName = "قبل الموعد", phone = "0510000001", dueDateMillis = now + TimeUnit.DAYS.toMillis(2)),
            openingBalance = 300.0
        ).getOrThrow()
        val cOnDue = repo.addCustomer(
            CustomerEntity(fullName = "يوم الاستحقاق", phone = "0510000002", dueDateMillis = now),
            openingBalance = 400.0
        ).getOrThrow()
        val cAfter = repo.addCustomer(
            CustomerEntity(fullName = "متأخر 4 أيام", phone = "0510000003", dueDateMillis = now - TimeUnit.DAYS.toMillis(4)),
            openingBalance = 500.0
        ).getOrThrow()
        val cOptOut = repo.addCustomer(
            CustomerEntity(fullName = "ملغي تذكير", phone = "0510000004", dueDateMillis = now - TimeUnit.DAYS.toMillis(5), isOptedOutSms = true),
            openingBalance = 500.0
        ).getOrThrow()

        val evals = repo.evaluateReminders(now)
        assertEquals(ReminderPhase.BEFORE_DUE, evals.first { it.summary.customer.id == cBefore }.phase)
        assertEquals(ReminderPhase.ON_DUE, evals.first { it.summary.customer.id == cOnDue }.phase)
        val afterEval = evals.first { it.summary.customer.id == cAfter }
        assertEquals(ReminderPhase.AFTER_DUE, afterEval.phase)
        assertTrue(afterEval.daysDelta >= 4)
        assertFalse(evals.first { it.summary.customer.id == cOptOut }.canSendNow)

        // Record reminder sent then pay full balance -> must auto-stop reminders
        repo.markReminderSent(cAfter, now - TimeUnit.DAYS.toMillis(4), ReminderPhase.AFTER_DUE)
        repo.recordPayment(cAfter, 500.0, now, PaymentMethod.CASH.name, "REC-FULL", "", "SAR", null).getOrThrow()

        val stopped = db.messagingDao().getReminderForCustomer(cAfter)!!
        assertEquals("STOPPED_PAID", stopped.status)
        assertFalse(repo.evaluateReminders(now).any { it.summary.customer.id == cAfter })
    }

    @Test
    fun `scheduled sms incoming logs notifications DND theme icons and PIN hash work reliably`() : Unit = runBlocking {
        // Incoming & scheduled SMS
        val cid = repo.addCustomer(CustomerEntity(fullName = "نورة", phone = "0521234567"), openingBalance = 200.0).getOrThrow()
        repo.logIncomingSms("0521234567", "نورة", "تم التحويل الآن", cid)
        repo.saveScheduledMessage(
            ScheduledMessageEntity(
                customerId = cid,
                customerName = "نورة",
                phoneNumber = "0521234567",
                messageBody = "تذكير مجدول",
                scheduledAtMillis = System.currentTimeMillis() + 60_000L
            )
        )
        val incomingLogs = repo.allSmsLogsFlow.first().filter { it.direction == "INCOMING" }
        assertEquals(1, incomingLogs.size)
        val pendingScheduled = repo.scheduledMessagesFlow.first().filter { it.status == "PENDING" }
        assertEquals(1, pendingScheduled.size)
        val stats = repo.smsPerformanceStatsFlow.first()
        assertEquals(0, stats.failed)

        // DND window checks (including overnight wraparound)
        assertTrue(NotificationHelper.isWithinDnd(22, 7, 23))
        assertTrue(NotificationHelper.isWithinDnd(22, 7, 5))
        assertFalse(NotificationHelper.isWithinDnd(22, 7, 12))
        assertTrue(NotificationHelper.isWithinDnd(9, 17, 11))
        assertFalse(NotificationHelper.isWithinDnd(9, 17, 19))

        // Notification preferences + read/delete
        repo.updateNotificationPreference(NotificationPreferenceEntity(type = NotificationType.NEW_DEBT.name, enabled = false))
        val skippedId = repo.logNotification(NotificationType.NEW_DEBT, "Should skip", "Disabled type")
        assertEquals(-1L, skippedId)

        val loggedId = repo.logNotification(NotificationType.NEW_PAYMENT, "دفعة جديدة", "تم استلام 200")
        assertTrue(loggedId > 0)
        assertEquals(1, repo.unreadNotificationCountFlow.first())
        repo.markNotificationRead(loggedId)
        assertEquals(0, repo.unreadNotificationCountFlow.first())

        // Appearance customization & PIN hash persistence
        val pinHash = Formatters.sha256Hex("2468")
        assertEquals(64, pinHash.length)
        assertEquals(pinHash, Formatters.sha256Hex("2468"))

        repo.updateSettings(
            repo.getSettings().copy(
                accentTheme = "custom",
                primaryColorHex = "#1E3A8A",
                cardStyle = CardStyleOption.ELEVATED.name,
                iconStyle = IconStyleOption.ROUNDED.name,
                fontScale = 1.15f,
                pinLockEnabled = true,
                pinCodeHash = pinHash
            )
        )
        val reloaded = repo.getSettings()
        assertEquals("#1E3A8A", reloaded.primaryColorHex)
        assertEquals(IconStyleOption.ROUNDED.name, reloaded.iconStyle)
        assertEquals(1.15f, reloaded.fontScale, 0.001f)
        assertTrue(reloaded.pinLockEnabled)
    }
}
