package com.example.importexport

import androidx.room.withTransaction
import com.example.backup.BackupManager
import com.example.database.AppDatabase
import com.example.models.AuditLogEntity
import com.example.models.BatchDeletionResult
import com.example.models.BatchProtectionReport
import com.example.models.BatchProtectionResolution
import com.example.models.ConflictReason
import com.example.models.ImportBatchAuditEntity
import com.example.models.ProtectedRecordConflict
import com.example.models.TransactionType
import com.example.repositories.LedgerRepository

data class BatchCleanupCounts(
    val deletedCustomers: Int = 0,
    val deletedTransactions: Int = 0,
    val deletedProducts: Int = 0,
    val preservedRecords: Int = 0,
    val affectedSurvivingCustomerIds: Set<Long> = emptySet(),
    val conflictsDetected: Int = 0
)

/**
 * Inspects and protects manually modified, cross-batch shared, or linked accounting records
 * before any import batch deletion or replacement. Never deletes records belonging to other
 * batches, manual entries, or customers with remaining references.
 */
class ImportBatchProtectionEngine(
    private val db: AppDatabase,
    private val repository: LedgerRepository
) {
    suspend fun analyzeBatchProtection(
        batchId: String,
        operationType: String = "DELETE"
    ): BatchProtectionReport {
        val customerDao = db.customerDao()
        val accountingDao = db.accountingDao()
        val opsDao = db.operationsDao()
        val batch = db.systemDao().getImportBatchByBatchId(batchId)

        val batchCustomers = customerDao.getCustomersByImportBatch(batchId)
        val batchTxs = accountingDao.getTransactionsByImportBatch(batchId)
        val batchDebts = accountingDao.getDebtsByImportBatch(batchId).associateBy { it.id }
        val batchPayments = accountingDao.getPaymentsByImportBatch(batchId).associateBy { it.id }
        val batchProducts = opsDao.getProductsByImportBatch(batchId)

        val conflicts = mutableListOf<ProtectedRecordConflict>()
        var eligibleCustomers = 0
        var eligibleTxs = 0
        var eligibleProducts = 0

        for (c in batchCustomers) {
            val reasons = mutableListOf<ConflictReason>()
            if (c.isManuallyModified) reasons.add(ConflictReason.MANUALLY_MODIFIED)
            if (accountingDao.countOtherBatchTransactionsForCustomer(c.id, batchId) > 0) {
                reasons.add(ConflictReason.SHARED_WITH_OTHER_BATCH)
            }
            if (accountingDao.countManualTransactionsForCustomer(c.id) > 0) {
                reasons.add(ConflictReason.HAS_MANUAL_TRANSACTIONS)
            }
            if (opsDao.countInvoicesForCustomer(c.id) > 0) {
                reasons.add(ConflictReason.LINKED_INVOICE)
            }
            if (opsDao.countVouchersForCustomer(c.id) > 0) {
                reasons.add(ConflictReason.LINKED_VOUCHER)
            }
            if (opsDao.countTransfersForCustomer(c.id) > 0) {
                reasons.add(ConflictReason.LINKED_TRANSFER)
            }
            if (reasons.isNotEmpty()) {
                conflicts.add(
                    ProtectedRecordConflict(
                        entityType = "CUSTOMER",
                        recordId = c.id,
                        label = c.fullName,
                        reasons = reasons.distinct(),
                        details = reasons.distinct().joinToString(" • ") { it.labelEn }
                    )
                )
            } else {
                eligibleCustomers++
            }
        }

        for (tx in batchTxs) {
            val reasons = mutableListOf<ConflictReason>()
            if (tx.isManuallyModified) reasons.add(ConflictReason.MANUALLY_MODIFIED)
            when (tx.type) {
                TransactionType.DEBT.name -> {
                    val d = batchDebts[tx.sourceId]
                    if (d?.isManuallyModified == true) reasons.add(ConflictReason.MANUALLY_MODIFIED)
                    if (d?.invoiceId != null) reasons.add(ConflictReason.LINKED_INVOICE)
                }
                TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name -> {
                    val p = batchPayments[tx.sourceId]
                    if (p?.isManuallyModified == true) reasons.add(ConflictReason.MANUALLY_MODIFIED)
                    if (p?.transferId != null) reasons.add(ConflictReason.LINKED_TRANSFER)
                }
            }
            if (reasons.isNotEmpty()) {
                conflicts.add(
                    ProtectedRecordConflict(
                        entityType = "TRANSACTION",
                        recordId = tx.id,
                        label = "${tx.type} #${tx.id} (${tx.amount} ${tx.currencyCode})",
                        reasons = reasons.distinct(),
                        details = reasons.distinct().joinToString(" • ") { it.labelEn }
                    )
                )
            } else {
                eligibleTxs++
            }
        }

        for (p in batchProducts) {
            val reasons = mutableListOf<ConflictReason>()
            if (p.isManuallyModified) reasons.add(ConflictReason.MANUALLY_MODIFIED)
            if (opsDao.countInventoryMovementsForProduct(p.id) > 1) {
                reasons.add(ConflictReason.HAS_MANUAL_TRANSACTIONS)
            }
            if (reasons.isNotEmpty()) {
                conflicts.add(
                    ProtectedRecordConflict(
                        entityType = "PRODUCT",
                        recordId = p.id,
                        label = p.name,
                        reasons = reasons.distinct(),
                        details = reasons.distinct().joinToString(" • ") { it.labelEn }
                    )
                )
            } else {
                eligibleProducts++
            }
        }

        return BatchProtectionReport(
            targetBatchId = batchId,
            targetFileName = batch?.fileName ?: batchId,
            operationType = operationType,
            totalBatchCustomers = batchCustomers.size,
            totalBatchTransactions = batchTxs.size,
            totalBatchProducts = batchProducts.size,
            eligibleDeleteCustomers = eligibleCustomers,
            eligibleDeleteTransactions = eligibleTxs,
            eligibleDeleteProducts = eligibleProducts,
            conflicts = conflicts
        )
    }

    /**
     * Must be invoked inside an active Room transaction (`db.withTransaction { ... }`).
     */
    suspend fun executeProtectedBatchCleanupInTx(
        batchId: String,
        resolution: BatchProtectionResolution,
        newBatchStatus: String
    ): BatchCleanupCounts {
        if (batchId.isBlank() || resolution == BatchProtectionResolution.CANCEL) {
            return BatchCleanupCounts()
        }

        val customerDao = db.customerDao()
        val accountingDao = db.accountingDao()
        val opsDao = db.operationsDao()
        val systemDao = db.systemDao()

        val report = analyzeBatchProtection(batchId, operationType = newBatchStatus)
        val batchCustomers = customerDao.getCustomersByImportBatch(batchId)
        val batchTxs = accountingDao.getTransactionsByImportBatch(batchId)
        val batchDebts = accountingDao.getDebtsByImportBatch(batchId)
        val batchPayments = accountingDao.getPaymentsByImportBatch(batchId)
        val batchOpeningBalances = accountingDao.getOpeningBalancesByImportBatch(batchId)
        val batchAdjustments = accountingDao.getAdjustmentsByImportBatch(batchId)
        val batchProducts = opsDao.getProductsByImportBatch(batchId)

        if (resolution == BatchProtectionResolution.DETACH_PROTECTED_KEEP_RECORDS) {
            var preserved = 0
            batchCustomers.forEach { customerDao.clearBatchOnCustomer(it.id); preserved++ }
            batchTxs.forEach { accountingDao.clearBatchOnTransaction(it.id); preserved++ }
            batchDebts.forEach { accountingDao.clearBatchOnDebt(it.id) }
            batchPayments.forEach { accountingDao.clearBatchOnPayment(it.id) }
            batchOpeningBalances.forEach { accountingDao.clearBatchOnOpeningBalance(it.id) }
            batchAdjustments.forEach { accountingDao.clearBatchOnAdjustment(it.id) }
            batchProducts.forEach { opsDao.clearBatchOnProduct(it.id); preserved++ }

            systemDao.getImportBatchByBatchId(batchId)?.let { existing ->
                systemDao.updateImportBatch(
                    existing.copy(
                        status = if (newBatchStatus == "REPLACED") "REPLACED_KEPT_DATA" else "DETACHED",
                        preservedCount = existing.preservedCount + preserved,
                        deletedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            return BatchCleanupCounts(
                preservedRecords = preserved,
                conflictsDetected = report.conflicts.size
            )
        }

        // KEEP_PROTECTED_REPLACE_REST: delete only eligible un-modified items of this batch; preserve & detach conflicts.
        val protectedTxIds = report.conflicts
            .filter { it.entityType == "TRANSACTION" }
            .mapTo(mutableSetOf()) { it.recordId }
        val protectedCustIds = report.conflicts
            .filter { it.entityType == "CUSTOMER" }
            .mapTo(mutableSetOf()) { it.recordId }
        val protectedProdIds = report.conflicts
            .filter { it.entityType == "PRODUCT" }
            .mapTo(mutableSetOf()) { it.recordId }

        val debtsById = batchDebts.associateBy { it.id }
        val paymentsById = batchPayments.associateBy { it.id }
        val openingsById = batchOpeningBalances.associateBy { it.id }
        val adjustmentsById = batchAdjustments.associateBy { it.id }

        var deletedTxs = 0
        var preservedCount = 0
        val affectedCustomers = mutableSetOf<Long>()

        for (tx in batchTxs) {
            affectedCustomers.add(tx.customerId)
            val sourceProtected = when (tx.type) {
                TransactionType.DEBT.name -> {
                    val d = debtsById[tx.sourceId]
                    d != null && (d.isManuallyModified || d.invoiceId != null)
                }
                TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name -> {
                    val p = paymentsById[tx.sourceId]
                    p != null && (p.isManuallyModified || p.transferId != null)
                }
                TransactionType.OPENING_BALANCE.name -> openingsById[tx.sourceId]?.isManuallyModified == true
                TransactionType.ADJUSTMENT_DEBIT.name, TransactionType.ADJUSTMENT_CREDIT.name ->
                    adjustmentsById[tx.sourceId]?.isManuallyModified == true
                else -> false
            }

            if (tx.id in protectedTxIds || tx.isManuallyModified || sourceProtected) {
                accountingDao.clearBatchOnTransaction(tx.id)
                when (tx.type) {
                    TransactionType.DEBT.name -> accountingDao.clearBatchOnDebt(tx.sourceId)
                    TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name ->
                        accountingDao.clearBatchOnPayment(tx.sourceId)
                    TransactionType.OPENING_BALANCE.name ->
                        accountingDao.clearBatchOnOpeningBalance(tx.sourceId)
                    TransactionType.ADJUSTMENT_DEBIT.name, TransactionType.ADJUSTMENT_CREDIT.name ->
                        accountingDao.clearBatchOnAdjustment(tx.sourceId)
                }
                preservedCount++
            } else {
                when (tx.type) {
                    TransactionType.DEBT.name -> accountingDao.deleteDebtById(tx.sourceId)
                    TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name ->
                        accountingDao.deletePaymentById(tx.sourceId)
                    TransactionType.OPENING_BALANCE.name ->
                        accountingDao.deleteOpeningBalanceById(tx.sourceId)
                    TransactionType.ADJUSTMENT_DEBIT.name, TransactionType.ADJUSTMENT_CREDIT.name ->
                        accountingDao.deleteAdjustmentById(tx.sourceId)
                }
                accountingDao.deleteTransactionById(tx.id)
                deletedTxs++
            }
        }

        // Delete any dangling source records from this batch that were not manually modified and have no transaction left
        val survivingTxSourcePairs = accountingDao.getTransactionsByImportBatch(batchId)
            .mapTo(mutableSetOf()) { "${it.type}:${it.sourceId}" }
        for (d in accountingDao.getDebtsByImportBatch(batchId)) {
            if (!d.isManuallyModified && d.invoiceId == null && "DEBT:${d.id}" !in survivingTxSourcePairs) {
                accountingDao.deleteDebtById(d.id)
            } else {
                accountingDao.clearBatchOnDebt(d.id)
            }
        }
        for (p in accountingDao.getPaymentsByImportBatch(batchId)) {
            if (!p.isManuallyModified && p.transferId == null &&
                "PAYMENT:${p.id}" !in survivingTxSourcePairs &&
                "TRANSFER_PAYMENT:${p.id}" !in survivingTxSourcePairs
            ) {
                accountingDao.deletePaymentById(p.id)
            } else {
                accountingDao.clearBatchOnPayment(p.id)
            }
        }
        for (ob in accountingDao.getOpeningBalancesByImportBatch(batchId)) {
            if (!ob.isManuallyModified && "OPENING_BALANCE:${ob.id}" !in survivingTxSourcePairs) {
                accountingDao.deleteOpeningBalanceById(ob.id)
            } else {
                accountingDao.clearBatchOnOpeningBalance(ob.id)
            }
        }
        for (adj in accountingDao.getAdjustmentsByImportBatch(batchId)) {
            if (!adj.isManuallyModified &&
                "ADJUSTMENT_DEBIT:${adj.id}" !in survivingTxSourcePairs &&
                "ADJUSTMENT_CREDIT:${adj.id}" !in survivingTxSourcePairs
            ) {
                accountingDao.deleteAdjustmentById(adj.id)
            } else {
                accountingDao.clearBatchOnAdjustment(adj.id)
            }
        }

        var deletedProducts = 0
        for (prod in batchProducts) {
            if (prod.id in protectedProdIds || prod.isManuallyModified) {
                opsDao.clearBatchOnProduct(prod.id)
                preservedCount++
            } else {
                opsDao.deleteProduct(prod)
                deletedProducts++
            }
        }

        var deletedCustomers = 0
        for (cust in batchCustomers) {
            val remainingRefs =
                accountingDao.countTransactionsForCustomer(cust.id) +
                    accountingDao.countDebtsForCustomer(cust.id) +
                    accountingDao.countPaymentsForCustomer(cust.id) +
                    accountingDao.countOpeningBalancesForCustomer(cust.id) +
                    accountingDao.countAdjustmentsForCustomer(cust.id) +
                    opsDao.countInvoicesForCustomer(cust.id) +
                    opsDao.countVouchersForCustomer(cust.id) +
                    opsDao.countTransfersForCustomer(cust.id)

            if (cust.id in protectedCustIds || cust.isManuallyModified || remainingRefs > 0) {
                customerDao.clearBatchOnCustomer(cust.id)
                preservedCount++
                affectedCustomers.add(cust.id)
            } else {
                customerDao.deleteCustomerById(cust.id)
                affectedCustomers.remove(cust.id)
                deletedCustomers++
            }
        }

        val survivingAffected = mutableSetOf<Long>()
        for (cid in affectedCustomers) {
            if (customerDao.getCustomerById(cid) != null) {
                repository.recalculateCustomerRunningBalancesInternal(cid)
                survivingAffected.add(cid)
            }
        }

        val finalStatus = when {
            preservedCount > 0 && (deletedTxs > 0 || deletedCustomers > 0 || deletedProducts > 0) ->
                if (newBatchStatus == "REPLACED") "REPLACED_PARTIAL" else "PARTIALLY_DELETED"
            preservedCount > 0 ->
                if (newBatchStatus == "REPLACED") "REPLACED_KEPT_DATA" else "DETACHED"
            else -> newBatchStatus
        }
        systemDao.getImportBatchByBatchId(batchId)?.let { existing ->
            systemDao.updateImportBatch(
                existing.copy(
                    status = finalStatus,
                    deletedCount = existing.deletedCount + deletedCustomers + deletedTxs + deletedProducts,
                    preservedCount = existing.preservedCount + preservedCount,
                    deletedAtMillis = System.currentTimeMillis()
                )
            )
        }

        return BatchCleanupCounts(
            deletedCustomers = deletedCustomers,
            deletedTransactions = deletedTxs,
            deletedProducts = deletedProducts,
            preservedRecords = preservedCount,
            affectedSurvivingCustomerIds = survivingAffected,
            conflictsDetected = report.conflicts.size
        )
    }

    suspend fun deleteBatchSafely(
        batchId: String,
        backupManager: BackupManager,
        userConfirmed: Boolean,
        resolution: BatchProtectionResolution = BatchProtectionResolution.KEEP_PROTECTED_REPLACE_REST,
        postMergeValidator: (() -> Unit)? = null
    ): BatchDeletionResult {
        val report = analyzeBatchProtection(batchId, operationType = "DELETE")
        if (!userConfirmed || resolution == BatchProtectionResolution.CANCEL) {
            return BatchDeletionResult(
                batchId = batchId,
                success = false,
                message = "Batch deletion cancelled or awaiting explicit user confirmation.",
                protectionReport = report
            )
        }

        val backupReceipt = backupManager.createAndVerifyPreOperationBackup("del_batch_${batchId.takeLast(8)}")
            .getOrElse { err ->
                return BatchDeletionResult(
                    batchId = batchId,
                    success = false,
                    message = "Aborted deletion: pre-operation backup failed verification (${err.message})",
                    protectionReport = report
                )
            }

        return try {
            val counts = db.withTransaction {
                val res = executeProtectedBatchCleanupInTx(
                    batchId = batchId,
                    resolution = resolution,
                    newBatchStatus = "DELETED"
                )
                db.systemDao().insertImportBatchAudit(
                    ImportBatchAuditEntity(
                        batchId = batchId,
                        sourceFileName = report.targetFileName,
                        operationType = "DELETE",
                        deletedCount = res.deletedCustomers + res.deletedTransactions + res.deletedProducts,
                        preservedCount = res.preservedRecords,
                        userConfirmed = true,
                        backupReference = backupReceipt.fileName,
                        details = "Resolution=${resolution.name}, deletedCustomers=${res.deletedCustomers}, deletedTxs=${res.deletedTransactions}, deletedProducts=${res.deletedProducts}, preserved=${res.preservedRecords}"
                    )
                )
                db.accountingDao().insertAuditLog(
                    AuditLogEntity(
                        actionType = "IMPORT_BATCH_DELETED",
                        entityType = "IMPORT_BATCH",
                        summary = "Deleted batch $batchId (${report.targetFileName}): -${res.deletedCustomers} cust, -${res.deletedTransactions} tx, -${res.deletedProducts} items; preserved=${res.preservedRecords}"
                    )
                )
                postMergeValidator?.invoke()
                res
            }
            BatchDeletionResult(
                batchId = batchId,
                success = true,
                deletedCustomers = counts.deletedCustomers,
                deletedTransactions = counts.deletedTransactions,
                deletedProducts = counts.deletedProducts,
                preservedRecords = counts.preservedRecords,
                backupReference = backupReceipt.fileName,
                message = buildString {
                    append("Batch ${report.targetFileName} processed safely. ")
                    append("Deleted ${counts.deletedCustomers} customer(s), ${counts.deletedTransactions} transaction(s), ${counts.deletedProducts} product(s). ")
                    if (counts.preservedRecords > 0) {
                        append("Preserved ${counts.preservedRecords} protected/shared record(s).")
                    }
                },
                protectionReport = report
            )
        } catch (e: Exception) {
            BatchDeletionResult(
                batchId = batchId,
                success = false,
                backupReference = backupReceipt.fileName,
                message = "Batch deletion rolled back safely: ${e.message}",
                protectionReport = report
            )
        }
    }
}
