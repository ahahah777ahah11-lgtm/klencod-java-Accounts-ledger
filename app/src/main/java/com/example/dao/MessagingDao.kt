package com.example.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.models.CustomerGroupEntity
import com.example.models.ReminderEntity
import com.example.models.ScheduledMessageEntity
import com.example.models.SmsBatchEntity
import com.example.models.SmsBatchItemEntity
import com.example.models.SmsLogEntity
import com.example.models.SmsTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MessagingDao {
    @Query("SELECT * FROM sms_logs ORDER BY sentAtMillis DESC, id DESC")
    fun observeAllSmsLogs(): Flow<List<SmsLogEntity>>

    @Query("SELECT * FROM sms_logs ORDER BY id ASC")
    suspend fun getAllSmsLogsOnce(): List<SmsLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSmsLog(log: SmsLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSmsLogsReplace(logs: List<SmsLogEntity>)

    @Query("UPDATE sms_logs SET status = :status, errorMessage = :errorMessage WHERE id = :id")
    suspend fun updateSmsLogStatus(id: Long, status: String, errorMessage: String = "")

    @Query("SELECT * FROM sms_templates ORDER BY isDefault DESC, id ASC")
    fun observeAllTemplates(): Flow<List<SmsTemplateEntity>>

    @Query("SELECT * FROM sms_templates ORDER BY id ASC")
    suspend fun getAllTemplatesOnce(): List<SmsTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: SmsTemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllTemplatesReplace(templates: List<SmsTemplateEntity>)

    @Update
    suspend fun updateTemplate(template: SmsTemplateEntity)

    @Delete
    suspend fun deleteTemplate(template: SmsTemplateEntity)

    @Query("UPDATE sms_templates SET isDefault = CASE WHEN id = :templateId THEN 1 ELSE 0 END")
    suspend fun setDefaultTemplate(templateId: Long)

    @Query("SELECT * FROM reminders ORDER BY dueDateMillis ASC")
    fun observeAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders ORDER BY id ASC")
    suspend fun getAllRemindersOnce(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE customerId = :customerId LIMIT 1")
    suspend fun getReminderForCustomer(customerId: Long): ReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ReminderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllRemindersReplace(reminders: List<ReminderEntity>)

    // Customer Groups
    @Query("SELECT * FROM customer_groups ORDER BY createdAtMillis DESC")
    fun observeCustomerGroups(): Flow<List<CustomerGroupEntity>>

    @Query("SELECT * FROM customer_groups ORDER BY id ASC")
    suspend fun getAllCustomerGroupsOnce(): List<CustomerGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomerGroup(group: CustomerGroupEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllCustomerGroupsReplace(groups: List<CustomerGroupEntity>)

    @Delete
    suspend fun deleteCustomerGroup(group: CustomerGroupEntity)

    // Batch SMS
    @Query("SELECT * FROM sms_batches ORDER BY createdAtMillis DESC")
    fun observeSmsBatches(): Flow<List<SmsBatchEntity>>

    @Query("SELECT * FROM sms_batches ORDER BY id ASC")
    suspend fun getAllSmsBatchesOnce(): List<SmsBatchEntity>

    @Query("SELECT * FROM sms_batches WHERE id = :batchId")
    suspend fun getSmsBatchById(batchId: Long): SmsBatchEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSmsBatch(batch: SmsBatchEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSmsBatchesReplace(batches: List<SmsBatchEntity>)

    @Update
    suspend fun updateSmsBatch(batch: SmsBatchEntity)

    @Query("SELECT * FROM sms_batch_items WHERE batchId = :batchId ORDER BY batchNumber ASC, id ASC")
    fun observeBatchItems(batchId: Long): Flow<List<SmsBatchItemEntity>>

    @Query("SELECT * FROM sms_batch_items ORDER BY id ASC")
    suspend fun getAllBatchItemsOnce(): List<SmsBatchItemEntity>

    @Query("SELECT * FROM sms_batch_items WHERE batchId = :batchId ORDER BY batchNumber ASC, id ASC")
    suspend fun getBatchItemsOnce(batchId: Long): List<SmsBatchItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllBatchItemsReplace(items: List<SmsBatchItemEntity>): List<Long>

    @Update
    suspend fun updateBatchItem(item: SmsBatchItemEntity)

    // Scheduled Messages
    @Query("SELECT * FROM scheduled_messages ORDER BY scheduledAtMillis ASC")
    fun observeScheduledMessages(): Flow<List<ScheduledMessageEntity>>

    @Query("SELECT * FROM scheduled_messages ORDER BY id ASC")
    suspend fun getAllScheduledMessagesOnce(): List<ScheduledMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduledMessage(msg: ScheduledMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllScheduledMessagesReplace(msgs: List<ScheduledMessageEntity>)

    @Update
    suspend fun updateScheduledMessage(msg: ScheduledMessageEntity)

    @Delete
    suspend fun deleteScheduledMessage(msg: ScheduledMessageEntity)

    @Query("DELETE FROM sms_logs") suspend fun deleteAllSmsLogs()
    @Query("DELETE FROM sms_templates") suspend fun deleteAllTemplates()
    @Query("DELETE FROM reminders") suspend fun deleteAllReminders()
    @Query("DELETE FROM customer_groups") suspend fun deleteAllCustomerGroups()
    @Query("DELETE FROM sms_batches") suspend fun deleteAllSmsBatches()
    @Query("DELETE FROM sms_batch_items") suspend fun deleteAllSmsBatchItems()
    @Query("DELETE FROM scheduled_messages") suspend fun deleteAllScheduledMessages()
}
