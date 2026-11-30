package com.example.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.database.AppDatabase
import com.example.models.AppBackupPayload
import com.example.models.AuditLogEntity
import com.example.models.BackupHistoryEntity
import com.example.models.BackupPreview
import com.example.models.BackupRestoreResult
import com.example.models.NotificationItemEntity
import com.example.models.NotificationType
import com.example.models.TechnicalErrorLogEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.MessageDigest

class BackupManager(
    private val context: Context,
    private val db: AppDatabase
) {
    companion object {
        const val DEFAULT_BACKUP_FILENAME = "SmartDebtManager-backup.json"
    }

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun buildBackupJson(): Pair<String, AppBackupPayload> {
        val customerDao = db.customerDao()
        val accountingDao = db.accountingDao()
        val opsDao = db.operationsDao()
        val msgDao = db.messagingDao()
        val systemDao = db.systemDao()

        val rawPayload = AppBackupPayload(
            schemaVersion = 4,
            exportedAtMillis = System.currentTimeMillis(),
            customers = customerDao.getAllCustomersOnce(),
            customerGroups = msgDao.getAllCustomerGroupsOnce(),
            accounts = opsDao.getAllAccountsOnce(),
            currencies = opsDao.getAllCurrenciesOnce(),
            debts = accountingDao.getAllDebtsOnce(),
            payments = accountingDao.getAllPaymentsOnce(),
            openingBalances = accountingDao.getAllOpeningBalancesOnce(),
            adjustments = accountingDao.getAllAdjustmentsOnce(),
            transactions = accountingDao.getAllTransactionsOnce(),
            transfers = opsDao.getAllTransfersOnce(),
            smsLogs = msgDao.getAllSmsLogsOnce(),
            smsTemplates = msgDao.getAllTemplatesOnce(),
            smsBatches = msgDao.getAllSmsBatchesOnce(),
            smsBatchItems = msgDao.getAllBatchItemsOnce(),
            scheduledMessages = msgDao.getAllScheduledMessagesOnce(),
            reminders = msgDao.getAllRemindersOnce(),
            settings = systemDao.getSettingsOnce(),
            auditLogs = accountingDao.getAllAuditLogsOnce(),
            notificationPreferences = systemDao.getAllNotificationPreferencesOnce(),
            products = opsDao.getAllProductsOnce(),
            inventoryMovements = opsDao.getAllInventoryMovementsOnce(),
            invoices = opsDao.getAllInvoicesOnce(),
            vouchers = opsDao.getAllVouchersOnce(),
            expensesIncome = opsDao.getAllExpensesIncomeOnce(),
            categoryBudgets = opsDao.getAllCategoryBudgetsOnce(),
            recurringInvoices = opsDao.getAllRecurringInvoicesOnce(),
            suppliers = opsDao.getAllSuppliersOnce(),
            importBatches = systemDao.getAllImportBatchesOnce(),
            importBatchAudits = systemDao.getAllImportBatchAuditsOnce()
        )
        val checksum = computeChecksum(rawPayload)
        val signedPayload = rawPayload.copy(checksum = checksum)
        return json.encodeToString(signedPayload) to signedPayload
    }

    suspend fun exportBackupToUri(uri: Uri): Result<BackupPreview> {
        return try {
            val (jsonString, payload) = buildBackupJson()
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(jsonString.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return Result.failure(IllegalStateException("Unable to open destination file"))

            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = DEFAULT_BACKUP_FILENAME,
                    fileUri = uri.toString(),
                    action = "EXPORT",
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    status = "SUCCESS",
                    message = "Backup saved successfully"
                )
            )
            db.systemDao().insertNotification(
                NotificationItemEntity(
                    type = NotificationType.BACKUP_COMPLETED.name,
                    title = "اكتمال النسخ الاحتياطي / Backup Completed",
                    body = "${payload.customers.size} customers, ${payload.transactions.size} transactions",
                    targetRoute = "BACKUP"
                )
            )
            Result.success(
                BackupPreview(
                    fileName = DEFAULT_BACKUP_FILENAME,
                    exportedAtMillis = payload.exportedAtMillis,
                    schemaVersion = payload.schemaVersion,
                    isChecksumValid = true,
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    transferCount = payload.transfers.size,
                    invoiceCount = payload.invoices.size,
                    productCount = payload.products.size,
                    payload = payload
                )
            )
        } catch (e: Exception) {
            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = DEFAULT_BACKUP_FILENAME,
                    fileUri = uri.toString(),
                    action = "EXPORT",
                    status = "FAILED",
                    message = e.message ?: "Export error"
                )
            )
            db.systemDao().insertTechnicalError(
                TechnicalErrorLogEntity(
                    source = "BackupManager.export",
                    message = e.message ?: "Export error",
                    stackTrace = e.stackTraceToString().take(1500)
                )
            )
            Result.failure(e)
        }
    }

    fun inspectBackupFromUri(uri: Uri, fileName: String): Result<BackupPreview> {
        return try {
            val content = context.contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: return Result.failure(IllegalStateException("Cannot read backup file"))
            inspectBackupFromJson(content, fileName)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun inspectBackupFromJson(jsonText: String, fileName: String = DEFAULT_BACKUP_FILENAME): Result<BackupPreview> {
        return try {
            val payload = json.decodeFromString<AppBackupPayload>(jsonText)
            if (payload.appId != "SmartLedger") {
                return Result.failure(IllegalArgumentException("Unsupported backup format"))
            }
            val expectedChecksum = computeChecksum(payload.copy(checksum = ""))
            val valid = payload.checksum.isBlank() || payload.checksum == expectedChecksum
            Result.success(
                BackupPreview(
                    fileName = fileName,
                    exportedAtMillis = payload.exportedAtMillis,
                    schemaVersion = payload.schemaVersion,
                    isChecksumValid = valid,
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    transferCount = payload.transfers.size,
                    invoiceCount = payload.invoices.size,
                    productCount = payload.products.size,
                    payload = payload
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Invalid or corrupted backup JSON: ${e.message}"))
        }
    }

    suspend fun restoreFromPreview(preview: BackupPreview): BackupRestoreResult {
        val payload = preview.payload
        if (!preview.isChecksumValid) {
            return BackupRestoreResult(success = false, message = "Backup integrity checksum verification failed")
        }
        return try {
            db.withTransaction {
                val customerDao = db.customerDao()
                val accountingDao = db.accountingDao()
                val opsDao = db.operationsDao()
                val msgDao = db.messagingDao()
                val systemDao = db.systemDao()

                // Clear child tables first to honor foreign keys
                accountingDao.deleteAllTransactions()
                accountingDao.deleteAllDebts()
                accountingDao.deleteAllPayments()
                accountingDao.deleteAllOpeningBalances()
                accountingDao.deleteAllAdjustments()
                accountingDao.deleteAllAuditLogs()
                systemDao.deleteAllImportBatchAudits()
                systemDao.deleteAllImportBatches()
                opsDao.deleteAllInventoryMovements()
                opsDao.deleteAllProducts()
                opsDao.deleteAllSuppliers()
                opsDao.deleteAllInvoices()
                opsDao.deleteAllVouchers()
                opsDao.deleteAllExpensesIncome()
                opsDao.deleteAllCategoryBudgets()
                opsDao.deleteAllRecurringInvoices()
                opsDao.deleteAllTransfers()
                opsDao.deleteAllAccounts()
                opsDao.deleteAllCurrencies()
                msgDao.deleteAllSmsLogs()
                msgDao.deleteAllTemplates()
                msgDao.deleteAllReminders()
                msgDao.deleteAllSmsBatchItems()
                msgDao.deleteAllSmsBatches()
                msgDao.deleteAllScheduledMessages()
                msgDao.deleteAllCustomerGroups()
                customerDao.deleteAll()

                // Re-insert parents then children
                customerDao.insertAllReplace(payload.customers)
                msgDao.insertAllCustomerGroupsReplace(payload.customerGroups)
                opsDao.insertAllAccountsReplace(payload.accounts)
                opsDao.insertAllCurrenciesReplace(payload.currencies)
                accountingDao.insertAllDebtsReplace(payload.debts)
                accountingDao.insertAllPaymentsReplace(payload.payments)
                accountingDao.insertAllOpeningBalancesReplace(payload.openingBalances)
                accountingDao.insertAllAdjustmentsReplace(payload.adjustments)
                accountingDao.insertAllTransactionsReplace(payload.transactions)
                opsDao.insertAllTransfersReplace(payload.transfers)
                msgDao.insertAllSmsLogsReplace(payload.smsLogs)
                msgDao.insertAllTemplatesReplace(payload.smsTemplates)
                msgDao.insertAllSmsBatchesReplace(payload.smsBatches)
                msgDao.insertAllBatchItemsReplace(payload.smsBatchItems)
                msgDao.insertAllScheduledMessagesReplace(payload.scheduledMessages)
                msgDao.insertAllRemindersReplace(payload.reminders)
                payload.settings?.let { systemDao.upsertSettings(it.copy(id = 1)) }
                if (payload.notificationPreferences.isNotEmpty()) {
                    systemDao.insertAllNotificationPreferencesReplace(payload.notificationPreferences)
                }
                accountingDao.insertAllAuditLogsReplace(payload.auditLogs)
                opsDao.insertAllSuppliersReplace(payload.suppliers)
                opsDao.insertAllProductsReplace(payload.products)
                opsDao.insertAllInventoryMovementsReplace(payload.inventoryMovements)
                opsDao.insertAllInvoicesReplace(payload.invoices)
                opsDao.insertAllVouchersReplace(payload.vouchers)
                opsDao.insertAllExpensesIncomeReplace(payload.expensesIncome)
                opsDao.insertAllCategoryBudgetsReplace(payload.categoryBudgets)
                opsDao.insertAllRecurringInvoicesReplace(payload.recurringInvoices)
                if (payload.importBatches.isNotEmpty()) {
                    systemDao.insertAllImportBatchesReplace(payload.importBatches)
                }
                if (payload.importBatchAudits.isNotEmpty()) {
                    systemDao.insertAllImportBatchAuditsReplace(payload.importBatchAudits)
                }

                AppDatabase.seedDefaults(db)

                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = "BACKUP_RESTORED",
                        entityType = "BACKUP",
                        summary = "Restored ${payload.customers.size} customers and ${payload.transactions.size} transactions from ${preview.fileName}"
                    )
                )
            }
            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = preview.fileName,
                    action = "RESTORE",
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    status = "SUCCESS",
                    message = "Restored successfully"
                )
            )
            BackupRestoreResult(
                success = true,
                customersRestored = payload.customers.size,
                transactionsRestored = payload.transactions.size,
                message = "Backup restored successfully"
            )
        } catch (e: Exception) {
            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = preview.fileName,
                    action = "RESTORE",
                    status = "FAILED",
                    message = e.message ?: "Restore failed"
                )
            )
            db.systemDao().insertTechnicalError(
                TechnicalErrorLogEntity(
                    source = "BackupManager.restore",
                    message = e.message ?: "Restore failed",
                    stackTrace = e.stackTraceToString().take(1500)
                )
            )
            BackupRestoreResult(success = false, message = e.message ?: "Restore failed")
        }
    }

    private fun computeChecksum(payload: AppBackupPayload): String {
        val base = "${payload.schemaVersion}|${payload.exportedAtMillis}|${payload.customers.size}|${payload.transactions.size}|${payload.debts.size}|${payload.payments.size}|${payload.transfers.size}|${payload.invoices.size}"
        val canonical = if (payload.schemaVersion >= 4) {
            "$base|${payload.importBatches.size}|${payload.importBatchAudits.size}"
        } else {
            base
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun createAndVerifyPreOperationBackup(operationLabel: String): Result<com.example.models.VerifiedBackupReceipt> {
        var target: java.io.File? = null
        return try {
            val (jsonString, _) = buildBackupJson()
            val expectedBytes = jsonString.toByteArray(Charsets.UTF_8)
            val expectedSha256 = sha256Hex(expectedBytes)

            val dir = java.io.File(context.filesDir, "pre_import_backups").apply { mkdirs() }
            val safeLabel = operationLabel.lowercase(java.util.Locale.US)
                .replace(Regex("[^a-z0-9_-]"), "_")
                .take(24)
                .ifBlank { "op" }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss-SSS", java.util.Locale.US)
                .format(java.util.Date())
            val outFile = java.io.File(dir, "SmartLedger-pre-$safeLabel-$stamp.json")
            target = outFile

            outFile.outputStream().use { out ->
                out.write(expectedBytes)
                out.flush()
                out.fd.sync()
            }

            val verification = verifyBackupFile(outFile, expectedSha256)
                .getOrElse { throw it }

            // Retain latest 30 pre-operation backups
            dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(30)
                ?.forEach { old -> old.delete() }

            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = verification.fileName,
                    fileUri = verification.absolutePath,
                    action = "PRE_IMPORT_VERIFIED",
                    customerCount = verification.customerCount,
                    transactionCount = verification.transactionCount,
                    status = "SUCCESS",
                    message = "Verified SHA-256: ${verification.sha256.take(16)} (${verification.byteCount} B)"
                )
            )
            Result.success(verification)
        } catch (e: Exception) {
            if (target != null && target.exists() && target.length() == 0L) {
                target.delete()
            }
            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = target?.name ?: "pre-import-backup.json",
                    fileUri = target?.absolutePath.orEmpty(),
                    action = "PRE_IMPORT_FAILED",
                    status = "FAILED",
                    message = e.message ?: "Pre-import backup verification failed"
                )
            )
            db.systemDao().insertTechnicalError(
                TechnicalErrorLogEntity(
                    source = "BackupManager.createAndVerifyPreOperationBackup",
                    message = e.message ?: "Pre-import backup verification failed",
                    stackTrace = e.stackTraceToString().take(1500)
                )
            )
            Result.failure(e)
        }
    }

    fun verifyBackupFile(
        file: java.io.File,
        expectedFileSha256: String? = null
    ): Result<com.example.models.VerifiedBackupReceipt> {
        return try {
            if (!file.exists() || !file.isFile) {
                return Result.failure(IllegalStateException("Backup file does not exist: ${file.name}"))
            }
            val bytes = file.readBytes()
            if (bytes.isEmpty()) {
                return Result.failure(IllegalStateException("Backup file is empty (0 bytes): ${file.name}"))
            }
            val actualSha256 = sha256Hex(bytes)
            if (!expectedFileSha256.isNullOrBlank() && !actualSha256.equals(expectedFileSha256, ignoreCase = true)) {
                return Result.failure(IllegalStateException("Backup file SHA-256 mismatch"))
            }
            val jsonText = bytes.toString(Charsets.UTF_8)
            val preview = inspectBackupFromJson(jsonText, file.name).getOrElse { throw it }
            if (!preview.isChecksumValid) {
                return Result.failure(IllegalStateException("Backup payload checksum verification failed"))
            }
            Result.success(
                com.example.models.VerifiedBackupReceipt(
                    fileName = file.name,
                    absolutePath = file.absolutePath,
                    sha256 = actualSha256,
                    byteCount = bytes.size.toLong(),
                    createdAtMillis = preview.exportedAtMillis,
                    customerCount = preview.customerCount,
                    transactionCount = preview.transactionCount,
                    verified = true
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun saveDailyLocalBackup(maxRetainedFiles: Int = 7): Result<java.io.File> {
        return try {
            val (jsonString, payload) = buildBackupJson()
            val dir = java.io.File(context.filesDir, "daily_backups").apply { mkdirs() }
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date(payload.exportedAtMillis))
            val target = java.io.File(dir, "SmartLedger-auto-$stamp.json")
            target.writeText(jsonString, Charsets.UTF_8)

            // Prune older daily snapshots beyond maxRetainedFiles
            dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(maxRetainedFiles.coerceAtLeast(1))
                ?.forEach { oldFile -> oldFile.delete() }

            db.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = target.name,
                    fileUri = target.absolutePath,
                    action = "AUTO_DAILY",
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    status = "SUCCESS",
                    message = "Automatic daily local snapshot saved"
                )
            )
            Result.success(target)
        } catch (e: Exception) {
            db.systemDao().insertTechnicalError(
                TechnicalErrorLogEntity(
                    source = "BackupManager.saveDailyLocalBackup",
                    message = e.message ?: "Daily backup error",
                    stackTrace = e.stackTraceToString().take(1500)
                )
            )
            Result.failure(e)
        }
    }

    fun listDailyLocalBackups(): List<java.io.File> {
        val dir = java.io.File(context.filesDir, "daily_backups")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    fun inspectBackupFile(file: java.io.File): Result<BackupPreview> {
        return try {
            val text = file.readText(Charsets.UTF_8)
            inspectBackupFromJson(text, file.name)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

