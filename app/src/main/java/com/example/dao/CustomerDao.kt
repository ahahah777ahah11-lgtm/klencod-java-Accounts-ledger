package com.example.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.models.CustomerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY fullName COLLATE NOCASE ASC")
    fun observeAllCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY id ASC")
    suspend fun getAllCustomersOnce(): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE id = :id")
    fun observeCustomerById(id: Long): Flow<CustomerEntity?>

    @Query("SELECT * FROM customers WHERE id = :id")
    suspend fun getCustomerById(id: Long): CustomerEntity?

    @Query("SELECT * FROM customers WHERE phone = :phone LIMIT 1")
    suspend fun findByPhone(phone: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE LOWER(TRIM(fullName)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun findByExactName(name: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE fullName LIKE '%' || :query || '%' OR phone LIKE '%' || :query || '%'")
    suspend fun findSimilarCustomers(query: String): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomer(customer: CustomerEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllReplace(customers: List<CustomerEntity>)

    @Update
    suspend fun updateCustomer(customer: CustomerEntity)

    @Query("UPDATE customers SET status = :status, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE customers SET lastTransactionDateMillis = :dateMillis, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateLastTransactionDate(id: Long, dateMillis: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM customers WHERE importSourceKey = :sourceKey ORDER BY id ASC")
    suspend fun getCustomersByImportSource(sourceKey: String): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE importBatchId = :batchId ORDER BY id ASC")
    suspend fun getCustomersByImportBatch(batchId: String): List<CustomerEntity>

    @Query("UPDATE customers SET isManuallyModified = 1, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun markCustomerManuallyModified(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE customers SET importBatchId = :batchId, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateCustomerImportBatch(id: Long, batchId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE customers SET importBatchId = '' WHERE id = :id")
    suspend fun clearBatchOnCustomer(id: Long)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteCustomerById(id: Long)

    @Query("DELETE FROM customers")
    suspend fun deleteAll()
}
