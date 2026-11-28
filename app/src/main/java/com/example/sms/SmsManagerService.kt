package com.example.sms

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.example.dao.MessagingDao
import com.example.models.SmsLogEntity
import com.example.models.SmsLogStatus
import com.example.models.SmsMethod
import com.example.utils.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsManagerService(
    private val context: Context,
    private val messagingDao: MessagingDao
) {
    fun hasSendSmsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasTelephonySupport(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    }

    fun isDefaultSmsApp(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                roleManager?.isRoleHeld(RoleManager.ROLE_SMS) == true
            } else {
                Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Method 1: Opens the Android Messaging app prefilled with recipient and message body.
     * Logs attempt as PREPARED_OPENED_APP (never falsely marks as DELIVERED).
     */
    suspend fun openMessagingApp(
        customerId: Long?,
        customerName: String,
        phone: String,
        message: String,
        category: String = "GENERAL",
        batchItemId: Long? = null
    ): Result<Long> {
        val cleanPhone = Formatters.normalizePhone(phone)
        if (!Formatters.isValidPhone(cleanPhone)) {
            messagingDao.insertSmsLog(
                SmsLogEntity(
                    customerId = customerId,
                    customerName = customerName,
                    phoneNumber = phone,
                    messageBody = message,
                    method = SmsMethod.INTENT_APP.name,
                    status = SmsLogStatus.SKIPPED_INVALID.name,
                    errorMessage = "Invalid phone number",
                    direction = "OUTGOING",
                    category = category,
                    batchItemId = batchItemId
                )
            )
            return Result.failure(IllegalArgumentException("Invalid phone number: $phone"))
        }

        val logId = messagingDao.insertSmsLog(
            SmsLogEntity(
                customerId = customerId,
                customerName = customerName,
                phoneNumber = cleanPhone,
                messageBody = message,
                method = SmsMethod.INTENT_APP.name,
                status = SmsLogStatus.PREPARED_OPENED_APP.name,
                direction = "OUTGOING",
                category = category,
                batchItemId = batchItemId
            )
        )

        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = "smsto:$cleanPhone".toUri()
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(logId)
        } catch (e: Exception) {
            messagingDao.updateSmsLogStatus(
                logId,
                SmsLogStatus.FAILED.name,
                e.message ?: "No SMS app available"
            )
            Result.failure(e)
        }
    }

    /**
     * Method 2: Direct SMS sending via SmsManager when SEND_SMS is granted.
     * Logs SENT_REQUESTED initially and only updates to DELIVERED/FAILED when
     * the system PendingIntent broadcast confirms actual outcome.
     */
    suspend fun sendDirectSms(
        customerId: Long?,
        customerName: String,
        phone: String,
        message: String,
        category: String = "GENERAL",
        batchItemId: Long? = null
    ): Result<Long> {
        val cleanPhone = Formatters.normalizePhone(phone)
        if (!Formatters.isValidPhone(cleanPhone)) {
            messagingDao.insertSmsLog(
                SmsLogEntity(
                    customerId = customerId,
                    customerName = customerName,
                    phoneNumber = phone,
                    messageBody = message,
                    method = SmsMethod.DIRECT_SMS.name,
                    status = SmsLogStatus.SKIPPED_INVALID.name,
                    errorMessage = "Invalid phone number",
                    direction = "OUTGOING",
                    category = category,
                    batchItemId = batchItemId
                )
            )
            return Result.failure(IllegalArgumentException("Invalid phone number"))
        }

        if (!hasSendSmsPermission()) {
            val logId = messagingDao.insertSmsLog(
                SmsLogEntity(
                    customerId = customerId,
                    customerName = customerName,
                    phoneNumber = cleanPhone,
                    messageBody = message,
                    method = SmsMethod.DIRECT_SMS.name,
                    status = SmsLogStatus.FAILED.name,
                    errorMessage = "SEND_SMS permission not granted",
                    direction = "OUTGOING",
                    category = category,
                    batchItemId = batchItemId
                )
            )
            return Result.failure(SecurityException("SEND_SMS permission not granted (log=$logId)"))
        }

        val logId = messagingDao.insertSmsLog(
            SmsLogEntity(
                customerId = customerId,
                customerName = customerName,
                phoneNumber = cleanPhone,
                messageBody = message,
                method = SmsMethod.DIRECT_SMS.name,
                status = SmsLogStatus.SENT_REQUESTED.name,
                direction = "OUTGOING",
                category = category,
                batchItemId = batchItemId
            )
        )

        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            } ?: throw IllegalStateException("SmsManager unavailable on this device")

            val sentAction = "com.example.SMS_SENT_$logId"
            val deliveredAction = "com.example.SMS_DELIVERED_$logId"
            val unregistered = java.util.concurrent.atomic.AtomicBoolean(false)
            lateinit var receiver: BroadcastReceiver
            fun unregisterSafely() {
                if (unregistered.compareAndSet(false, true)) {
                    try {
                        context.applicationContext.unregisterReceiver(receiver)
                    } catch (_: Exception) {
                    }
                }
            }

            receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val act = intent?.action ?: return
                    val code = resultCode
                    CoroutineScope(Dispatchers.IO).launch {
                        when (act) {
                            sentAction -> {
                                if (code != Activity.RESULT_OK) {
                                    messagingDao.updateSmsLogStatus(
                                        logId,
                                        SmsLogStatus.FAILED.name,
                                        "SMS radio send failed (code=$code)"
                                    )
                                    unregisterSafely()
                                }
                            }
                            deliveredAction -> {
                                if (code == Activity.RESULT_OK) {
                                    messagingDao.updateSmsLogStatus(logId, SmsLogStatus.DELIVERED.name, "")
                                } else {
                                    messagingDao.updateSmsLogStatus(
                                        logId,
                                        SmsLogStatus.FAILED.name,
                                        "Delivery unconfirmed (code=$code)"
                                    )
                                }
                                unregisterSafely()
                            }
                        }
                    }
                }
            }

            val filter = IntentFilter().apply {
                addAction(sentAction)
                addAction(deliveredAction)
            }
            ContextCompat.registerReceiver(
                context.applicationContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

            // Guarantee receiver cleanup if carrier never returns a delivery broadcast
            CoroutineScope(Dispatchers.IO).launch {
                kotlinx.coroutines.delay(90_000L)
                unregisterSafely()
            }

            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val sentIntent = Intent(sentAction).setPackage(context.packageName)
            val deliveredIntent = Intent(deliveredAction).setPackage(context.packageName)
            val sentPi = PendingIntent.getBroadcast(context, logId.toInt(), sentIntent, flags)
            val deliveredPi = PendingIntent.getBroadcast(context, logId.toInt() + 100000, deliveredIntent, flags)

            val parts = smsManager.divideMessage(message)
            try {
                if (parts.size > 1) {
                    val sentList = ArrayList<PendingIntent>(parts.size).apply { repeat(parts.size) { add(sentPi) } }
                    val delList = ArrayList<PendingIntent>(parts.size).apply { repeat(parts.size) { add(deliveredPi) } }
                    smsManager.sendMultipartTextMessage(cleanPhone, null, parts, sentList, delList)
                } else {
                    smsManager.sendTextMessage(cleanPhone, null, message, sentPi, deliveredPi)
                }
            } catch (sendEx: Exception) {
                unregisterSafely()
                throw sendEx
            }
            Result.success(logId)
        } catch (e: Exception) {
            messagingDao.updateSmsLogStatus(
                logId,
                SmsLogStatus.FAILED.name,
                e.message ?: "Direct SMS failed"
            )
            Result.failure(e)
        }
    }
}
