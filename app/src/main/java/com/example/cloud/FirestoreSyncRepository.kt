package com.example.cloud

import android.content.Context
import android.os.Build
import com.example.R
import com.example.backup.BackupManager
import com.example.database.AppDatabase
import com.example.models.BackupHistoryEntity
import com.example.models.BackupRestoreResult
import com.example.models.NotificationItemEntity
import com.example.models.NotificationType
import com.example.repositories.LedgerRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CloudSyncSummary(
    val syncedCustomers: Int,
    val syncedTransactions: Int,
    val backupId: String,
    val syncedAtMillis: Long,
    val checksum: String
)

class FirestoreSyncRepository(
    private val firestore: FirebaseFirestore,
    private val roomDb: AppDatabase,
    private val backupManager: BackupManager,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(
        context: Context,
        roomDb: AppDatabase,
        backupManager: BackupManager
    ) : this(
        firestore = run {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            if (dbId == "(default)" || dbId.isBlank()) {
                Firebase.firestore
            } else {
                FirebaseFirestore.getInstance(com.google.firebase.FirebaseApp.getInstance(), dbId)
            }
        },
        roomDb = roomDb,
        backupManager = backupManager
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Google Sign-In is required before accessing Firestore cloud sync.")
        }
        return uid
    }

    fun observeProfile(userId: String): Flow<UserCloudProfile?> {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return emptyFlow()
        val path = "users/$userId"
        return firestore.collection("users")
            .document(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject(UserCloudProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
                throw error
            }
    }

    fun observeSyncedCustomers(userId: String): Flow<List<SyncedCustomer>> {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return emptyFlow()
        val path = "users/$userId/customers"
        return firestore.collection("users")
            .document(userId)
            .collection("customers")
            .orderBy("fullName", Query.Direction.ASCENDING)
            .limit(100)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(SyncedCustomer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeBackups(userId: String): Flow<List<CloudBackupSnapshot>> {
        if (userId.isBlank() || auth.currentUser?.uid != userId) return emptyFlow()
        val path = "users/$userId/backups"
        return firestore.collection("users")
            .document(userId)
            .collection("backups")
            .orderBy("exportedAtMillis", Query.Direction.DESCENDING)
            .limit(12)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(CloudBackupSnapshot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    suspend fun syncRoomToFirestore(): Result<CloudSyncSummary> {
        var activePath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val user = auth.currentUser
            val userDocRef = firestore.collection("users").document(uid)
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android Device" }.take(120)

            val ledgerRepo = LedgerRepository(roomDb)
            val customerSummaries = ledgerRepo.getAllCustomerSummariesOnce()
            val customerNameMap = customerSummaries.associate { it.customer.id to it.customer.fullName }
            val transactions = roomDb.accountingDao().getAllTransactionsOnce()
            val settings = roomDb.systemDao().getSettingsOnce()
            val (jsonString, payload) = backupManager.buildBackupJson()

            val compressedArchive = BackupArchiveCodec.compressToGzipBase64(jsonString)
            if (compressedArchive.length > 845_000) {
                return Result.failure(
                    IllegalStateException("Compressed backup exceeds single-snapshot cloud size limit; use Google Drive backup for oversized archives.")
                )
            }

            // Determine existing customer & tx doc IDs so updates preserve immutable createdAt & userId
            activePath = "users/$uid/customers"
            val existingCustIds = userDocRef.collection("customers").get().await().documents.map { it.id }.toSet()

            activePath = "users/$uid/transactions"
            val existingTxIds = userDocRef.collection("transactions").get().await().documents.map { it.id }.toSet()

            val writeOps = mutableListOf<Pair<Boolean, Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>>()

            for (cs in customerSummaries) {
                val docId = "cust_${cs.customer.id}"
                val model = SyncedCustomer(
                    userId = uid,
                    localId = cs.customer.id,
                    accountNumber = cs.customer.accountNumber,
                    fullName = cs.customer.fullName,
                    phone = cs.customer.phone,
                    altPhone = cs.customer.altPhone,
                    address = cs.customer.address,
                    companyName = cs.customer.companyName,
                    category = cs.customer.category,
                    status = cs.customer.status,
                    currentBalance = cs.currentBalance,
                    totalDebts = cs.totalDebts,
                    totalPayments = cs.totalPayments,
                    dueDateMillis = cs.customer.dueDateMillis,
                    notes = cs.customer.notes,
                    optedOutSms = cs.customer.isOptedOutSms
                )
                val ref = userDocRef.collection("customers").document(docId)
                val isExisting = docId in existingCustIds
                writeOps += isExisting to (ref to if (isExisting) model.toUpdateMap() else model.toCreateMap(uid))
            }

            for (tx in transactions) {
                val docId = "tx_${tx.id}"
                val model = SyncedTransaction(
                    userId = uid,
                    localId = tx.id,
                    customerLocalId = tx.customerId,
                    customerName = customerNameMap[tx.customerId] ?: "Customer #${tx.customerId}",
                    type = tx.type,
                    amount = tx.amount,
                    balanceAfter = tx.balanceAfter,
                    dateMillis = tx.dateMillis,
                    description = tx.description,
                    referenceNumber = tx.referenceNumber,
                    notes = tx.notes,
                    currencyCode = tx.currencyCode
                )
                val ref = userDocRef.collection("transactions").document(docId)
                val isExisting = docId in existingTxIds
                writeOps += isExisting to (ref to if (isExisting) model.toUpdateMap() else model.toCreateMap(uid))
            }

            // Execute in batches <= 400
            for (chunk in writeOps.chunked(400)) {
                val batch = firestore.batch()
                for ((isUpdate, refAndMap) in chunk) {
                    val (ref, dataMap) = refAndMap
                    if (isUpdate) batch.update(ref, dataMap) else batch.set(ref, dataMap)
                }
                batch.commit().await()
            }

            // Upload compressed multi-device restore snapshot (daily slot + latest slot)
            val dateKey = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(payload.exportedAtMillis))
            val backupId = "daily_$dateKey"
            val snapshotModel = CloudBackupSnapshot(
                userId = uid,
                deviceName = deviceName,
                checksumSha256 = payload.checksum,
                schemaVersion = payload.schemaVersion,
                archiveFormat = "GZIP_BASE64",
                archiveData = compressedArchive,
                customerCount = payload.customers.size,
                transactionCount = payload.transactions.size,
                invoiceCount = payload.invoices.size,
                exportedAtMillis = payload.exportedAtMillis
            )

            for (slotId in listOf("latest", backupId)) {
                val bRef = userDocRef.collection("backups").document(slotId)
                activePath = bRef.path
                val snap = bRef.get().await()
                if (snap.exists()) {
                    bRef.update(snapshotModel.toUpdateMap()).await()
                } else {
                    bRef.set(snapshotModel.toCreateMap(uid)).await()
                }
            }

            // Update or create user cloud profile
            activePath = userDocRef.path
            val profileModel = UserCloudProfile(
                userId = uid,
                email = user?.email.orEmpty(),
                displayName = user?.displayName.orEmpty(),
                storeName = settings?.storeName?.ifBlank { "Smart Ledger" } ?: "Smart Ledger",
                lastSyncedDevice = deviceName,
                customerCount = payload.customers.size,
                transactionCount = payload.transactions.size,
                backupChecksum = payload.checksum
            )
            val profileSnap = userDocRef.get().await()
            if (profileSnap.exists()) {
                userDocRef.update(profileModel.toUpdateMap()).await()
            } else {
                userDocRef.set(profileModel.toCreateMap(uid)).await()
            }

            roomDb.systemDao().insertBackupHistory(
                BackupHistoryEntity(
                    fileName = "firestore/$backupId",
                    action = "CLOUD_SYNC",
                    customerCount = payload.customers.size,
                    transactionCount = payload.transactions.size,
                    status = "SUCCESS",
                    message = "Synced to Firebase Firestore"
                )
            )
            roomDb.systemDao().insertNotification(
                NotificationItemEntity(
                    type = NotificationType.BACKUP_COMPLETED.name,
                    title = "تمت المزامنة السحابية / Cloud Sync Complete",
                    body = "${payload.customers.size} customers • ${payload.transactions.size} transactions",
                    targetRoute = "BACKUP"
                )
            )

            Result.success(
                CloudSyncSummary(
                    syncedCustomers = customerSummaries.size,
                    syncedTransactions = transactions.size,
                    backupId = backupId,
                    syncedAtMillis = payload.exportedAtMillis,
                    checksum = payload.checksum
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, activePath)
            Result.failure(e)
        }
    }

    suspend fun restoreFromCloudBackup(backupId: String): Result<BackupRestoreResult> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/backups/$backupId"
        return try {
            val uid = requireUserId()
            require(backupId.isNotBlank()) { "Backup ID cannot be blank" }
            val ref = firestore.collection("users").document(uid).collection("backups").document(backupId)
            docPath = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("Cloud backup snapshot '$backupId' was not found."))
            }
            val model = snap.toObject(CloudBackupSnapshot::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Failed to decode cloud backup snapshot."))
            val jsonText = BackupArchiveCodec.decompressFromGzipBase64(model.archiveData)
            val preview = backupManager.inspectBackupFromJson(jsonText, "cloud_$backupId.json")
                .getOrElse { return Result.failure(it) }
            val restoreResult = backupManager.restoreFromPreview(preview)
            Result.success(restoreResult)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath)
            Result.failure(e)
        }
    }
}
