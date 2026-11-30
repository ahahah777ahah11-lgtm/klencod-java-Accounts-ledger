package com.example.sms

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import androidx.core.net.toUri
import com.example.dao.MessagingDao
import com.example.models.SmsLogEntity
import com.example.models.SmsLogStatus
import com.example.models.SmsMethod
import com.example.utils.Formatters

class SmsManagerService(
    private val context: Context,
    private val messagingDao: MessagingDao
) {
    /**
     * Direct silent SMS (SEND_SMS) is intentionally NOT requested in this application
     * to comply with Google Play policy and protect users from unauthorized SMS charges.
     */
    fun hasSendSmsPermission(): Boolean = false

    fun hasTelephonySupport(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    }

    fun isWhatsAppInstalled(): Boolean = resolveInstalledWhatsAppPackage() != null

    private fun resolveInstalledWhatsAppPackage(): String? {
        val pm = context.packageManager
        val candidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        return candidates.firstOrNull { pkg ->
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
            }.isSuccess
        }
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
     * Method 1 (Compliant): Opens the device SMS app via ACTION_SENDTO (smsto:) with pre-filled recipient & text.
     * Requires explicit user confirmation in the system Messaging app and zero SMS permissions.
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
        } catch (e: ActivityNotFoundException) {
            messagingDao.updateSmsLogStatus(
                logId,
                SmsLogStatus.FAILED.name,
                "No SMS messaging app installed on this device"
            )
            Result.failure(IllegalStateException("No SMS messaging app installed on this device", e))
        } catch (e: Exception) {
            messagingDao.updateSmsLogStatus(
                logId,
                SmsLogStatus.FAILED.name,
                e.message ?: "Unable to open Messaging app"
            )
            Result.failure(e)
        }
    }

    /**
     * Method 2 (Compliant): Opens WhatsApp / WhatsApp Business with the prefilled customer balance or reminder message.
     * Falls back to wa.me URI if direct package targeting isn't resolved, and handles missing app cleanly.
     */
    suspend fun openWhatsApp(
        customerId: Long?,
        customerName: String,
        phone: String,
        message: String,
        category: String = "GENERAL",
        batchItemId: Long? = null
    ): Result<Long> {
        val cleanPhone = Formatters.normalizePhone(phone)
        val digitsOnly = cleanPhone.filter { it.isDigit() }
        if (!Formatters.isValidPhone(cleanPhone) || digitsOnly.length < 7) {
            messagingDao.insertSmsLog(
                SmsLogEntity(
                    customerId = customerId,
                    customerName = customerName,
                    phoneNumber = phone,
                    messageBody = message,
                    method = SmsMethod.WHATSAPP.name,
                    status = SmsLogStatus.SKIPPED_INVALID.name,
                    errorMessage = "Invalid phone number for WhatsApp",
                    direction = "OUTGOING",
                    category = category,
                    batchItemId = batchItemId
                )
            )
            return Result.failure(IllegalArgumentException("Invalid phone number for WhatsApp: $phone"))
        }

        val logId = messagingDao.insertSmsLog(
            SmsLogEntity(
                customerId = customerId,
                customerName = customerName,
                phoneNumber = cleanPhone,
                messageBody = message,
                method = SmsMethod.WHATSAPP.name,
                status = SmsLogStatus.PREPARED_OPENED_APP.name,
                direction = "OUTGOING",
                category = category,
                batchItemId = batchItemId
            )
        )

        val uri = buildWhatsAppUri(cleanPhone, message)
        return try {
            val installedPkg = resolveInstalledWhatsAppPackage()
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                if (installedPkg != null) {
                    setPackage(installedPkg)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(logId)
        } catch (e: ActivityNotFoundException) {
            messagingDao.updateSmsLogStatus(
                logId,
                SmsLogStatus.FAILED.name,
                "WhatsApp is not installed or no browser available"
            )
            Result.failure(IllegalStateException("WhatsApp is not installed on this device", e))
        } catch (e: Exception) {
            messagingDao.updateSmsLogStatus(
                logId,
                SmsLogStatus.FAILED.name,
                e.message ?: "Unable to launch WhatsApp"
            )
            Result.failure(e)
        }
    }

    /**
     * Disabled by policy: Direct silent SMS via SmsManager/SEND_SMS is prohibited.
     * Kept solely for API binary compatibility and fails explicitly without sending carrier SMS.
     */
    @Deprecated("Direct SMS is disabled per user policy; use openMessagingApp or openWhatsApp")
    suspend fun sendDirectSms(
        customerId: Long?,
        customerName: String,
        phone: String,
        message: String,
        category: String = "GENERAL",
        batchItemId: Long? = null
    ): Result<Long> {
        val cleanPhone = Formatters.normalizePhone(phone)
        val logId = messagingDao.insertSmsLog(
            SmsLogEntity(
                customerId = customerId,
                customerName = customerName,
                phoneNumber = cleanPhone.ifBlank { phone },
                messageBody = message,
                method = SmsMethod.DIRECT_SMS.name,
                status = SmsLogStatus.FAILED.name,
                errorMessage = "Direct silent SMS is disabled; use Messaging App (ACTION_SENDTO) or WhatsApp",
                direction = "OUTGOING",
                category = category,
                batchItemId = batchItemId
            )
        )
        return Result.failure(
            UnsupportedOperationException(
                "Direct silent SMS is disabled (log=$logId); use Messaging App or WhatsApp."
            )
        )
    }

    companion object {
        fun buildWhatsAppUri(phone: String, message: String): Uri {
            val digits = Formatters.normalizePhone(phone).filter { it.isDigit() }
            val encodedText = Uri.encode(message)
            return "https://wa.me/$digits?text=$encodedText".toUri()
        }
    }
}
