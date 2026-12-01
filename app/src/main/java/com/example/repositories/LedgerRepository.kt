package com.example.repositories

import androidx.room.withTransaction
import com.example.database.AppDatabase
import com.example.models.AccountEntity
import com.example.models.AccountWithBalance
import com.example.models.AdjustmentEntity
import com.example.models.AuditLogEntity
import com.example.models.BackupHistoryEntity
import com.example.models.BatchItemStatus
import com.example.models.BatchStatus
import com.example.models.CategoryBudgetEntity
import com.example.models.CurrencyEntity
import com.example.models.CustomerEntity
import com.example.models.CustomerGroupEntity
import com.example.models.CustomerStatus
import com.example.models.CustomerSummary
import com.example.models.DashboardMetrics
import com.example.models.DebtEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.ImportBatchAuditEntity
import com.example.models.ImportBatchEntity
import com.example.models.ImportHistoryEntity
import com.example.models.ImportMode
import com.example.models.InventoryMovementEntity
import com.example.models.InvoiceEntity
import com.example.models.InvoiceLineItem
import com.example.models.NotificationItemEntity
import com.example.models.NotificationPreferenceEntity
import com.example.models.NotificationType
import com.example.models.OpeningBalanceEntity
import com.example.models.PaymentEntity
import com.example.models.PaymentMethod
import com.example.models.ProductEntity
import com.example.models.RecurringInvoiceEntity
import com.example.models.ReminderEntity
import com.example.models.ReminderEvaluation
import com.example.models.ReminderPhase
import com.example.models.ScheduledMessageEntity
import com.example.models.SettingsEntity
import com.example.models.SmsBatchEntity
import com.example.models.SmsBatchItemEntity
import com.example.models.SmsLogEntity
import com.example.models.SmsLogStatus
import com.example.models.SmsPerformanceStats
import com.example.importexport.ItemsImportPreview
import com.example.importexport.ItemsImportReport
import com.example.models.DuplicateAction
import com.example.models.EmployeeEntity
import com.example.models.SupplierInvoiceEntity
import com.example.models.AnnualInventoryClosureEntity
import com.example.models.SmsTemplateEntity
import com.example.models.SupplierEntity
import com.example.models.TechnicalErrorLogEntity
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.models.TransferEntity
import com.example.models.TransferStatus
import com.example.models.VoucherEntity
import com.example.sms.SmsTemplateEngine
import com.example.utils.Formatters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Calendar
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

class LedgerRepository(private val db: AppDatabase) {
    private val customerDao = db.customerDao()
    private val accountingDao = db.accountingDao()
    private val opsDao = db.operationsDao()
    private val msgDao = db.messagingDao()
    private val systemDao = db.systemDao()

    private val json = Json { ignoreUnknownKeys = true }

    private fun nextDocumentCode(prefix: String, timeMillis: Long = System.currentTimeMillis()): String {
        val seq = (docSequence.incrementAndGet() % 1000L).toString().padStart(3, '0')
        return "$prefix-${timeMillis.toString().takeLast(6)}-$seq"
    }

    val settingsFlow: Flow<SettingsEntity> = systemDao.observeSettings().map { it ?: SettingsEntity() }
    val allTransactionsFlow: Flow<List<TransactionEntity>> = accountingDao.observeAllTransactions()
    val allDebtsFlow: Flow<List<DebtEntity>> = accountingDao.observeAllDebts()
    val allPaymentsFlow: Flow<List<PaymentEntity>> = accountingDao.observeAllPayments()
    val allTransfersFlow: Flow<List<TransferEntity>> = opsDao.observeAllTransfers()
    val allCurrenciesFlow: Flow<List<CurrencyEntity>> = opsDao.observeAllCurrencies()
    val allSuppliersFlow: Flow<List<SupplierEntity>> = opsDao.observeAllSuppliers()
    val allEmployeesFlow: Flow<List<EmployeeEntity>> = opsDao.observeAllEmployees()
    val allSupplierInvoicesFlow: Flow<List<SupplierInvoiceEntity>> = opsDao.observeAllSupplierInvoices()
    val allInventoryClosuresFlow: Flow<List<AnnualInventoryClosureEntity>> = opsDao.observeAllInventoryClosures()
    val allProductsFlow: Flow<List<ProductEntity>> = opsDao.observeAllProducts()
    val inventoryMovementsFlow: Flow<List<InventoryMovementEntity>> = opsDao.observeInventoryMovements()
    val allInvoicesFlow: Flow<List<InvoiceEntity>> = opsDao.observeAllInvoices()
    val allVouchersFlow: Flow<List<VoucherEntity>> = opsDao.observeAllVouchers()
    val allExpensesIncomeFlow: Flow<List<ExpenseIncomeEntity>> = opsDao.observeAllExpensesIncome()
    val categoryBudgetsFlow: Flow<List<CategoryBudgetEntity>> = opsDao.observeAllCategoryBudgets()
    val recurringInvoicesFlow: Flow<List<RecurringInvoiceEntity>> = opsDao.observeAllRecurringInvoices()
    val allSmsLogsFlow: Flow<List<SmsLogEntity>> = msgDao.observeAllSmsLogs()
    val allSmsTemplatesFlow: Flow<List<SmsTemplateEntity>> = msgDao.observeAllTemplates()
    val allRemindersFlow: Flow<List<ReminderEntity>> = msgDao.observeAllReminders()
    val customerGroupsFlow: Flow<List<CustomerGroupEntity>> = msgDao.observeCustomerGroups()
    val smsBatchesFlow: Flow<List<SmsBatchEntity>> = msgDao.observeSmsBatches()
    val scheduledMessagesFlow: Flow<List<ScheduledMessageEntity>> = msgDao.observeScheduledMessages()
    val auditLogsFlow: Flow<List<AuditLogEntity>> = accountingDao.observeAuditLogs()
    val backupHistoryFlow: Flow<List<BackupHistoryEntity>> = systemDao.observeBackupHistory()
    val importHistoryFlow: Flow<List<ImportHistoryEntity>> = systemDao.observeImportHistory()
    val importBatchesFlow: Flow<List<ImportBatchEntity>> = systemDao.observeImportBatches()
    val importBatchAuditsFlow: Flow<List<ImportBatchAuditEntity>> = systemDao.observeImportBatchAudits()
    val notificationsFlow: Flow<List<NotificationItemEntity>> = systemDao.observeNotifications()
    val unreadNotificationCountFlow: Flow<Int> = systemDao.observeUnreadNotificationCount()
    val notificationPreferencesFlow: Flow<List<NotificationPreferenceEntity>> = systemDao.observeNotificationPreferences()
    val technicalErrorsFlow: Flow<List<TechnicalErrorLogEntity>> = systemDao.observeTechnicalErrors()

    val smsPerformanceStatsFlow: Flow<SmsPerformanceStats> = allSmsLogsFlow.map { logs ->
        SmsPerformanceStats(
            totalAttempts = logs.size,
            deliveredOrOpened = logs.count {
                it.status == SmsLogStatus.DELIVERED.name || it.status == SmsLogStatus.PREPARED_OPENED_APP.name
            },
            requested = logs.count { it.status == SmsLogStatus.SENT_REQUESTED.name },
            failed = logs.count { it.status == SmsLogStatus.FAILED.name },
            skipped = logs.count {
                it.status == SmsLogStatus.SKIPPED_INVALID.name ||
                    it.status == SmsLogStatus.SKIPPED_OPT_OUT.name ||
                    it.status == SmsLogStatus.SKIPPED_ARCHIVED.name
            }
        )
    }

    val customerSummariesFlow: Flow<List<CustomerSummary>> = combine(
        customerDao.observeAllCustomers(),
        accountingDao.observeAllTransactions(),
        settingsFlow
    ) { customers, transactions, settings ->
        val txByCustomer = transactions.groupBy { it.customerId }
        val now = System.currentTimeMillis()
        customers.map { c ->
            computeCustomerSummary(c, txByCustomer[c.id].orEmpty(), settings.overdueDaysGrace, now)
        }
    }

    val dashboardMetricsFlow: Flow<DashboardMetrics> = combine(
        customerSummariesFlow,
        opsDao.observeAllTransfers()
    ) { summaries, transfers ->
        val activeSummaries = summaries.filter { it.customer.status != CustomerStatus.ARCHIVED.name }
        val pendingTransfers = transfers.filter { it.status == TransferStatus.PENDING.name }
        DashboardMetrics(
            totalDebts = activeSummaries.sumOf { it.totalDebts },
            totalPayments = activeSummaries.sumOf { it.totalPayments },
            outstandingBalances = activeSummaries.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance },
            totalCreditBalances = activeSummaries.filter { it.currentBalance < -0.005 }.sumOf { -it.currentBalance },
            totalCustomers = activeSummaries.size,
            customersWithOutstandingDebts = activeSummaries.count { it.currentBalance > 0.005 },
            overdueCustomersCount = activeSummaries.count { it.isOverdue },
            fullySettledAccounts = activeSummaries.count { it.currentBalance in -0.005..0.005 },
            creditBalanceAccounts = activeSummaries.count { it.currentBalance < -0.005 },
            pendingTransfersCount = pendingTransfers.size,
            pendingTransfersAmount = pendingTransfers.sumOf { it.amount }
        )
    }

    val accountsWithBalancesFlow: Flow<List<AccountWithBalance>> = combine(
        opsDao.observeAllAccounts(),
        accountingDao.observeAllTransactions(),
        opsDao.observeAllVouchers(),
        opsDao.observeAllExpensesIncome()
    ) { accounts, transactions, vouchers, expInc ->
        accounts.map { acc ->
            val txPayments = transactions.filter {
                it.accountId == acc.id &&
                    (it.type == TransactionType.PAYMENT.name || it.type == TransactionType.TRANSFER_PAYMENT.name)
            }.sumOf { it.amount }
            val voucherIn = vouchers.filter { it.accountId == acc.id && it.type == "RECEIPT" && it.customerId == null }
                .sumOf { it.amount }
            val voucherOut = vouchers.filter { it.accountId == acc.id && it.type == "DISBURSEMENT" }
                .sumOf { it.amount }
            val extraIncome = expInc.filter { it.accountId == acc.id && it.type == "INCOME" }.sumOf { it.amount }
            val expenses = expInc.filter { it.accountId == acc.id && it.type == "EXPENSE" }.sumOf { it.amount }
            val balance = acc.initialBalance + txPayments + voucherIn + extraIncome - voucherOut - expenses
            AccountWithBalance(acc, balance)
        }
    }

    fun observeCustomerTransactions(customerId: Long): Flow<List<TransactionEntity>> =
        accountingDao.observeTransactionsForCustomer(customerId)

    fun observeCustomerSummary(customerId: Long): Flow<CustomerSummary?> =
        customerSummariesFlow.map { list -> list.firstOrNull { it.customer.id == customerId } }

    fun observeBatchItems(batchId: Long): Flow<List<SmsBatchItemEntity>> =
        msgDao.observeBatchItems(batchId)

    suspend fun getBatchById(batchId: Long): SmsBatchEntity? = msgDao.getSmsBatchById(batchId)

    suspend fun getBatchItemsOnce(batchId: Long): List<SmsBatchItemEntity> = msgDao.getBatchItemsOnce(batchId)

    /**
     * Fetches the fresh live balance and customer record directly from Room DB
     * immediately before generating a personalized SMS. Never relies on cached UI snapshots.
     */
    suspend fun getFreshCustomerSummary(customerId: Long, nowMillis: Long = System.currentTimeMillis()): CustomerSummary? {
        val customer = customerDao.getCustomerById(customerId) ?: return null
        val txs = accountingDao.getTransactionsForCustomerOnce(customerId)
        val settings = getSettings()
        return computeCustomerSummary(customer, txs, settings.overdueDaysGrace, nowMillis)
    }

    suspend fun getAllCustomerSummariesOnce(nowMillis: Long = System.currentTimeMillis()): List<CustomerSummary> {
        val customers = customerDao.getAllCustomersOnce()
        val txByCustomer = accountingDao.getAllTransactionsOnce().groupBy { it.customerId }
        val settings = getSettings()
        return customers.map { c ->
            computeCustomerSummary(c, txByCustomer[c.id].orEmpty(), settings.overdueDaysGrace, nowMillis)
        }
    }

    suspend fun logBackupHistory(
        fileName: String,
        action: String,
        customerCount: Int,
        transactionCount: Int,
        status: String,
        message: String
    ) {
        systemDao.insertBackupHistory(
            BackupHistoryEntity(
                fileName = fileName,
                action = action,
                customerCount = customerCount,
                transactionCount = transactionCount,
                status = status,
                message = message
            )
        )
    }

    suspend fun getSettings(): SettingsEntity = systemDao.getSettingsOnce() ?: SettingsEntity()

    suspend fun updateSettings(settings: SettingsEntity) {
        systemDao.upsertSettings(settings.copy(id = 1))
        accountingDao.insertAuditLog(
            AuditLogEntity(
                actionType = "SETTINGS_UPDATED",
                entityType = "SETTINGS",
                entityId = 1,
                summary = "Updated application settings"
            )
        )
    }

    // Customer Groups
    suspend fun saveCustomerGroup(group: CustomerGroupEntity): Long = msgDao.insertCustomerGroup(group)
    suspend fun deleteCustomerGroup(group: CustomerGroupEntity) = msgDao.deleteCustomerGroup(group)

    // Batch SMS Management (strictly <= 20 per batch, fresh DB balance per recipient)
    suspend fun createSmsBatch(
        name: String,
        recipientIds: List<Long>,
        templateBody: String,
        method: String
    ): Result<Long> {
        if (recipientIds.isEmpty()) return Result.failure(IllegalArgumentException("No recipients selected"))
        return try {
            val settings = getSettings()
            val currencySymbol = opsDao.getAllCurrenciesOnce()
                .firstOrNull { it.code == settings.defaultCurrencyCode }?.symbol ?: settings.defaultCurrencyCode
            val maxBatch = settings.batchSizeLimit.coerceIn(1, SmsTemplateEngine.MAX_BATCH_SIZE)

            val freshSummaries = recipientIds.distinct().mapNotNull { id -> getFreshCustomerSummary(id) }
            val validations = SmsTemplateEngine.validateRecipients(
                customers = freshSummaries,
                templateBody = templateBody,
                settings = settings,
                currencySymbol = currencySymbol
            )
            val eligible = validations.filter { it.isEligible }
            if (eligible.isEmpty()) {
                return Result.failure(IllegalStateException("No eligible recipients after validating phone/opt-out/archive status"))
            }

            val division = SmsTemplateEngine.divideIntoBatches(eligible, maxBatch)
            val batchId = db.withTransaction {
                val now = System.currentTimeMillis()
                val newBatchId = msgDao.insertSmsBatch(
                    SmsBatchEntity(
                        name = name.ifBlank { "SMS Batch ${Formatters.formatDate(now, settings.languageCode != "en")}" },
                        totalRecipients = division.totalSelected,
                        batchSize = division.batchSize,
                        totalBatches = division.totalBatches,
                        currentBatchIndex = 1,
                        status = BatchStatus.READY.name,
                        templateBody = templateBody,
                        method = method,
                        skippedCount = validations.size - eligible.size,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                val items = mutableListOf<SmsBatchItemEntity>()
                division.batches.forEachIndexed { idx, chunk ->
                    val batchNumber = idx + 1
                    chunk.forEach { v ->
                        items.add(
                            SmsBatchItemEntity(
                                batchId = newBatchId,
                                batchNumber = batchNumber,
                                customerId = v.customer.customer.id,
                                customerName = v.customer.customer.fullName,
                                phoneNumber = Formatters.normalizePhone(v.customer.customer.phone),
                                renderedMessage = v.renderedMessage,
                                status = BatchItemStatus.PENDING.name
                            )
                        )
                    }
                }
                msgDao.insertAllBatchItemsReplace(items)
                newBatchId
            }
            Result.success(batchId)
        } catch (e: Exception) {
            logTechnicalError("createSmsBatch", e.message ?: "Batch creation failed", e.stackTraceToString())
            Result.failure(e)
        }
    }

    suspend fun updateSmsBatch(batch: SmsBatchEntity) =
        msgDao.updateSmsBatch(batch.copy(updatedAtMillis = System.currentTimeMillis()))

    suspend fun updateBatchItem(item: SmsBatchItemEntity) =
        msgDao.updateBatchItem(item)

    suspend fun resetFailedBatchItems(batchId: Long, includeAlreadyProcessed: Boolean = false) {
        val items = msgDao.getBatchItemsOnce(batchId)
        val targets = items.filter {
            it.status == BatchItemStatus.FAILED.name ||
                (includeAlreadyProcessed && it.status != BatchItemStatus.PENDING.name)
        }
        for (item in targets) {
            msgDao.updateBatchItem(item.copy(status = BatchItemStatus.PENDING.name, errorMessage = ""))
        }
        refreshBatchCounters(batchId, keepPausedIfRunning = false)
    }

    suspend fun refreshBatchCounters(batchId: Long, keepPausedIfRunning: Boolean = false) {
        val batch = msgDao.getSmsBatchById(batchId) ?: return
        val items = msgDao.getBatchItemsOnce(batchId)
        val sent = items.count {
            it.status == BatchItemStatus.DELIVERED.name ||
                it.status == BatchItemStatus.SENT_REQUESTED.name ||
                it.status == BatchItemStatus.OPENED_APP.name
        }
        val failed = items.count { it.status == BatchItemStatus.FAILED.name }
        val pending = items.count { it.status == BatchItemStatus.PENDING.name }
        val nextBatchNum = items.firstOrNull { it.status == BatchItemStatus.PENDING.name }?.batchNumber ?: batch.totalBatches
        val newStatus = when {
            pending == 0 -> BatchStatus.COMPLETED.name
            keepPausedIfRunning -> BatchStatus.PAUSED.name
            else -> batch.status
        }
        msgDao.updateSmsBatch(
            batch.copy(
                sentCount = sent,
                failedCount = failed,
                currentBatchIndex = nextBatchNum,
                status = newStatus,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    // Scheduled & Incoming SMS Logs
    suspend fun saveScheduledMessage(msg: ScheduledMessageEntity): Long = msgDao.insertScheduledMessage(msg)
    suspend fun updateScheduledMessageStatus(msg: ScheduledMessageEntity, status: String) =
        msgDao.updateScheduledMessage(msg.copy(status = status))
    suspend fun deleteScheduledMessage(msg: ScheduledMessageEntity) = msgDao.deleteScheduledMessage(msg)

    suspend fun logIncomingSms(
        phoneNumber: String,
        customerName: String,
        messageBody: String,
        customerId: Long? = null
    ): Long {
        return msgDao.insertSmsLog(
            SmsLogEntity(
                customerId = customerId,
                customerName = customerName,
                phoneNumber = Formatters.normalizePhone(phoneNumber).ifBlank { phoneNumber },
                messageBody = messageBody,
                method = "MANUAL_INCOMING",
                status = SmsLogStatus.DELIVERED.name,
                direction = "INCOMING",
                category = "GENERAL"
            )
        )
    }

    // Notifications & Preferences
    suspend fun logNotification(
        type: NotificationType,
        title: String,
        body: String,
        targetRoute: String = "",
        targetId: Long = -1L
    ): Long {
        val pref = systemDao.getNotificationPreference(type.name)
        if (pref != null && !pref.enabled) return -1L
        return systemDao.insertNotification(
            NotificationItemEntity(
                type = type.name,
                title = title,
                body = body,
                targetRoute = targetRoute,
                targetId = targetId
            )
        )
    }

    suspend fun markNotificationRead(id: Long) = systemDao.markNotificationRead(id)
    suspend fun markAllNotificationsRead() = systemDao.markAllNotificationsRead()
    suspend fun deleteOldNotifications(olderThanDays: Int) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(olderThanDays.toLong().coerceAtLeast(1))
        systemDao.deleteOldNotifications(cutoff)
    }
    suspend fun clearAllNotifications() = systemDao.clearAllNotifications()
    suspend fun updateNotificationPreference(pref: NotificationPreferenceEntity) = systemDao.upsertNotificationPreference(pref)

    suspend fun logTechnicalError(source: String, message: String, stackTrace: String = "") {
        systemDao.insertTechnicalError(
            TechnicalErrorLogEntity(
                source = source,
                message = message,
                stackTrace = stackTrace.take(1500)
            )
        )
    }
    suspend fun clearTechnicalErrors() = systemDao.clearTechnicalErrors()

    suspend fun findSimilarCustomers(name: String, phone: String, excludeId: Long? = null): List<CustomerEntity> {
        val cleanPhone = Formatters.normalizePhone(phone)
        val all = customerDao.getAllCustomersOnce()
        return all.filter { c ->
            if (excludeId != null && c.id == excludeId) return@filter false
            val phoneMatch = cleanPhone.isNotBlank() && Formatters.normalizePhone(c.phone) == cleanPhone
            val nameMatch = name.trim().isNotBlank() &&
                (c.fullName.trim().equals(name.trim(), ignoreCase = true) ||
                    c.fullName.contains(name.trim(), ignoreCase = true))
            phoneMatch || nameMatch
        }
    }

    suspend fun addCustomer(
        customer: CustomerEntity,
        openingBalance: Double = 0.0,
        currencyCode: String = "SAR"
    ): Result<Long> {
        if (customer.fullName.isBlank()) {
            return Result.failure(IllegalArgumentException("Customer name is required"))
        }
        val normalizedPhone = Formatters.normalizePhone(customer.phone)
        if (normalizedPhone.isBlank() || !Formatters.isValidPhone(normalizedPhone)) {
            return Result.failure(IllegalArgumentException("Valid phone number is required"))
        }
        return try {
            val id = db.withTransaction {
                val now = System.currentTimeMillis()
                val newId = customerDao.insertCustomer(
                    customer.copy(
                        fullName = customer.fullName.trim(),
                        phone = normalizedPhone,
                        altPhone = Formatters.normalizePhone(customer.altPhone),
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                val acctNum = customer.accountNumber.ifBlank { "ACC-${newId.toString().padStart(4, '0')}" }
                customerDao.updateCustomer(
                    customer.copy(
                        id = newId,
                        fullName = customer.fullName.trim(),
                        phone = normalizedPhone,
                        altPhone = Formatters.normalizePhone(customer.altPhone),
                        accountNumber = acctNum,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                if (openingBalance > 0.0) {
                    insertOpeningBalanceInternal(
                        customerId = newId,
                        amount = openingBalance,
                        currencyCode = currencyCode,
                        dateMillis = now,
                        sourceDescription = "Opening Balance",
                        notes = customer.notes
                    )
                }
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "CUSTOMER_CREATED",
                        entityType = "CUSTOMER",
                        entityId = newId,
                        summary = "Created customer: ${customer.fullName.trim()}"
                    )
                )
                newId
            }
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateCustomer(customer: CustomerEntity): Result<Unit> {
        if (customer.fullName.isBlank()) {
            return Result.failure(IllegalArgumentException("Customer name is required"))
        }
        val normalizedPhone = Formatters.normalizePhone(customer.phone)
        if (!Formatters.isValidPhone(normalizedPhone)) {
            return Result.failure(IllegalArgumentException("Valid phone number is required"))
        }
        val cleanName = customer.fullName.trim()
        return try {
            db.withTransaction {
                customerDao.updateCustomer(
                    customer.copy(
                        fullName = cleanName,
                        phone = normalizedPhone,
                        altPhone = Formatters.normalizePhone(customer.altPhone),
                        isManuallyModified = true,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                opsDao.updateInvoiceCustomerName(customer.id, cleanName)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "CUSTOMER_UPDATED",
                        entityType = "CUSTOMER",
                        entityId = customer.id,
                        summary = "Updated customer: $cleanName ($normalizedPhone)"
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setCustomerArchived(customerId: Long, archived: Boolean) {
        val status = if (archived) CustomerStatus.ARCHIVED.name else CustomerStatus.ACTIVE.name
        db.withTransaction {
            customerDao.updateStatus(customerId, status)
            customerDao.markCustomerManuallyModified(customerId)
            accountingDao.insertAuditLog(
                AuditLogEntity(
                    actionType = if (archived) "CUSTOMER_ARCHIVED" else "CUSTOMER_RESTORED",
                    entityType = "CUSTOMER",
                    entityId = customerId,
                    summary = if (archived) "Archived customer #$customerId" else "Restored customer #$customerId"
                )
            )
        }
    }

    suspend fun recordDebt(
        customerId: Long,
        amount: Double,
        dateMillis: Long,
        dueDateMillis: Long?,
        description: String,
        notes: String,
        currencyCode: String = "SAR",
        accountId: Long? = null,
        referenceNumber: String = "",
        invoiceId: Long? = null
    ): Result<Long> {
        if (amount <= 0.0) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        return try {
            val txId = db.withTransaction {
                val dup = accountingDao.countSimilarRecentTransactions(
                    customerId,
                    TransactionType.DEBT.name,
                    amount,
                    dateMillis
                )
                if (dup > 0 && referenceNumber.isBlank()) {
                    throw IllegalStateException("Duplicate debt entry detected within the last minute")
                }
                val effectiveAccountId = accountId ?: opsDao.getAllAccountsOnce().firstOrNull { it.isDefault }?.id
                val id = insertDebtInternal(
                    customerId = customerId,
                    amount = amount,
                    dateMillis = dateMillis,
                    dueDateMillis = dueDateMillis,
                    description = description,
                    notes = notes,
                    currencyCode = currencyCode,
                    accountId = effectiveAccountId,
                    referenceNumber = referenceNumber,
                    invoiceId = invoiceId
                )
                if (dueDateMillis != null) {
                    val existing = customerDao.getCustomerById(customerId)
                    if (existing != null) {
                        customerDao.updateCustomer(
                            existing.copy(
                                dueDateMillis = dueDateMillis,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                }
                recalculateCustomerRunningBalancesInternal(customerId)
                val cust = customerDao.getCustomerById(customerId)
                logNotification(
                    type = NotificationType.NEW_DEBT,
                    title = "تسجيل دين جديد • ${cust?.fullName ?: "#$customerId"}",
                    body = "${Formatters.formatAmount(amount, currencyCode)} • ${description.ifBlank { "Debt" }}",
                    targetRoute = "CUSTOMER_DETAILS",
                    targetId = customerId
                )
                id
            }
            Result.success(txId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordPayment(
        customerId: Long,
        amount: Double,
        dateMillis: Long,
        paymentMethod: String,
        referenceNumber: String,
        notes: String,
        currencyCode: String = "SAR",
        accountId: Long? = null,
        issueReceiptBond: Boolean = false
    ): Result<Long> {
        if (amount <= 0.0) return Result.failure(IllegalArgumentException("Payment amount must be greater than zero"))
        return try {
            val txId = db.withTransaction {
                val settings = getSettings()
                val currentBalance = computeCurrentBalanceInternal(customerId)
                if (!settings.allowCreditBalances && amount > currentBalance + 0.005) {
                    throw IllegalStateException("Payment exceeds outstanding balance and credit balances are disabled")
                }
                if (referenceNumber.isNotBlank() && accountingDao.countPaymentByReference(referenceNumber.trim()) > 0) {
                    throw IllegalStateException("Duplicate payment reference number: $referenceNumber")
                }
                val dup = accountingDao.countSimilarRecentTransactions(
                    customerId,
                    TransactionType.PAYMENT.name,
                    amount,
                    dateMillis
                )
                if (dup > 0 && referenceNumber.isBlank()) {
                    throw IllegalStateException("Duplicate payment entry detected within the last minute")
                }
                val effectiveAccountId = accountId ?: opsDao.getAllAccountsOnce().firstOrNull { it.isDefault }?.id
                val id = insertPaymentInternal(
                    customerId = customerId,
                    amount = amount,
                    dateMillis = dateMillis,
                    paymentMethod = paymentMethod,
                    referenceNumber = referenceNumber.trim(),
                    notes = notes,
                    currencyCode = currencyCode,
                    accountId = effectiveAccountId,
                    transferId = null,
                    txType = TransactionType.PAYMENT
                )
                val newBal = recalculateCustomerRunningBalancesInternal(customerId)
                val cust = customerDao.getCustomerById(customerId)
                if (issueReceiptBond) {
                    val voucherNum = referenceNumber.trim().ifBlank { nextDocumentCode("RCV", dateMillis) }
                    opsDao.insertVoucher(
                        VoucherEntity(
                            voucherNumber = voucherNum,
                            type = "RECEIPT",
                            partyName = cust?.fullName ?: "#$customerId",
                            customerId = customerId,
                            accountId = effectiveAccountId,
                            amount = amount,
                            currencyCode = currencyCode,
                            paymentMethod = paymentMethod,
                            dateMillis = dateMillis,
                            description = notes.ifBlank { "Receipt Bond • ${cust?.fullName ?: "#$customerId"}" },
                            notes = notes
                        )
                    )
                }
                logNotification(
                    type = NotificationType.NEW_PAYMENT,
                    title = "تسجيل دفعة • ${cust?.fullName ?: "#$customerId"}",
                    body = "${Formatters.formatAmount(amount, currencyCode)} ($paymentMethod)",
                    targetRoute = "CUSTOMER_DETAILS",
                    targetId = customerId
                )
                if (newBal <= 0.005) {
                    logNotification(
                        type = NotificationType.BALANCE_SETTLED,
                        title = "تصفير الرصيد • ${cust?.fullName ?: "#$customerId"}",
                        body = "تم سداد كامل الرصيد وتوقف التذكير التلقائي",
                        targetRoute = "CUSTOMER_DETAILS",
                        targetId = customerId
                    )
                }
                id
            }
            Result.success(txId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun stopRemindersIfSettled(customerId: Long): Double {
        val bal = computeCurrentBalanceInternal(customerId)
        if (bal <= 0.005) {
            val existing = msgDao.getReminderForCustomer(customerId)
            if (existing != null && existing.status != "STOPPED_PAID") {
                msgDao.insertReminder(
                    existing.copy(
                        status = "STOPPED_PAID",
                        notes = (existing.notes + " [Auto-stopped: settled]").trim()
                    )
                )
            }
        }
        return bal
    }

    suspend fun evaluateReminders(nowMillis: Long = System.currentTimeMillis()): List<ReminderEvaluation> {
        val settings = getSettings()
        val customers = customerDao.getAllCustomersOnce()
        val txs = accountingDao.getAllTransactionsOnce().groupBy { it.customerId }
        val existingReminders = msgDao.getAllRemindersOnce().associateBy { it.customerId }

        val evaluations = mutableListOf<ReminderEvaluation>()
        val nowDay = startOfDayMillis(nowMillis)
        val graceMillis = TimeUnit.DAYS.toMillis(settings.overdueDaysGrace.toLong())

        for (c in customers) {
            val summary = computeCustomerSummary(c, txs[c.id].orEmpty(), settings.overdueDaysGrace, nowMillis)
            val existing = existingReminders[c.id]

            // Stop reminders automatically once balance is zeroed/settled
            if (summary.currentBalance <= 0.005) {
                if (existing != null && existing.status != "STOPPED_PAID") {
                    msgDao.insertReminder(existing.copy(status = "STOPPED_PAID"))
                }
                continue
            }
            if (c.status != CustomerStatus.ACTIVE.name) continue
            val due = c.dueDateMillis ?: continue
            val dueDay = startOfDayMillis(due)
            val daysDelta = TimeUnit.MILLISECONDS.toDays(nowDay - dueDay).toInt()

            val phase: ReminderPhase? = when {
                nowMillis > due + graceMillis -> ReminderPhase.AFTER_DUE
                daysDelta == 0 -> ReminderPhase.ON_DUE
                daysDelta < 0 && (-daysDelta) <= settings.reminderDaysBeforeDue -> ReminderPhase.BEFORE_DUE
                else -> null
            }

            if (phase != null) {
                val maxReached = existing != null && existing.reminderCount >= settings.maxReminderCount
                val inCooldown = existing?.lastRemindedAtMillis != null &&
                    TimeUnit.MILLISECONDS.toHours(nowMillis - existing.lastRemindedAtMillis) < settings.minReminderIntervalHours
                val blockedReason = when {
                    c.isOptedOutSms -> "Opted out"
                    maxReached -> "Max reminders reached (${settings.maxReminderCount})"
                    inCooldown -> "Cooldown active (${settings.minReminderIntervalHours}h)"
                    else -> ""
                }
                evaluations.add(
                    ReminderEvaluation(
                        summary = summary,
                        phase = phase,
                        daysDelta = daysDelta,
                        existingReminder = existing,
                        canSendNow = blockedReason.isBlank(),
                        blockedReason = blockedReason
                    )
                )
            }
        }
        return evaluations.sortedByDescending { it.daysDelta }
    }

    private fun startOfDayMillis(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    suspend fun addTransfer(transfer: TransferEntity): Result<Long> {
        if (transfer.amount <= 0.0) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        if (transfer.referenceNumber.isBlank()) return Result.failure(IllegalArgumentException("Reference number is required"))
        return try {
            val id = db.withTransaction {
                val dup = opsDao.countTransferDuplicate(transfer.company, transfer.referenceNumber.trim())
                if (dup > 0) {
                    throw IllegalStateException("Transfer already exists for ${transfer.company} #${transfer.referenceNumber}")
                }
                val insertedId = opsDao.insertTransfer(
                    transfer.copy(
                        referenceNumber = transfer.referenceNumber.trim(),
                        status = TransferStatus.PENDING.name
                    )
                )
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "TRANSFER_RECORDED",
                        entityType = "TRANSFER",
                        entityId = insertedId,
                        summary = "Recorded ${transfer.company} transfer #${transfer.referenceNumber} (${transfer.amount})"
                    )
                )
                logNotification(
                    type = NotificationType.INCOMING_TRANSFER,
                    title = "حوالة واردة • ${transfer.company}",
                    body = "${transfer.senderName} • ${Formatters.formatAmount(transfer.amount, transfer.currencyCode)}",
                    targetRoute = "TRANSFERS",
                    targetId = insertedId
                )
                insertedId
            }
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun confirmTransferAsPayment(
        transfer: TransferEntity,
        customerId: Long,
        accountId: Long?
    ): Result<Long> {
        if (transfer.status != TransferStatus.PENDING.name) {
            return Result.failure(IllegalStateException("Transfer is already processed"))
        }
        return try {
            val txId = db.withTransaction {
                val settings = getSettings()
                val currentBalance = computeCurrentBalanceInternal(customerId)
                if (!settings.allowCreditBalances && transfer.amount > currentBalance + 0.005) {
                    throw IllegalStateException("Transfer amount exceeds customer balance (enable Credit Balances in Settings to allow)")
                }
                val paymentTxId = insertPaymentInternal(
                    customerId = customerId,
                    amount = transfer.amount,
                    dateMillis = transfer.dateMillis,
                    paymentMethod = PaymentMethod.TRANSFER_COMPANY.name,
                    referenceNumber = "${transfer.company}-${transfer.referenceNumber}",
                    notes = "Transfer from ${transfer.senderName} (${transfer.company}) ${transfer.notes}".trim(),
                    currencyCode = transfer.currencyCode,
                    accountId = accountId,
                    transferId = transfer.id,
                    txType = TransactionType.TRANSFER_PAYMENT
                )
                opsDao.updateTransfer(
                    transfer.copy(
                        linkedCustomerId = customerId,
                        status = TransferStatus.CONFIRMED.name
                    )
                )
                recalculateCustomerRunningBalancesInternal(customerId)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "TRANSFER_CONFIRMED_TO_PAYMENT",
                        entityType = "TRANSFER",
                        entityId = transfer.id,
                        summary = "Confirmed transfer #${transfer.referenceNumber} as payment for customer #$customerId"
                    )
                )
                paymentTxId
            }
            Result.success(txId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun rejectTransfer(transfer: TransferEntity) {
        db.withTransaction {
            opsDao.updateTransfer(transfer.copy(status = TransferStatus.REJECTED.name))
            accountingDao.insertAuditLog(
                AuditLogEntity(
                    actionType = "TRANSFER_REJECTED",
                    entityType = "TRANSFER",
                    entityId = transfer.id,
                    summary = "Rejected transfer #${transfer.referenceNumber}"
                )
            )
        }
    }

    suspend fun saveAccount(account: AccountEntity) {
        db.withTransaction {
            if (account.id == 0L) opsDao.insertAccount(account) else opsDao.updateAccount(account)
        }
    }

    suspend fun saveCurrency(currency: CurrencyEntity) {
        db.withTransaction {
            opsDao.insertCurrency(currency.copy(code = currency.code.uppercase().trim()))
            if (currency.isBase) {
                opsDao.setBaseCurrency(currency.code.uppercase().trim())
            }
        }
    }

    suspend fun saveSupplier(supplier: SupplierEntity): Long {
        return db.withTransaction {
            val now = System.currentTimeMillis()
            val normalized = supplier.copy(
                name = supplier.name.trim(),
                phone = supplier.phone.trim(),
                companyName = supplier.companyName.trim(),
                email = supplier.email.trim(),
                address = supplier.address.trim(),
                taxNumber = supplier.taxNumber.trim(),
                notes = supplier.notes.trim(),
                updatedAtMillis = now
            )
            if (normalized.id == 0L) {
                opsDao.insertSupplier(normalized.copy(createdAtMillis = now))
            } else {
                opsDao.updateSupplier(normalized)
                opsDao.updateProductsSupplierName(normalized.id, normalized.name)
                normalized.id
            }
        }
    }

    suspend fun deleteSupplier(supplier: SupplierEntity) {
        db.withTransaction {
            opsDao.deleteSupplier(supplier)
        }
    }

    suspend fun saveProduct(product: ProductEntity): Long {
        return db.withTransaction {
            val resolvedSupplierName = if (product.supplierId != null && product.supplierName.isBlank()) {
                opsDao.getSupplierById(product.supplierId)?.name.orEmpty()
            } else {
                product.supplierName.trim()
            }
            val cleaned = product.copy(
                name = product.name.trim(),
                sku = product.sku.trim(),
                barcode = product.barcode.trim(),
                category = product.category.trim().ifBlank { "General" },
                unit = product.unit.trim().ifBlank { "PCS" },
                supplierName = resolvedSupplierName,
                notes = product.notes.trim(),
                updatedAtMillis = System.currentTimeMillis()
            )
            val savedId = if (cleaned.id == 0L) {
                val newId = opsDao.insertProduct(cleaned)
                if (cleaned.stockQuantity > 0.0) {
                    opsDao.insertInventoryMovement(
                        InventoryMovementEntity(
                            productId = newId,
                            type = "IN",
                            quantity = cleaned.stockQuantity,
                            unitCost = cleaned.costPrice,
                            reason = "Initial stock"
                        )
                    )
                }
                newId
            } else {
                opsDao.updateProduct(cleaned.copy(isManuallyModified = true))
                cleaned.id
            }
            savedId
        }
    }

    suspend fun deleteProduct(product: ProductEntity) {
        db.withTransaction {
            opsDao.deleteProduct(product)
        }
    }

    suspend fun importProductsBatch(
        preview: ItemsImportPreview,
        duplicateAction: DuplicateAction,
        defaultSupplierId: Long? = null,
        autoCreateSuppliers: Boolean = true,
        importMode: ImportMode = ImportMode.ADD_NEW,
        targetReplaceBatchId: String? = null,
        backupReference: String = "",
        fileSha256: String = ""
    ): ItemsImportReport {
        var imported = 0
        var updated = 0
        var skippedDup = 0
        var invalid = 0
        var createdSuppliers = 0
        var deletedPrior = 0
        var preservedPrior = 0
        val errors = mutableListOf<String>()
        val newBatchId = "ITEMS-${System.currentTimeMillis()}-${(1000..9999).random()}"

        db.withTransaction {
            val defaultSupplier = defaultSupplierId?.let { opsDao.getSupplierById(it) }
            val supplierCache = opsDao.getAllSuppliersOnce()
                .associateBy { it.name.trim().lowercase() }
                .toMutableMap()

            suspend fun resolveSupplier(rowSupplierName: String): Pair<Long?, String> {
                val clean = rowSupplierName.trim()
                if (clean.isBlank()) {
                    return if (defaultSupplier != null) defaultSupplier.id to defaultSupplier.name else null to ""
                }
                val existing = supplierCache[clean.lowercase()] ?: opsDao.findSupplierByName(clean)
                if (existing != null) {
                    supplierCache[clean.lowercase()] = existing
                    return existing.id to existing.name
                }
                if (!autoCreateSuppliers) {
                    return null to clean
                }
                val now = System.currentTimeMillis()
                val newId = opsDao.insertSupplier(
                    SupplierEntity(
                        name = clean,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                val created = SupplierEntity(id = newId, name = clean, createdAtMillis = now, updatedAtMillis = now)
                supplierCache[clean.lowercase()] = created
                createdSuppliers++
                return newId to clean
            }

            if (importMode == ImportMode.REPLACE_BATCH && !targetReplaceBatchId.isNullOrBlank() && preview.parsedRows.any { it.isValid }) {
                val batchProducts = opsDao.getProductsByImportBatch(targetReplaceBatchId)
                for (p in batchProducts) {
                    val movCount = opsDao.countInventoryMovementsForProduct(p.id)
                    val shouldPreserve = p.isManuallyModified || movCount > 1
                    if (shouldPreserve) {
                        opsDao.clearBatchOnProduct(p.id)
                        preservedPrior++
                    } else {
                        opsDao.deleteProduct(p)
                        deletedPrior++
                    }
                }
                systemDao.getImportBatchByBatchId(targetReplaceBatchId)?.let { oldBatch ->
                    systemDao.updateImportBatch(
                        oldBatch.copy(
                            status = if (preservedPrior > 0) "PARTIALLY_DELETED" else "REPLACED",
                            deletedCount = oldBatch.deletedCount + deletedPrior,
                            preservedCount = preservedPrior,
                            deletedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }

            val existingSkuMap = opsDao.getAllProductsOnce()
                .filter { it.sku.isNotBlank() }
                .associateBy { it.sku.trim().lowercase() }
                .toMutableMap()
            val existingNameMap = opsDao.getAllProductsOnce()
                .associateBy { it.name.trim().lowercase() }
                .toMutableMap()

            for (row in preview.parsedRows) {
                if (!row.isValid) {
                    invalid++
                    errors.add("Row #${row.rowIndex}: ${row.validationError}")
                    continue
                }
                val matched = row.sku.takeIf { it.isNotBlank() }?.lowercase()?.let { existingSkuMap[it] }
                    ?: existingNameMap[row.name.trim().lowercase()]

                if (matched != null && duplicateAction == DuplicateAction.SKIP) {
                    skippedDup++
                    continue
                }

                val (supId, supName) = resolveSupplier(row.supplierName)
                val now = System.currentTimeMillis()
                val sourceKey = preview.fileName.trim().lowercase().takeIf { it.isNotBlank() }?.let {
                    "ITEMS_${preview.fileType.trim().uppercase().ifBlank { "TABULAR" }}:$it"
                }.orEmpty()

                if (matched != null && duplicateAction == DuplicateAction.UPDATE_EXISTING) {
                    val updatedEntity = matched.copy(
                        sku = row.sku.ifBlank { matched.sku },
                        barcode = row.barcode.ifBlank { matched.barcode },
                        category = row.category.ifBlank { matched.category },
                        unit = row.unit.ifBlank { matched.unit },
                        costPrice = if (row.costPrice > 0.0) row.costPrice else matched.costPrice,
                        sellPrice = if (row.sellPrice > 0.0) row.sellPrice else matched.sellPrice,
                        stockQuantity = row.stockQuantity,
                        minStockAlert = row.minStockAlert,
                        supplierId = supId ?: matched.supplierId,
                        supplierName = supName.ifBlank { matched.supplierName },
                        notes = row.notes.ifBlank { matched.notes },
                        updatedAtMillis = now
                    )
                    opsDao.updateProduct(updatedEntity)
                    existingNameMap[updatedEntity.name.trim().lowercase()] = updatedEntity
                    if (updatedEntity.sku.isNotBlank()) existingSkuMap[updatedEntity.sku.trim().lowercase()] = updatedEntity
                    updated++
                } else {
                    val newEntity = ProductEntity(
                        sku = row.sku,
                        barcode = row.barcode,
                        name = row.name,
                        category = row.category,
                        unit = row.unit,
                        costPrice = row.costPrice,
                        sellPrice = row.sellPrice,
                        stockQuantity = row.stockQuantity,
                        minStockAlert = row.minStockAlert,
                        supplierId = supId,
                        supplierName = supName,
                        notes = row.notes,
                        updatedAtMillis = now,
                        importSourceKey = sourceKey,
                        importBatchId = newBatchId
                    )
                    val newId = opsDao.insertProduct(newEntity)
                    val saved = newEntity.copy(id = newId)
                    existingNameMap[saved.name.trim().lowercase()] = saved
                    if (saved.sku.isNotBlank()) existingSkuMap[saved.sku.trim().lowercase()] = saved
                    if (saved.stockQuantity > 0.0) {
                        opsDao.insertInventoryMovement(
                            InventoryMovementEntity(
                                productId = newId,
                                type = "IN",
                                quantity = saved.stockQuantity,
                                unitCost = saved.costPrice,
                                reason = "Excel Import (${preview.fileName})"
                            )
                        )
                    }
                    imported++
                }
            }

            systemDao.insertImportBatch(
                ImportBatchEntity(
                    batchId = newBatchId,
                    fileName = preview.fileName,
                    fileFormat = "ITEMS_${preview.fileType}",
                    fileSha256 = fileSha256,
                    operationMode = importMode.name,
                    replacedBatchId = targetReplaceBatchId.orEmpty(),
                    totalDetected = preview.parsedRows.size,
                    insertedCount = imported,
                    updatedCount = updated,
                    skippedDuplicates = skippedDup,
                    invalidCount = invalid,
                    replacedCount = deletedPrior,
                    deletedCount = deletedPrior,
                    preservedCount = preservedPrior,
                    status = if (imported > 0 || updated > 0) "ACTIVE" else "FAILED",
                    backupReference = backupReference
                )
            )
            systemDao.insertImportBatchAudit(
                ImportBatchAuditEntity(
                    batchId = newBatchId,
                    sourceFileName = preview.fileName,
                    operationType = if (importMode == ImportMode.REPLACE_BATCH) "REPLACE" else "ADD",
                    insertedCount = imported,
                    updatedCount = updated,
                    skippedCount = skippedDup,
                    deletedCount = deletedPrior,
                    preservedCount = preservedPrior,
                    failedCount = invalid,
                    errorDetails = errors.take(10).joinToString("\n"),
                    userConfirmed = true,
                    backupReference = backupReference,
                    details = "Products import (${importMode.name})"
                )
            )
            systemDao.insertImportHistory(
                ImportHistoryEntity(
                    fileName = preview.fileName,
                    fileType = "ITEMS_${preview.fileType}",
                    totalRows = preview.parsedRows.size,
                    importedCustomers = imported + updated,
                    importedTransactions = 0,
                    skippedDuplicates = skippedDup,
                    errorCount = invalid,
                    errorDetails = errors.take(10).joinToString("\n"),
                    status = if (errors.isEmpty()) "SUCCESS" else "PARTIAL_SUCCESS"
                )
            )
            accountingDao.insertAuditLog(
                AuditLogEntity(
                    actionType = "ITEMS_EXCEL_IMPORT",
                    entityType = "PRODUCT",
                    summary = "Batch $newBatchId: imported $imported items, updated $updated items, deletedPrior=$deletedPrior, preserved=$preservedPrior from ${preview.fileName}"
                )
            )
        }

        return ItemsImportReport(
            fileName = preview.fileName,
            fileType = preview.fileType,
            totalRows = preview.parsedRows.size,
            importedCount = imported,
            updatedCount = updated,
            skippedDuplicates = skippedDup,
            invalidRows = invalid,
            createdSuppliers = createdSuppliers,
            success = imported > 0 || updated > 0 || invalid == 0,
            errors = errors
        )
    }

    suspend fun adjustInventory(
        productId: Long,
        type: String,
        quantity: Double,
        unitCost: Double,
        reason: String
    ): Result<Unit> {
        if (quantity <= 0.0) return Result.failure(IllegalArgumentException("Quantity must be greater than zero"))
        return try {
            db.withTransaction {
                val product = opsDao.getProductById(productId)
                    ?: throw IllegalStateException("Product not found")
                val newQty = when (type) {
                    "IN" -> product.stockQuantity + quantity
                    "OUT" -> max(0.0, product.stockQuantity - quantity)
                    else -> quantity
                }
                opsDao.updateProduct(
                    product.copy(
                        stockQuantity = newQty,
                        isManuallyModified = true,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                opsDao.insertInventoryMovement(
                    InventoryMovementEntity(
                        productId = productId,
                        type = type,
                        quantity = quantity,
                        unitCost = unitCost,
                        reason = reason
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getInvoiceById(invoiceId: Long): InvoiceEntity? = opsDao.getInvoiceById(invoiceId)

    suspend fun createInvoice(
        customerId: Long?,
        customerName: String,
        items: List<InvoiceLineItem>,
        discount: Double,
        tax: Double,
        paidAmount: Double,
        currencyCode: String,
        dueDateMillis: Long?,
        notes: String,
        accountId: Long? = null,
        dateMillis: Long = System.currentTimeMillis()
    ): Result<Long> {
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Invoice must contain at least one item"))
        if (paidAmount < 0.0 || discount < 0.0 || tax < 0.0) {
            return Result.failure(IllegalArgumentException("Discount, tax, and paid amount cannot be negative"))
        }
        val subtotal = items.sumOf { it.lineTotal }
        val total = max(0.0, subtotal - discount + tax)
        val status = when {
            paidAmount >= total - 0.005 -> "PAID"
            paidAmount > 0.005 -> "PARTIAL"
            else -> "UNPAID"
        }
        return try {
            val id = db.withTransaction {
                val now = System.currentTimeMillis()
                val effectiveDate = if (dateMillis > 0L) dateMillis else now
                val number = nextDocumentCode("INV", now)
                val effectiveAccountId = accountId ?: opsDao.getAllAccountsOnce().firstOrNull { it.isDefault }?.id
                var createdDebtTxId: Long? = null
                if (customerId != null && total > 0.0) {
                    val settings = getSettings()
                    val currentBal = computeCurrentBalanceInternal(customerId)
                    if (!settings.allowCreditBalances && paidAmount > currentBal + total + 0.005) {
                        throw IllegalStateException("Paid amount exceeds total balance and credit balances are disabled")
                    }
                    createdDebtTxId = insertDebtInternal(
                        customerId = customerId,
                        amount = total,
                        dateMillis = effectiveDate,
                        dueDateMillis = dueDateMillis,
                        description = "Invoice $number",
                        notes = notes,
                        currencyCode = currencyCode,
                        accountId = effectiveAccountId,
                        referenceNumber = number,
                        invoiceId = null
                    )
                    if (paidAmount > 0.0) {
                        insertPaymentInternal(
                            customerId = customerId,
                            amount = paidAmount,
                            dateMillis = effectiveDate,
                            paymentMethod = PaymentMethod.CASH.name,
                            referenceNumber = "$number-PAY",
                            notes = "Invoice payment $number",
                            currencyCode = currencyCode,
                            accountId = effectiveAccountId,
                            transferId = null,
                            txType = TransactionType.PAYMENT
                        )
                    }
                    recalculateCustomerRunningBalancesInternal(customerId)
                }
                items.forEach { item ->
                    if (item.productId != null) {
                        val product = opsDao.getProductById(item.productId)
                        if (product != null) {
                            opsDao.updateProduct(
                                product.copy(
                                    stockQuantity = max(0.0, product.stockQuantity - item.quantity),
                                    updatedAtMillis = now
                                )
                            )
                            opsDao.insertInventoryMovement(
                                InventoryMovementEntity(
                                    productId = product.id,
                                    type = "OUT",
                                    quantity = item.quantity,
                                    unitCost = product.costPrice,
                                    reason = "Invoice $number"
                                )
                            )
                        }
                    }
                }
                val invoiceId = opsDao.insertInvoice(
                    InvoiceEntity(
                        invoiceNumber = number,
                        customerId = customerId,
                        customerName = customerName,
                        dateMillis = effectiveDate,
                        dueDateMillis = dueDateMillis,
                        subtotal = subtotal,
                        discount = discount,
                        tax = tax,
                        totalAmount = total,
                        paidAmount = paidAmount,
                        currencyCode = currencyCode,
                        status = status,
                        itemsJson = json.encodeToString(items),
                        notes = notes,
                        createdDebtId = createdDebtTxId
                    )
                )
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "INVOICE_CREATED",
                        entityType = "INVOICE",
                        entityId = invoiceId,
                        summary = "Created invoice $number ($total $currencyCode)"
                    )
                )
                invoiceId
            }
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun updateInvoice(
        invoiceId: Long,
        customerId: Long?,
        customerName: String,
        items: List<InvoiceLineItem>,
        discount: Double,
        tax: Double,
        paidAmount: Double,
        currencyCode: String,
        dueDateMillis: Long?,
        notes: String,
        accountId: Long? = null,
        dateMillis: Long? = null
    ): Result<Long> {
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Invoice must contain at least one item"))
        if (paidAmount < 0.0 || discount < 0.0 || tax < 0.0) {
            return Result.failure(IllegalArgumentException("Discount, tax, and paid amount cannot be negative"))
        }
        val subtotal = items.sumOf { it.lineTotal }
        val total = max(0.0, subtotal - discount + tax)
        val status = when {
            paidAmount >= total - 0.005 -> "PAID"
            paidAmount > 0.005 -> "PARTIAL"
            else -> "UNPAID"
        }
        return try {
            db.withTransaction {
                val old = opsDao.getInvoiceById(invoiceId)
                    ?: throw IllegalStateException("Invoice #$invoiceId not found")
                val now = System.currentTimeMillis()
                val effectiveAccountId = accountId ?: opsDao.getAllAccountsOnce().firstOrNull { it.isDefault }?.id

                // 1. Revert prior inventory deductions from old invoice line items
                val oldItems = runCatching { json.decodeFromString<List<InvoiceLineItem>>(old.itemsJson) }.getOrDefault(emptyList())
                oldItems.forEach { item ->
                    if (item.productId != null) {
                        val product = opsDao.getProductById(item.productId)
                        if (product != null) {
                            opsDao.updateProduct(
                                product.copy(
                                    stockQuantity = product.stockQuantity + item.quantity,
                                    updatedAtMillis = now
                                )
                            )
                            opsDao.insertInventoryMovement(
                                InventoryMovementEntity(
                                    productId = product.id,
                                    type = "IN",
                                    quantity = item.quantity,
                                    unitCost = product.costPrice,
                                    reason = "Invoice ${old.invoiceNumber} edit revert"
                                )
                            )
                        }
                    }
                }

                // 2. Remove old linked ledger debt & payment transactions
                removeInvoiceLedgerEntriesInternal(old)
                if (old.customerId != null) {
                    recalculateCustomerRunningBalancesInternal(old.customerId)
                }

                val effectiveDate = dateMillis?.takeIf { it > 0L } ?: old.dateMillis
                // 3. Validate overpayment policy & create fresh ledger debt + payment for updated invoice
                var newDebtTxId: Long? = null
                if (customerId != null && total > 0.0) {
                    val settings = getSettings()
                    val currentBal = computeCurrentBalanceInternal(customerId)
                    if (!settings.allowCreditBalances && paidAmount > currentBal + total + 0.005) {
                        throw IllegalStateException("Paid amount exceeds total balance and credit balances are disabled")
                    }
                    newDebtTxId = insertDebtInternal(
                        customerId = customerId,
                        amount = total,
                        dateMillis = effectiveDate,
                        dueDateMillis = dueDateMillis,
                        description = "Invoice ${old.invoiceNumber}",
                        notes = notes,
                        currencyCode = currencyCode,
                        accountId = effectiveAccountId,
                        referenceNumber = old.invoiceNumber,
                        invoiceId = old.id
                    )
                    if (paidAmount > 0.0) {
                        insertPaymentInternal(
                            customerId = customerId,
                            amount = paidAmount,
                            dateMillis = effectiveDate,
                            paymentMethod = PaymentMethod.CASH.name,
                            referenceNumber = "${old.invoiceNumber}-PAY",
                            notes = "Invoice payment ${old.invoiceNumber}",
                            currencyCode = currencyCode,
                            accountId = effectiveAccountId,
                            transferId = null,
                            txType = TransactionType.PAYMENT
                        )
                    }
                    recalculateCustomerRunningBalancesInternal(customerId)
                }

                // 4. Deduct inventory for new line items
                items.forEach { item ->
                    if (item.productId != null) {
                        val product = opsDao.getProductById(item.productId)
                        if (product != null) {
                            opsDao.updateProduct(
                                product.copy(
                                    stockQuantity = max(0.0, product.stockQuantity - item.quantity),
                                    updatedAtMillis = now
                                )
                            )
                            opsDao.insertInventoryMovement(
                                InventoryMovementEntity(
                                    productId = product.id,
                                    type = "OUT",
                                    quantity = item.quantity,
                                    unitCost = product.costPrice,
                                    reason = "Invoice ${old.invoiceNumber}"
                                )
                            )
                        }
                    }
                }

                // 5. Persist updated invoice
                opsDao.updateInvoice(
                    old.copy(
                        customerId = customerId,
                        customerName = customerName,
                        dateMillis = effectiveDate,
                        dueDateMillis = dueDateMillis,
                        subtotal = subtotal,
                        discount = discount,
                        tax = tax,
                        totalAmount = total,
                        paidAmount = paidAmount,
                        currencyCode = currencyCode,
                        status = status,
                        itemsJson = json.encodeToString(items),
                        notes = notes,
                        createdDebtId = newDebtTxId
                    )
                )
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "INVOICE_UPDATED",
                        entityType = "INVOICE",
                        entityId = invoiceId,
                        summary = "Updated invoice ${old.invoiceNumber} ($total $currencyCode, paid=$paidAmount)"
                    )
                )
                invoiceId
            }
            Result.success(invoiceId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteInvoice(invoiceId: Long): Result<Unit> {
        return try {
            db.withTransaction {
                val old = opsDao.getInvoiceById(invoiceId)
                    ?: throw IllegalStateException("Invoice #$invoiceId not found")
                val now = System.currentTimeMillis()
                val oldItems = runCatching { json.decodeFromString<List<InvoiceLineItem>>(old.itemsJson) }.getOrDefault(emptyList())
                oldItems.forEach { item ->
                    if (item.productId != null) {
                        val product = opsDao.getProductById(item.productId)
                        if (product != null) {
                            opsDao.updateProduct(
                                product.copy(
                                    stockQuantity = product.stockQuantity + item.quantity,
                                    updatedAtMillis = now
                                )
                            )
                            opsDao.insertInventoryMovement(
                                InventoryMovementEntity(
                                    productId = product.id,
                                    type = "IN",
                                    quantity = item.quantity,
                                    unitCost = product.costPrice,
                                    reason = "Deleted Invoice ${old.invoiceNumber}"
                                )
                            )
                        }
                    }
                }
                removeInvoiceLedgerEntriesInternal(old)
                if (old.customerId != null) {
                    recalculateCustomerRunningBalancesInternal(old.customerId)
                }
                opsDao.deleteInvoiceById(invoiceId)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "INVOICE_DELETED",
                        entityType = "INVOICE",
                        entityId = invoiceId,
                        summary = "Deleted invoice ${old.invoiceNumber}"
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun removeInvoiceLedgerEntriesInternal(invoice: InvoiceEntity) {
        val custId = invoice.customerId ?: return
        val relatedTxs = mutableListOf<TransactionEntity>()
        invoice.createdDebtId?.let { txId ->
            accountingDao.getTransactionById(txId)?.let { relatedTxs.add(it) }
        }
        relatedTxs.addAll(accountingDao.getTransactionsByCustomerAndRef(custId, invoice.invoiceNumber))
        relatedTxs.addAll(accountingDao.getTransactionsByCustomerAndRef(custId, "${invoice.invoiceNumber}-PAY"))
        val distinctTxs = relatedTxs.distinctBy { it.id }
        for (tx in distinctTxs) {
            when (tx.type) {
                TransactionType.DEBT.name -> accountingDao.deleteDebtById(tx.sourceId)
                TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name -> accountingDao.deletePaymentById(tx.sourceId)
            }
            accountingDao.deleteTransactionById(tx.id)
        }
    }

    suspend fun createVoucher(
        type: String,
        partyName: String,
        customerId: Long?,
        accountId: Long?,
        amount: Double,
        currencyCode: String,
        paymentMethod: String,
        description: String,
        notes: String
    ): Result<Long> {
        if (amount <= 0.0) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        return try {
            val id = db.withTransaction {
                val now = System.currentTimeMillis()
                val effectiveAccountId = accountId ?: opsDao.getAllAccountsOnce().firstOrNull { it.isDefault }?.id
                if (customerId != null && type == "RECEIPT") {
                    val settings = getSettings()
                    val currentBalance = computeCurrentBalanceInternal(customerId)
                    if (!settings.allowCreditBalances && amount > currentBalance + 0.005) {
                        throw IllegalStateException("Receipt amount exceeds customer outstanding balance and credit balances are disabled")
                    }
                }
                val prefix = if (type == "RECEIPT") "RCV" else "PAY"
                val voucherNumber = nextDocumentCode(prefix, now)
                val voucherId = opsDao.insertVoucher(
                    VoucherEntity(
                        voucherNumber = voucherNumber,
                        type = type,
                        partyName = partyName,
                        customerId = customerId,
                        accountId = effectiveAccountId,
                        amount = amount,
                        currencyCode = currencyCode,
                        paymentMethod = paymentMethod,
                        dateMillis = now,
                        description = description,
                        notes = notes
                    )
                )
                if (customerId != null) {
                    val cust = customerDao.getCustomerById(customerId)
                    if (type == "RECEIPT") {
                        insertPaymentInternal(
                            customerId = customerId,
                            amount = amount,
                            dateMillis = now,
                            paymentMethod = paymentMethod,
                            referenceNumber = voucherNumber,
                            notes = description.ifBlank { "Receipt Voucher $voucherNumber" },
                            currencyCode = currencyCode,
                            accountId = effectiveAccountId,
                            transferId = null,
                            txType = TransactionType.PAYMENT
                        )
                        val newBal = recalculateCustomerRunningBalancesInternal(customerId)
                        logNotification(
                            type = NotificationType.NEW_PAYMENT,
                            title = "سند قبض • ${cust?.fullName ?: partyName}",
                            body = "${Formatters.formatAmount(amount, currencyCode)} ($voucherNumber)",
                            targetRoute = "CUSTOMER_DETAILS",
                            targetId = customerId
                        )
                        if (newBal <= 0.005) {
                            logNotification(
                                type = NotificationType.BALANCE_SETTLED,
                                title = "تصفير الرصيد • ${cust?.fullName ?: partyName}",
                                body = "تم سداد كامل الرصيد وتوقف التذكير التلقائي",
                                targetRoute = "CUSTOMER_DETAILS",
                                targetId = customerId
                            )
                        }
                    } else {
                        insertDebtInternal(
                            customerId = customerId,
                            amount = amount,
                            dateMillis = now,
                            dueDateMillis = null,
                            description = description.ifBlank { "Disbursement Voucher $voucherNumber" },
                            notes = notes,
                            currencyCode = currencyCode,
                            accountId = effectiveAccountId,
                            referenceNumber = voucherNumber,
                            invoiceId = null
                        )
                        recalculateCustomerRunningBalancesInternal(customerId)
                        logNotification(
                            type = NotificationType.NEW_DEBT,
                            title = "سند صرف • ${cust?.fullName ?: partyName}",
                            body = "${Formatters.formatAmount(amount, currencyCode)} ($voucherNumber)",
                            targetRoute = "CUSTOMER_DETAILS",
                            targetId = customerId
                        )
                    }
                }
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "VOUCHER_CREATED",
                        entityType = "VOUCHER",
                        entityId = voucherId,
                        summary = "Created $type voucher $voucherNumber ($amount)"
                    )
                )
                voucherId
            }
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class BudgetAlertResult(
        val notificationType: NotificationType,
        val title: String,
        val body: String,
        val categoryName: String
    )

    suspend fun saveExpenseIncome(item: ExpenseIncomeEntity): Result<Long> =
        saveExpenseIncomeWithBudgetCheck(item).map { it.first }

    suspend fun saveExpenseIncomeWithBudgetCheck(item: ExpenseIncomeEntity): Result<Pair<Long, BudgetAlertResult?>> {
        if (item.amount <= 0.0) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        return try {
            val result = db.withTransaction {
                val id = opsDao.insertExpenseIncome(item)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = if (item.id == 0L) "EXPENSE_INCOME_CREATED" else "EXPENSE_INCOME_UPDATED",
                        entityType = "EXPENSE_INCOME",
                        entityId = id,
                        summary = "${item.type}: ${item.title} (${item.amount})"
                    )
                )
                val alert = if (item.type == "EXPENSE") {
                    evaluateCategoryBudgetInternal(item.category, item.dateMillis)
                } else {
                    null
                }
                id to alert
            }
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveCategoryBudget(
        categoryName: String,
        monthlyLimit: Double,
        warningThresholdPct: Int = 80,
        enabled: Boolean = true,
        existingId: Long = 0L
    ): Result<Pair<Long, BudgetAlertResult?>> {
        val cleanName = categoryName.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Category name is required"))
        if (monthlyLimit <= 0.0) return Result.failure(IllegalArgumentException("Monthly limit must be greater than zero"))
        val safeThreshold = warningThresholdPct.coerceIn(10, 100)
        return try {
            val res = db.withTransaction {
                val existing = opsDao.getAllCategoryBudgetsOnce()
                    .firstOrNull { it.id == existingId || it.categoryName.equals(cleanName, ignoreCase = true) }
                val targetId = existing?.id ?: existingId
                val savedId = opsDao.insertCategoryBudget(
                    CategoryBudgetEntity(
                        id = targetId,
                        categoryName = cleanName,
                        monthlyLimit = monthlyLimit,
                        warningThresholdPct = safeThreshold,
                        enabled = enabled,
                        lastAlertMonthKey = "",
                        lastAlertLevel = "",
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                val alert = if (enabled) {
                    evaluateCategoryBudgetInternal(cleanName, System.currentTimeMillis())
                } else {
                    null
                }
                savedId to alert
            }
            Result.success(res)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteCategoryBudget(id: Long) {
        opsDao.deleteCategoryBudgetById(id)
    }

    private suspend fun evaluateCategoryBudgetInternal(categoryName: String, dateMillis: Long): BudgetAlertResult? {
        val cleanCat = categoryName.trim()
        if (cleanCat.isBlank()) return null
        val budget = opsDao.getAllCategoryBudgetsOnce()
            .firstOrNull { it.enabled && it.categoryName.trim().equals(cleanCat, ignoreCase = true) }
            ?: return null
        if (budget.monthlyLimit <= 0.0) return null

        val monthKey = monthKeyFromMillis(dateMillis)
        val spent = opsDao.getAllExpensesIncomeOnce()
            .filter {
                it.type == "EXPENSE" &&
                    it.category.trim().equals(cleanCat, ignoreCase = true) &&
                    monthKeyFromMillis(it.dateMillis) == monthKey
            }
            .sumOf { it.amount }

        val pct = (spent / budget.monthlyLimit) * 100.0
        val settings = getSettings()
        val isArabic = settings.languageCode != "en"
        val currency = settings.defaultCurrencyCode

        return when {
            pct >= 100.0 -> {
                if (budget.lastAlertMonthKey == monthKey && budget.lastAlertLevel == "EXCEEDED") return null
                opsDao.updateCategoryBudget(
                    budget.copy(
                        lastAlertMonthKey = monthKey,
                        lastAlertLevel = "EXCEEDED",
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                val title = if (isArabic) "تجاوز حد الإنفاق • ${budget.categoryName}" else "Budget Exceeded • ${budget.categoryName}"
                val body = if (isArabic) {
                    "الإنفاق الشهري (${Formatters.formatAmount(spent, currency)}) تجاوز الحد (${Formatters.formatAmount(budget.monthlyLimit, currency)}) بنسبة ${pct.toInt()}%"
                } else {
                    "Monthly spend (${Formatters.formatAmount(spent, currency)}) exceeded ${Formatters.formatAmount(budget.monthlyLimit, currency)} (${pct.toInt()}%)"
                }
                logNotification(NotificationType.BUDGET_EXCEEDED, title, body, targetRoute = "SETTINGS")
                BudgetAlertResult(NotificationType.BUDGET_EXCEEDED, title, body, budget.categoryName)
            }
            pct >= budget.warningThresholdPct.toDouble() -> {
                if (budget.lastAlertMonthKey == monthKey &&
                    (budget.lastAlertLevel == "WARNING" || budget.lastAlertLevel == "EXCEEDED")
                ) {
                    return null
                }
                opsDao.updateCategoryBudget(
                    budget.copy(
                        lastAlertMonthKey = monthKey,
                        lastAlertLevel = "WARNING",
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                val title = if (isArabic) "اقتراب من حد الإنفاق • ${budget.categoryName}" else "Approaching Budget Limit • ${budget.categoryName}"
                val body = if (isArabic) {
                    "وصل الإنفاق إلى ${pct.toInt()}% (${Formatters.formatAmount(spent, currency)} من ${Formatters.formatAmount(budget.monthlyLimit, currency)})"
                } else {
                    "Spending reached ${pct.toInt()}% (${Formatters.formatAmount(spent, currency)} / ${Formatters.formatAmount(budget.monthlyLimit, currency)})"
                }
                logNotification(NotificationType.BUDGET_WARNING, title, body, targetRoute = "SETTINGS")
                BudgetAlertResult(NotificationType.BUDGET_WARNING, title, body, budget.categoryName)
            }
            else -> null
        }
    }

    private fun monthKeyFromMillis(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        return String.format(java.util.Locale.US, "%04d-%02d", year, month)
    }

    suspend fun saveRecurringInvoice(
        title: String,
        customerId: Long?,
        customerName: String,
        dayOfMonth: Int,
        items: List<InvoiceLineItem>,
        discount: Double,
        tax: Double,
        notes: String,
        currencyCode: String,
        enabled: Boolean = true,
        existingId: Long = 0L
    ): Result<Long> {
        if (title.isBlank()) return Result.failure(IllegalArgumentException("Schedule title is required"))
        if (customerName.isBlank()) return Result.failure(IllegalArgumentException("Customer name is required"))
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("At least one item is required"))
        val clampedDay = dayOfMonth.coerceIn(1, 31)
        return try {
            val id = opsDao.insertRecurringInvoice(
                RecurringInvoiceEntity(
                    id = existingId,
                    title = title.trim(),
                    customerId = customerId,
                    customerName = customerName.trim(),
                    dayOfMonth = clampedDay,
                    itemsJson = json.encodeToString(items),
                    discount = max(0.0, discount),
                    tax = max(0.0, tax),
                    notes = notes.trim(),
                    currencyCode = currencyCode,
                    enabled = enabled
                )
            )
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleRecurringInvoice(id: Long, enabled: Boolean) {
        val existing = opsDao.getAllRecurringInvoicesOnce().firstOrNull { it.id == id } ?: return
        opsDao.updateRecurringInvoice(existing.copy(enabled = enabled))
    }

    suspend fun deleteRecurringInvoice(id: Long) {
        opsDao.deleteRecurringInvoiceById(id)
    }

    suspend fun processDueRecurringInvoices(nowMillis: Long = System.currentTimeMillis()): List<Long> {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val currentDay = cal.get(Calendar.DAY_OF_MONTH)
        val maxDayInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val monthKey = String.format(java.util.Locale.US, "%04d-%02d", year, month)

        val settings = getSettings()
        val isArabic = settings.languageCode != "en"
        val schedules = opsDao.getAllRecurringInvoicesOnce().filter { it.enabled }
        val createdIds = mutableListOf<Long>()

        for (schedule in schedules) {
            val effectiveDay = schedule.dayOfMonth.coerceIn(1, maxDayInMonth)
            if (schedule.lastGeneratedMonthKey == monthKey || currentDay < effectiveDay) {
                continue
            }
            val items = runCatching {
                json.decodeFromString<List<InvoiceLineItem>>(schedule.itemsJson)
            }.getOrDefault(emptyList())
            if (items.isEmpty()) continue

            val invRes = createInvoice(
                customerId = schedule.customerId,
                customerName = schedule.customerName,
                items = items,
                discount = schedule.discount,
                tax = schedule.tax,
                paidAmount = 0.0,
                currencyCode = schedule.currencyCode.ifBlank { settings.defaultCurrencyCode },
                dueDateMillis = nowMillis + TimeUnit.DAYS.toMillis(30),
                notes = buildString {
                    append("[Auto Monthly: ${schedule.title}]")
                    if (schedule.notes.isNotBlank()) append(" • ${schedule.notes}")
                }
            )
            invRes.onSuccess { invId ->
                opsDao.updateRecurringInvoice(
                    schedule.copy(
                        lastGeneratedMonthKey = monthKey,
                        lastGeneratedAtMillis = nowMillis
                    )
                )
                val title = if (isArabic) "فاتورة دورية شهرية • ${schedule.title}" else "Recurring Invoice Generated • ${schedule.title}"
                val body = if (isArabic) {
                    "تم إصدار فاتورة تلقائية للعميل ${schedule.customerName} ($monthKey)"
                } else {
                    "Generated monthly invoice for ${schedule.customerName} ($monthKey)"
                }
                logNotification(
                    type = NotificationType.RECURRING_INVOICE,
                    title = title,
                    body = body,
                    targetRoute = "INVOICES",
                    targetId = invId
                )
                createdIds.add(invId)
            }
        }
        return createdIds
    }

    suspend fun deleteExpenseIncome(item: ExpenseIncomeEntity) {
        db.withTransaction {
            opsDao.deleteExpenseIncome(item)
            accountingDao.insertAuditLog(
                AuditLogEntity(
                    actionType = "EXPENSE_INCOME_DELETED",
                    entityType = "EXPENSE_INCOME",
                    entityId = item.id,
                    summary = "Deleted ${item.type}: ${item.title} (${item.amount})"
                )
            )
        }
    }

    /**
     * Internal treasury transfer between two Cash/Bank accounts without affecting
     * customer receivables or P&L operating income/expenses.
     */
    suspend fun transferBetweenAccounts(
        fromAccountId: Long,
        toAccountId: Long,
        amount: Double,
        notes: String = ""
    ): Result<Unit> {
        if (fromAccountId == toAccountId) {
            return Result.failure(IllegalArgumentException("Source and destination accounts must differ"))
        }
        if (amount <= 0.0) {
            return Result.failure(IllegalArgumentException("Transfer amount must be greater than zero"))
        }
        return try {
            db.withTransaction {
                val accounts = opsDao.getAllAccountsOnce().associateBy { it.id }
                val fromAcc = accounts[fromAccountId] ?: throw IllegalStateException("Source account not found")
                val toAcc = accounts[toAccountId] ?: throw IllegalStateException("Destination account not found")
                val now = System.currentTimeMillis()
                val ref = nextDocumentCode("TRF", now)
                opsDao.insertVoucher(
                    VoucherEntity(
                        voucherNumber = "$ref-OUT",
                        type = "DISBURSEMENT",
                        partyName = toAcc.name,
                        customerId = null,
                        accountId = fromAcc.id,
                        amount = amount,
                        currencyCode = fromAcc.currencyCode,
                        paymentMethod = PaymentMethod.BANK_TRANSFER.name,
                        dateMillis = now,
                        description = "Account Transfer to ${toAcc.name}",
                        notes = notes
                    )
                )
                opsDao.insertVoucher(
                    VoucherEntity(
                        voucherNumber = "$ref-IN",
                        type = "RECEIPT",
                        partyName = fromAcc.name,
                        customerId = null,
                        accountId = toAcc.id,
                        amount = amount,
                        currencyCode = toAcc.currencyCode,
                        paymentMethod = PaymentMethod.BANK_TRANSFER.name,
                        dateMillis = now,
                        description = "Account Transfer from ${fromAcc.name}",
                        notes = notes
                    )
                )
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "ACCOUNT_TRANSFER",
                        entityType = "ACCOUNT",
                        entityId = fromAccountId,
                        summary = "Transferred $amount from ${fromAcc.name} to ${toAcc.name}"
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Directly adjusts a customer's balance to a new target amount via an audited
     * AdjustmentEntity + TransactionEntity entry, then recalculates running balances.
     */
    suspend fun editCustomerBalance(
        customerId: Long,
        newTargetBalance: Double,
        reason: String,
        notes: String = "",
        currencyCode: String = "SAR"
    ): Result<Long> {
        return try {
            val txId = db.withTransaction {
                val settings = getSettings()
                if (!settings.allowCreditBalances && newTargetBalance < -0.005) {
                    throw IllegalStateException("Negative (credit) balance is disabled in Settings")
                }
                val current = computeCurrentBalanceInternal(customerId)
                val delta = newTargetBalance - current
                if (kotlin.math.abs(delta) < 0.005) {
                    throw IllegalStateException("New balance is unchanged")
                }
                val isDebit = delta > 0.0
                val adjAmount = kotlin.math.abs(delta)
                val now = System.currentTimeMillis()
                val insertedTxId = insertAdjustmentInternal(
                    customerId = customerId,
                    amount = adjAmount,
                    isDebit = isDebit,
                    currencyCode = currencyCode,
                    dateMillis = now,
                    reason = reason.ifBlank { if (isDebit) "Balance Adjustment (+)" else "Balance Adjustment (-)" },
                    notes = notes
                )
                recalculateCustomerRunningBalancesInternal(customerId)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "BALANCE_EDITED",
                        entityType = "CUSTOMER",
                        entityId = customerId,
                        summary = "Edited balance from $current to $newTargetBalance (delta=${if (isDebit) "+" else "-"}$adjAmount)"
                    )
                )
                insertedTxId
            }
            Result.success(txId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordBalanceAdjustment(
        customerId: Long,
        amount: Double,
        isDebit: Boolean,
        reason: String,
        notes: String = "",
        currencyCode: String = "SAR"
    ): Result<Long> {
        if (amount <= 0.0) return Result.failure(IllegalArgumentException("Adjustment amount must be greater than zero"))
        return try {
            val txId = db.withTransaction {
                val settings = getSettings()
                val current = computeCurrentBalanceInternal(customerId)
                val projected = if (isDebit) current + amount else current - amount
                if (!settings.allowCreditBalances && projected < -0.005) {
                    throw IllegalStateException("Resulting credit balance is disabled in Settings")
                }
                val id = insertAdjustmentInternal(
                    customerId = customerId,
                    amount = amount,
                    isDebit = isDebit,
                    currencyCode = currencyCode,
                    dateMillis = System.currentTimeMillis(),
                    reason = reason,
                    notes = notes
                )
                recalculateCustomerRunningBalancesInternal(customerId)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "BALANCE_ADJUSTMENT",
                        entityType = "CUSTOMER",
                        entityId = customerId,
                        summary = "${if (isDebit) "Debit" else "Credit"} adjustment of $amount (newBal=$projected)"
                    )
                )
                id
            }
            Result.success(txId)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun editTransaction(
        txId: Long,
        newAmount: Double,
        newDateMillis: Long,
        newDescription: String,
        newNotes: String
    ): Result<Unit> {
        if (newAmount <= 0.0) return Result.failure(IllegalArgumentException("Amount must be greater than zero"))
        return try {
            db.withTransaction {
                val tx = accountingDao.getTransactionById(txId)
                    ?: throw IllegalStateException("Transaction #$txId not found")
                when (tx.type) {
                    TransactionType.DEBT.name -> {
                        accountingDao.getDebtById(tx.sourceId)?.let { d ->
                            accountingDao.updateDebt(
                                d.copy(
                                    amount = newAmount,
                                    dateMillis = newDateMillis,
                                    description = newDescription,
                                    notes = newNotes,
                                    isManuallyModified = true
                                )
                            )
                        }
                    }
                    TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name -> {
                        accountingDao.getPaymentById(tx.sourceId)?.let { p ->
                            accountingDao.updatePayment(
                                p.copy(
                                    amount = newAmount,
                                    dateMillis = newDateMillis,
                                    notes = newNotes,
                                    isManuallyModified = true
                                )
                            )
                        }
                    }
                    TransactionType.OPENING_BALANCE.name -> {
                        accountingDao.getOpeningBalanceById(tx.sourceId)?.let { ob ->
                            accountingDao.updateOpeningBalance(
                                ob.copy(
                                    amount = newAmount,
                                    dateMillis = newDateMillis,
                                    sourceDescription = newDescription,
                                    notes = newNotes,
                                    isManuallyModified = true
                                )
                            )
                        }
                    }
                    TransactionType.ADJUSTMENT_DEBIT.name, TransactionType.ADJUSTMENT_CREDIT.name -> {
                        accountingDao.getAdjustmentById(tx.sourceId)?.let { adj ->
                            accountingDao.updateAdjustment(
                                adj.copy(
                                    amount = newAmount,
                                    dateMillis = newDateMillis,
                                    reason = newDescription,
                                    notes = newNotes,
                                    isManuallyModified = true
                                )
                            )
                        }
                    }
                }
                accountingDao.updateTransaction(
                    tx.copy(
                        amount = newAmount,
                        dateMillis = newDateMillis,
                        description = newDescription,
                        notes = newNotes,
                        isManuallyModified = true
                    )
                )
                customerDao.markCustomerManuallyModified(tx.customerId)
                recalculateCustomerRunningBalancesInternal(tx.customerId)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "TRANSACTION_EDITED",
                        entityType = "TRANSACTION",
                        entityId = txId,
                        summary = "Edited ${tx.type} #$txId to $newAmount"
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteTransaction(txId: Long): Result<Unit> {
        return try {
            db.withTransaction {
                val tx = accountingDao.getTransactionById(txId)
                    ?: throw IllegalStateException("Transaction #$txId not found")
                when (tx.type) {
                    TransactionType.DEBT.name -> accountingDao.deleteDebtById(tx.sourceId)
                    TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name -> accountingDao.deletePaymentById(tx.sourceId)
                    TransactionType.OPENING_BALANCE.name -> accountingDao.deleteOpeningBalanceById(tx.sourceId)
                    TransactionType.ADJUSTMENT_DEBIT.name, TransactionType.ADJUSTMENT_CREDIT.name -> accountingDao.deleteAdjustmentById(tx.sourceId)
                }
                accountingDao.deleteTransactionById(txId)
                recalculateCustomerRunningBalancesInternal(tx.customerId)
                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "TRANSACTION_DELETED",
                        entityType = "TRANSACTION",
                        entityId = txId,
                        summary = "Deleted ${tx.type} #$txId (${tx.amount})"
                    )
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Replays all transactions for [customerId] chronologically and updates each row's
     * running [TransactionEntity.balanceAfter], customer lastTransactionDateMillis, and reminder status.
     */
    suspend fun recalculateCustomerRunningBalancesInternal(customerId: Long): Double {
        val txs = accountingDao.getTransactionsForCustomerOnce(customerId)
        var running = 0.0
        var latestDate: Long? = null
        for (tx in txs) {
            when (tx.type) {
                TransactionType.DEBT.name,
                TransactionType.OPENING_BALANCE.name,
                TransactionType.ADJUSTMENT_DEBIT.name -> running += tx.amount

                TransactionType.PAYMENT.name,
                TransactionType.TRANSFER_PAYMENT.name,
                TransactionType.ADJUSTMENT_CREDIT.name -> running -= tx.amount
            }
            if (kotlin.math.abs(tx.balanceAfter - running) > 0.0001) {
                accountingDao.updateTransaction(tx.copy(balanceAfter = running))
            }
            if (latestDate == null || tx.dateMillis > latestDate) {
                latestDate = tx.dateMillis
            }
        }
        if (latestDate != null) {
            customerDao.updateLastTransactionDate(customerId, latestDate)
        }
        if (running <= 0.005) {
            stopRemindersIfSettled(customerId)
        } else {
            val rem = msgDao.getReminderForCustomer(customerId)
            if (rem != null && rem.status == "STOPPED_PAID") {
                msgDao.insertReminder(rem.copy(status = "SCHEDULED"))
            }
        }
        return running
    }

    suspend fun saveSmsTemplate(template: SmsTemplateEntity) {
        db.withTransaction {
            val id = msgDao.insertTemplate(template)
            if (template.isDefault) {
                msgDao.setDefaultTemplate(id)
            }
        }
    }

    suspend fun deleteSmsTemplate(template: SmsTemplateEntity) {
        msgDao.deleteTemplate(template)
    }

    suspend fun setDefaultSmsTemplate(templateId: Long) {
        msgDao.setDefaultTemplate(templateId)
    }

    suspend fun canSendReminderNow(customerId: Long, minIntervalHours: Int, maxReminderCount: Int = Int.MAX_VALUE): Boolean {
        val bal = computeCurrentBalanceInternal(customerId)
        if (bal <= 0.005) return false
        val reminder = msgDao.getReminderForCustomer(customerId) ?: return true
        if (reminder.status == "STOPPED_PAID") return false
        if (reminder.reminderCount >= maxReminderCount) return false
        val last = reminder.lastRemindedAtMillis ?: return true
        val elapsedHours = TimeUnit.MILLISECONDS.toHours(System.currentTimeMillis() - last)
        return elapsedHours >= minIntervalHours
    }

    suspend fun markReminderSent(
        customerId: Long,
        dueDateMillis: Long,
        phase: ReminderPhase = ReminderPhase.AFTER_DUE
    ) {
        val existing = msgDao.getReminderForCustomer(customerId)
        val now = System.currentTimeMillis()
        if (existing == null) {
            msgDao.insertReminder(
                ReminderEntity(
                    customerId = customerId,
                    dueDateMillis = dueDateMillis,
                    lastRemindedAtMillis = now,
                    reminderCount = 1,
                    status = "SENT",
                    timingPhase = phase.name
                )
            )
        } else {
            msgDao.insertReminder(
                existing.copy(
                    dueDateMillis = dueDateMillis,
                    lastRemindedAtMillis = now,
                    reminderCount = existing.reminderCount + 1,
                    status = "SENT",
                    timingPhase = phase.name
                )
            )
        }
    }

    suspend fun insertDebtInternal(
        customerId: Long,
        amount: Double,
        dateMillis: Long,
        dueDateMillis: Long?,
        description: String,
        notes: String,
        currencyCode: String,
        accountId: Long?,
        referenceNumber: String,
        invoiceId: Long?,
        importSourceKey: String = "",
        importBatchId: String = ""
    ): Long {
        val debtId = accountingDao.insertDebt(
            DebtEntity(
                customerId = customerId,
                accountId = accountId,
                currencyCode = currencyCode,
                amount = amount,
                dateMillis = dateMillis,
                dueDateMillis = dueDateMillis,
                description = description,
                notes = notes,
                referenceNumber = referenceNumber,
                invoiceId = invoiceId,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        val prevBalance = computeCurrentBalanceInternal(customerId)
        val newBalance = prevBalance + amount
        val txId = accountingDao.insertTransaction(
            TransactionEntity(
                customerId = customerId,
                type = TransactionType.DEBT.name,
                sourceId = debtId,
                accountId = accountId,
                currencyCode = currencyCode,
                amount = amount,
                balanceAfter = newBalance,
                dateMillis = dateMillis,
                description = description.ifBlank { "Debt" },
                referenceNumber = referenceNumber,
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        customerDao.updateLastTransactionDate(customerId, dateMillis)
        accountingDao.insertAuditLog(
            AuditLogEntity(
                actionType = "DEBT_RECORDED",
                entityType = "DEBT",
                entityId = debtId,
                summary = "Recorded debt of $amount for customer #$customerId (balance=$newBalance)"
            )
        )
        return txId
    }

    suspend fun insertPaymentInternal(
        customerId: Long,
        amount: Double,
        dateMillis: Long,
        paymentMethod: String,
        referenceNumber: String,
        notes: String,
        currencyCode: String,
        accountId: Long?,
        transferId: Long?,
        txType: TransactionType,
        importSourceKey: String = "",
        importBatchId: String = ""
    ): Long {
        val paymentId = accountingDao.insertPayment(
            PaymentEntity(
                customerId = customerId,
                accountId = accountId,
                currencyCode = currencyCode,
                amount = amount,
                dateMillis = dateMillis,
                paymentMethod = paymentMethod,
                referenceNumber = referenceNumber,
                transferId = transferId,
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        val prevBalance = computeCurrentBalanceInternal(customerId)
        val newBalance = prevBalance - amount
        val txId = accountingDao.insertTransaction(
            TransactionEntity(
                customerId = customerId,
                type = txType.name,
                sourceId = paymentId,
                accountId = accountId,
                currencyCode = currencyCode,
                amount = amount,
                balanceAfter = newBalance,
                dateMillis = dateMillis,
                description = "Payment ($paymentMethod)",
                referenceNumber = referenceNumber,
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        customerDao.updateLastTransactionDate(customerId, dateMillis)
        accountingDao.insertAuditLog(
            AuditLogEntity(
                actionType = "PAYMENT_RECORDED",
                entityType = "PAYMENT",
                entityId = paymentId,
                summary = "Recorded payment of $amount for customer #$customerId (balance=$newBalance)"
            )
        )
        return txId
    }

    suspend fun insertOpeningBalanceInternal(
        customerId: Long,
        amount: Double,
        currencyCode: String,
        dateMillis: Long,
        sourceDescription: String,
        notes: String,
        importSourceKey: String = "",
        importBatchId: String = ""
    ): Long {
        val obId = accountingDao.insertOpeningBalance(
            OpeningBalanceEntity(
                customerId = customerId,
                currencyCode = currencyCode,
                amount = amount,
                dateMillis = dateMillis,
                sourceDescription = sourceDescription,
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        val prevBalance = computeCurrentBalanceInternal(customerId)
        val newBalance = prevBalance + amount
        val txId = accountingDao.insertTransaction(
            TransactionEntity(
                customerId = customerId,
                type = TransactionType.OPENING_BALANCE.name,
                sourceId = obId,
                currencyCode = currencyCode,
                amount = amount,
                balanceAfter = newBalance,
                dateMillis = dateMillis,
                description = sourceDescription.ifBlank { "Opening Balance" },
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        customerDao.updateLastTransactionDate(customerId, dateMillis)
        return txId
    }

    suspend fun insertAdjustmentInternal(
        customerId: Long,
        amount: Double,
        isDebit: Boolean,
        currencyCode: String,
        dateMillis: Long,
        reason: String,
        notes: String,
        importSourceKey: String = "",
        importBatchId: String = ""
    ): Long {
        val adjId = accountingDao.insertAdjustment(
            AdjustmentEntity(
                customerId = customerId,
                currencyCode = currencyCode,
                amount = amount,
                isDebit = isDebit,
                dateMillis = dateMillis,
                reason = reason,
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
        val prevBalance = computeCurrentBalanceInternal(customerId)
        val newBalance = if (isDebit) prevBalance + amount else prevBalance - amount
        return accountingDao.insertTransaction(
            TransactionEntity(
                customerId = customerId,
                type = if (isDebit) TransactionType.ADJUSTMENT_DEBIT.name else TransactionType.ADJUSTMENT_CREDIT.name,
                sourceId = adjId,
                currencyCode = currencyCode,
                amount = amount,
                balanceAfter = newBalance,
                dateMillis = dateMillis,
                description = reason.ifBlank { "Balance Adjustment" },
                notes = notes,
                importSourceKey = importSourceKey,
                importBatchId = importBatchId
            )
        )
    }

    suspend fun computeCurrentBalanceInternal(customerId: Long): Double {
        val txs = accountingDao.getTransactionsForCustomerOnce(customerId)
        var totalDebts = 0.0
        var totalPayments = 0.0
        for (tx in txs) {
            when (tx.type) {
                TransactionType.DEBT.name,
                TransactionType.OPENING_BALANCE.name,
                TransactionType.ADJUSTMENT_DEBIT.name -> totalDebts += tx.amount

                TransactionType.PAYMENT.name,
                TransactionType.TRANSFER_PAYMENT.name,
                TransactionType.ADJUSTMENT_CREDIT.name -> totalPayments += tx.amount
            }
        }
        return totalDebts - totalPayments
    }

    companion object {
        private val docSequence = AtomicLong(0L)

        fun computeCustomerSummary(
            customer: CustomerEntity,
            transactions: List<TransactionEntity>,
            overdueGraceDays: Int,
            nowMillis: Long
        ): CustomerSummary {
            var totalDebts = 0.0
            var totalPayments = 0.0
            var lastPayDate: Long? = null
            for (tx in transactions) {
                when (tx.type) {
                    TransactionType.DEBT.name,
                    TransactionType.OPENING_BALANCE.name,
                    TransactionType.ADJUSTMENT_DEBIT.name -> totalDebts += tx.amount

                    TransactionType.PAYMENT.name,
                    TransactionType.TRANSFER_PAYMENT.name,
                    TransactionType.ADJUSTMENT_CREDIT.name -> {
                        totalPayments += tx.amount
                        if (lastPayDate == null || tx.dateMillis > lastPayDate) {
                            lastPayDate = tx.dateMillis
                        }
                    }
                }
            }
            val balance = totalDebts - totalPayments
            val due = customer.dueDateMillis
            // Strictly use due date + configured overdue grace period — never mark overdue on balance alone
            val isOverdue: Boolean
            val overdueDays: Int
            if (balance > 0.005 && due != null && customer.status == CustomerStatus.ACTIVE.name) {
                val graceMillis = TimeUnit.DAYS.toMillis(overdueGraceDays.toLong())
                if (nowMillis > due + graceMillis) {
                    isOverdue = true
                    overdueDays = TimeUnit.MILLISECONDS.toDays(nowMillis - due).toInt().coerceAtLeast(1)
                } else {
                    isOverdue = false
                    overdueDays = 0
                }
            } else {
                isOverdue = false
                overdueDays = 0
            }
            return CustomerSummary(
                customer = customer,
                totalDebts = totalDebts,
                totalPayments = totalPayments,
                currentBalance = balance,
                lastPaymentDateMillis = lastPayDate,
                transactionCount = transactions.size,
                isOverdue = isOverdue,
                overdueDays = overdueDays
            )
        }
    }

    suspend fun addEmployee(name: String, position: String, baseSalary: Double, phone: String, notes: String): Long {
        return opsDao.insertEmployee(EmployeeEntity(name = name, position = position, baseSalary = baseSalary, phone = phone, notes = notes))
    }

    suspend fun recordEmployeeSalary(employeeName: String, amount: Double, notes: String): Long {
        return accountingDao.insertExpenseIncome(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Employee Salary (رواتب موظفين)",
                amount = amount,
                title = "راتب: $employeeName",
                notes = notes,
                dateMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun addSupplierInvoice(supplierId: Long, supplierName: String, invoiceNumber: String, amount: Double, photoPath: String, notes: String): Long {
        return db.withTransaction {
            val invId = opsDao.insertSupplierInvoice(
                SupplierInvoiceEntity(
                    supplierId = supplierId,
                    supplierName = supplierName,
                    invoiceNumber = invoiceNumber,
                    amount = amount,
                    photoPath = photoPath,
                    notes = notes
                )
            )
            accountingDao.insertExpenseIncome(
                ExpenseIncomeEntity(
                    type = "EXPENSE",
                    category = "Supplier Purchase (مشتريات مورِّد)",
                    amount = amount,
                    title = "فاتورة مورِّد: $supplierName (#$invoiceNumber)",
                    notes = notes,
                    dateMillis = System.currentTimeMillis()
                )
            )
            invId
        }
    }

    suspend fun closeAnnualInventory(fiscalYear: String, notes: String): Long {
        return db.withTransaction {
            val products = opsDao.getAllProductsOnce()
            val totalStockValue = products.sumOf { it.costPrice * it.stockQuantity }
            val totalProductsCount = products.size

            val expenses = accountingDao.getAllExpensesIncomeOnce()
            val totalExpenses = expenses.filter { it.type == "EXPENSE" }.sumOf { it.amount }
            val totalSales = expenses.filter { it.type == "INCOME" }.sumOf { it.amount }
            val netProfit = totalSales - totalExpenses

            val closure = AnnualInventoryClosureEntity(
                fiscalYear = fiscalYear,
                totalStockValue = totalStockValue,
                totalProductsCount = totalProductsCount,
                totalSalesAmount = totalSales,
                totalExpensesAmount = totalExpenses,
                netProfit = netProfit,
                notes = notes,
                closedAtMillis = System.currentTimeMillis()
            )
            opsDao.insertInventoryClosure(closure)
        }
    }
}
