package com.example.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.models.AdjustmentEntity
import com.example.models.AuditLogEntity
import com.example.models.DebtEntity
import com.example.models.OpeningBalanceEntity
import com.example.models.PaymentEntity
import com.example.models.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountingDao {
    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC, id DESC")
    fun observeAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE customerId = :customerId ORDER BY dateMillis ASC, id ASC")
    fun observeTransactionsForCustomer(customerId: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE customerId = :customerId ORDER BY dateMillis ASC, id ASC")
    suspend fun getTransactionsForCustomerOnce(customerId: Long): List<TransactionEntity>

    @Query("SELECT * FROM transactions ORDER BY id ASC")
    suspend fun getAllTransactionsOnce(): List<TransactionEntity>

    @Query("SELECT * FROM debts ORDER BY dateMillis DESC, id DESC")
    fun observeAllDebts(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY id ASC")
    suspend fun getAllDebtsOnce(): List<DebtEntity>

    @Query("SELECT * FROM payments ORDER BY dateMillis DESC, id DESC")
    fun observeAllPayments(): Flow<List<PaymentEntity>>

    @Query("SELECT * FROM payments ORDER BY id ASC")
    suspend fun getAllPaymentsOnce(): List<PaymentEntity>

    @Query("SELECT * FROM opening_balances ORDER BY id ASC")
    suspend fun getAllOpeningBalancesOnce(): List<OpeningBalanceEntity>

    @Query("SELECT * FROM adjustments ORDER BY id ASC")
    suspend fun getAllAdjustmentsOnce(): List<AdjustmentEntity>

    @Query("SELECT * FROM audit_logs ORDER BY timestampMillis DESC LIMIT 300")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY id ASC")
    suspend fun getAllAuditLogsOnce(): List<AuditLogEntity>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: Long): TransactionEntity?

    @Query("SELECT * FROM debts WHERE id = :id LIMIT 1")
    suspend fun getDebtById(id: Long): DebtEntity?

    @Query("SELECT * FROM payments WHERE id = :id LIMIT 1")
    suspend fun getPaymentById(id: Long): PaymentEntity?

    @Query("SELECT * FROM opening_balances WHERE id = :id LIMIT 1")
    suspend fun getOpeningBalanceById(id: Long): OpeningBalanceEntity?

    @Query("SELECT * FROM adjustments WHERE id = :id LIMIT 1")
    suspend fun getAdjustmentById(id: Long): AdjustmentEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDebt(debt: DebtEntity): Long

    @androidx.room.Update
    suspend fun updateDebt(debt: DebtEntity)

    @Query("DELETE FROM debts WHERE id = :id")
    suspend fun deleteDebtById(id: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: PaymentEntity): Long

    @androidx.room.Update
    suspend fun updatePayment(payment: PaymentEntity)

    @Query("DELETE FROM payments WHERE id = :id")
    suspend fun deletePaymentById(id: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOpeningBalance(openingBalance: OpeningBalanceEntity): Long

    @androidx.room.Update
    suspend fun updateOpeningBalance(openingBalance: OpeningBalanceEntity)

    @Query("DELETE FROM opening_balances WHERE id = :id")
    suspend fun deleteOpeningBalanceById(id: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAdjustment(adjustment: AdjustmentEntity): Long

    @androidx.room.Update
    suspend fun updateAdjustment(adjustment: AdjustmentEntity)

    @Query("DELETE FROM adjustments WHERE id = :id")
    suspend fun deleteAdjustmentById(id: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @androidx.room.Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deleteTransactionById(id: Long)

    @Query("SELECT * FROM transactions WHERE customerId = :customerId AND referenceNumber = :ref")
    suspend fun getTransactionsByCustomerAndRef(customerId: Long, ref: String): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(log: AuditLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllDebtsReplace(items: List<DebtEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllPaymentsReplace(items: List<PaymentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllOpeningBalancesReplace(items: List<OpeningBalanceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllAdjustmentsReplace(items: List<AdjustmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTransactionsReplace(items: List<TransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllAuditLogsReplace(items: List<AuditLogEntity>)

    @Query("SELECT COUNT(*) FROM transactions WHERE customerId = :customerId AND type = :type AND ABS(amount - :amount) < 0.001 AND ABS(dateMillis - :dateMillis) < 60000")
    suspend fun countSimilarRecentTransactions(customerId: Long, type: String, amount: Double, dateMillis: Long): Int

    @Query("SELECT COUNT(*) FROM payments WHERE referenceNumber = :ref AND referenceNumber != ''")
    suspend fun countPaymentByReference(ref: String): Int

    @Query("SELECT DISTINCT customerId FROM transactions WHERE importSourceKey = :sourceKey")
    suspend fun getCustomerIdsWithTransactionsByImportSource(sourceKey: String): List<Long>

    @Query("SELECT DISTINCT customerId FROM debts WHERE importSourceKey = :sourceKey")
    suspend fun getCustomerIdsWithDebtsByImportSource(sourceKey: String): List<Long>

    @Query("SELECT DISTINCT customerId FROM payments WHERE importSourceKey = :sourceKey")
    suspend fun getCustomerIdsWithPaymentsByImportSource(sourceKey: String): List<Long>

    @Query("SELECT DISTINCT customerId FROM opening_balances WHERE importSourceKey = :sourceKey")
    suspend fun getCustomerIdsWithOpeningBalancesByImportSource(sourceKey: String): List<Long>

    @Query("SELECT DISTINCT customerId FROM adjustments WHERE importSourceKey = :sourceKey")
    suspend fun getCustomerIdsWithAdjustmentsByImportSource(sourceKey: String): List<Long>

    @Query("DELETE FROM transactions WHERE importSourceKey = :sourceKey")
    suspend fun deleteTransactionsByImportSource(sourceKey: String): Int

    @Query("DELETE FROM debts WHERE importSourceKey = :sourceKey")
    suspend fun deleteDebtsByImportSource(sourceKey: String): Int

    @Query("DELETE FROM payments WHERE importSourceKey = :sourceKey")
    suspend fun deletePaymentsByImportSource(sourceKey: String): Int

    @Query("DELETE FROM opening_balances WHERE importSourceKey = :sourceKey")
    suspend fun deleteOpeningBalancesByImportSource(sourceKey: String): Int

    @Query("DELETE FROM adjustments WHERE importSourceKey = :sourceKey")
    suspend fun deleteAdjustmentsByImportSource(sourceKey: String): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE customerId = :customerId")
    suspend fun countTransactionsForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM debts WHERE customerId = :customerId")
    suspend fun countDebtsForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM payments WHERE customerId = :customerId")
    suspend fun countPaymentsForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM opening_balances WHERE customerId = :customerId")
    suspend fun countOpeningBalancesForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM adjustments WHERE customerId = :customerId")
    suspend fun countAdjustmentsForCustomer(customerId: Long): Int

    @Query("SELECT * FROM transactions WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getTransactionsByImportBatch(batchId: String): List<TransactionEntity>

    @Query("SELECT * FROM debts WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getDebtsByImportBatch(batchId: String): List<DebtEntity>

    @Query("SELECT * FROM payments WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getPaymentsByImportBatch(batchId: String): List<PaymentEntity>

    @Query("SELECT * FROM opening_balances WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getOpeningBalancesByImportBatch(batchId: String): List<OpeningBalanceEntity>

    @Query("SELECT * FROM adjustments WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getAdjustmentsByImportBatch(batchId: String): List<AdjustmentEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE customerId = :customerId AND importBatchId != :batchId")
    suspend fun countTransactionsForCustomerNotInBatch(customerId: Long, batchId: String): Int

    @Query("SELECT COUNT(*) FROM debts WHERE customerId = :customerId AND importBatchId != :batchId")
    suspend fun countDebtsForCustomerNotInBatch(customerId: Long, batchId: String): Int

    @Query("SELECT COUNT(*) FROM payments WHERE customerId = :customerId AND importBatchId != :batchId")
    suspend fun countPaymentsForCustomerNotInBatch(customerId: Long, batchId: String): Int

    @Query("SELECT COUNT(*) FROM opening_balances WHERE customerId = :customerId AND importBatchId != :batchId")
    suspend fun countOpeningBalancesForCustomerNotInBatch(customerId: Long, batchId: String): Int

    @Query("SELECT COUNT(*) FROM adjustments WHERE customerId = :customerId AND importBatchId != :batchId")
    suspend fun countAdjustmentsForCustomerNotInBatch(customerId: Long, batchId: String): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE customerId = :customerId AND (importBatchId = '' OR isManuallyModified = 1)")
    suspend fun countManualTransactionsForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM transactions WHERE customerId = :customerId AND importBatchId != '' AND importBatchId != :batchId")
    suspend fun countOtherBatchTransactionsForCustomer(customerId: Long, batchId: String): Int

    @Query("UPDATE debts SET isManuallyModified = 1 WHERE id = :id")
    suspend fun markDebtManuallyModified(id: Long)

    @Query("UPDATE payments SET isManuallyModified = 1 WHERE id = :id")
    suspend fun markPaymentManuallyModified(id: Long)

    @Query("UPDATE opening_balances SET isManuallyModified = 1 WHERE id = :id")
    suspend fun markOpeningBalanceManuallyModified(id: Long)

    @Query("UPDATE adjustments SET isManuallyModified = 1 WHERE id = :id")
    suspend fun markAdjustmentManuallyModified(id: Long)

    @Query("UPDATE transactions SET isManuallyModified = 1 WHERE id = :id")
    suspend fun markTransactionManuallyModified(id: Long)

    @Query("UPDATE transactions SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnTransaction(id: Long)

    @Query("UPDATE debts SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnDebt(id: Long)

    @Query("UPDATE payments SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnPayment(id: Long)

    @Query("UPDATE opening_balances SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnOpeningBalance(id: Long)

    @Query("UPDATE adjustments SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnAdjustment(id: Long)

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM debts")
    suspend fun deleteAllDebts()

    @Query("DELETE FROM payments")
    suspend fun deleteAllPayments()

    @Query("DELETE FROM opening_balances")
    suspend fun deleteAllOpeningBalances()

    @Query("DELETE FROM adjustments")
    suspend fun deleteAllAdjustments()

    @Query("DELETE FROM audit_logs")
    suspend fun deleteAllAuditLogs()
}
