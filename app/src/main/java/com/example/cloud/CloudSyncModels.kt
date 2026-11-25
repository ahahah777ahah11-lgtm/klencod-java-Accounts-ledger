package com.example.cloud

import android.util.Base64
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Keep
@IgnoreExtraProperties
data class UserCloudProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val storeName: String = "Smart Ledger",
    val lastSyncedDevice: String = "Android",
    val customerCount: Int = 0,
    val transactionCount: Int = 0,
    val backupChecksum: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "email" to email.take(200),
        "displayName" to displayName.take(120),
        "storeName" to storeName.ifBlank { "Smart Ledger" }.take(150),
        "lastSyncedDevice" to lastSyncedDevice.ifBlank { "Android" }.take(120),
        "customerCount" to customerCount.coerceIn(0, 1_000_000),
        "transactionCount" to transactionCount.coerceIn(0, 10_000_000),
        "backupChecksum" to backupChecksum.take(128),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "email" to email.take(200),
        "displayName" to displayName.take(120),
        "storeName" to storeName.ifBlank { "Smart Ledger" }.take(150),
        "lastSyncedDevice" to lastSyncedDevice.ifBlank { "Android" }.take(120),
        "customerCount" to customerCount.coerceIn(0, 1_000_000),
        "transactionCount" to transactionCount.coerceIn(0, 10_000_000),
        "backupChecksum" to backupChecksum.take(128),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class SyncedCustomer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val accountNumber: String = "",
    val fullName: String = "",
    val phone: String = "",
    val altPhone: String = "",
    val address: String = "",
    val companyName: String = "",
    val category: String = "General",
    val status: String = "ACTIVE",
    val currentBalance: Double = 0.0,
    val totalDebts: Double = 0.0,
    val totalPayments: Double = 0.0,
    val dueDateMillis: Long? = null,
    val notes: String = "",
    val optedOutSms: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = buildMap<String, Any?> {
        put("userId", uid.take(128))
        put("localId", localId.coerceAtLeast(1L))
        put("accountNumber", accountNumber.take(64))
        put("fullName", fullName.ifBlank { "Customer" }.take(160))
        put("phone", phone.take(40))
        put("altPhone", altPhone.take(40))
        put("address", address.take(300))
        put("companyName", companyName.take(160))
        put("category", category.take(80))
        put("status", if (status == "ARCHIVED") "ARCHIVED" else "ACTIVE")
        put("currentBalance", currentBalance)
        put("totalDebts", totalDebts.coerceAtLeast(0.0))
        put("totalPayments", totalPayments.coerceAtLeast(0.0))
        if (dueDateMillis != null && dueDateMillis >= 0L) {
            put("dueDateMillis", dueDateMillis)
        }
        put("notes", notes.take(2000))
        put("optedOutSms", optedOutSms)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> = buildMap<String, Any?> {
        put("accountNumber", accountNumber.take(64))
        put("fullName", fullName.ifBlank { "Customer" }.take(160))
        put("phone", phone.take(40))
        put("altPhone", altPhone.take(40))
        put("address", address.take(300))
        put("companyName", companyName.take(160))
        put("category", category.take(80))
        put("status", if (status == "ARCHIVED") "ARCHIVED" else "ACTIVE")
        put("currentBalance", currentBalance)
        put("totalDebts", totalDebts.coerceAtLeast(0.0))
        put("totalPayments", totalPayments.coerceAtLeast(0.0))
        if (dueDateMillis != null && dueDateMillis >= 0L) {
            put("dueDateMillis", dueDateMillis)
        }
        put("notes", notes.take(2000))
        put("optedOutSms", optedOutSms)
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class SyncedTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val localId: Long = 0L,
    val customerLocalId: Long = 0L,
    val customerName: String = "",
    val type: String = "DEBT",
    val amount: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val dateMillis: Long = 0L,
    val description: String = "",
    val referenceNumber: String = "",
    val notes: String = "",
    val currencyCode: String = "SAR",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "localId" to localId.coerceAtLeast(1L),
        "customerLocalId" to customerLocalId.coerceAtLeast(1L),
        "customerName" to customerName.ifBlank { "Customer" }.take(160),
        "type" to normalizedTxType(type),
        "amount" to amount.coerceAtLeast(0.0),
        "balanceAfter" to balanceAfter,
        "dateMillis" to dateMillis.coerceAtLeast(0L),
        "description" to description.take(500),
        "referenceNumber" to referenceNumber.take(80),
        "notes" to notes.take(1000),
        "currencyCode" to currencyCode.ifBlank { "SAR" }.take(10),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "customerLocalId" to customerLocalId.coerceAtLeast(1L),
        "customerName" to customerName.ifBlank { "Customer" }.take(160),
        "type" to normalizedTxType(type),
        "amount" to amount.coerceAtLeast(0.0),
        "balanceAfter" to balanceAfter,
        "dateMillis" to dateMillis.coerceAtLeast(0L),
        "description" to description.take(500),
        "referenceNumber" to referenceNumber.take(80),
        "notes" to notes.take(1000),
        "currencyCode" to currencyCode.ifBlank { "SAR" }.take(10),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    companion object {
        private val ALLOWED_TYPES = setOf(
            "OPENING_BALANCE",
            "DEBT",
            "PAYMENT",
            "ADJUSTMENT_DEBIT",
            "ADJUSTMENT_CREDIT",
            "TRANSFER_PAYMENT"
        )

        fun normalizedTxType(raw: String): String =
            if (raw in ALLOWED_TYPES) raw else "DEBT"
    }
}

@Keep
@IgnoreExtraProperties
data class CloudBackupSnapshot(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "Android",
    val checksumSha256: String = "",
    val schemaVersion: Int = 2,
    val archiveFormat: String = "GZIP_BASE64",
    val archiveData: String = "",
    val customerCount: Int = 0,
    val transactionCount: Int = 0,
    val invoiceCount: Int = 0,
    val exportedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid.take(128),
        "deviceName" to deviceName.ifBlank { "Android" }.take(120),
        "checksumSha256" to checksumSha256.take(128),
        "schemaVersion" to schemaVersion.coerceIn(1, 100),
        "archiveFormat" to "GZIP_BASE64",
        "archiveData" to archiveData.take(850_000),
        "customerCount" to customerCount.coerceIn(0, 1_000_000),
        "transactionCount" to transactionCount.coerceIn(0, 10_000_000),
        "invoiceCount" to invoiceCount.coerceIn(0, 1_000_000),
        "exportedAtMillis" to exportedAtMillis.coerceAtLeast(0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "deviceName" to deviceName.ifBlank { "Android" }.take(120),
        "checksumSha256" to checksumSha256.take(128),
        "schemaVersion" to schemaVersion.coerceIn(1, 100),
        "archiveFormat" to "GZIP_BASE64",
        "archiveData" to archiveData.take(850_000),
        "customerCount" to customerCount.coerceIn(0, 1_000_000),
        "transactionCount" to transactionCount.coerceIn(0, 10_000_000),
        "invoiceCount" to invoiceCount.coerceIn(0, 1_000_000),
        "exportedAtMillis" to exportedAtMillis.coerceAtLeast(0L),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

object BackupArchiveCodec {
    fun compressToGzipBase64(plainText: String): String {
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { gzip ->
            gzip.write(plainText.toByteArray(Charsets.UTF_8))
        }
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    fun decompressFromGzipBase64(encoded: String): String {
        val compressed = Base64.decode(encoded, Base64.DEFAULT)
        return GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            gzip.readBytes().toString(Charsets.UTF_8)
        }
    }
}
