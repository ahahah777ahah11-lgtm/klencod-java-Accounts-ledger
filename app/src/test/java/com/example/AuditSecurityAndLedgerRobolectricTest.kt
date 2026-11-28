package com.example

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.cloud.GoogleDriveBackupService
import com.example.database.AppDatabase
import com.example.models.CustomerEntity
import com.example.models.InvoiceLineItem
import com.example.models.NotificationType
import com.example.models.PaymentMethod
import com.example.models.ScheduledMessageEntity
import com.example.repositories.LedgerRepository
import com.example.workers.OverdueReminderWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditSecurityAndLedgerRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `overdue worker never sends background sms even with permission and flags scheduled message for user`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)

        val custId = repo.addCustomer(
            CustomerEntity(fullName = "Tariq Salem", phone = "0501122334"),
            openingBalance = 250.0
        ).getOrThrow()

        val pastTime = System.currentTimeMillis() - 60_000L
        val msgId = repo.saveScheduledMessage(
            ScheduledMessageEntity(
                customerId = custId,
                customerName = "Tariq Salem",
                phoneNumber = "0501122334",
                messageBody = "Payment reminder",
                scheduledAtMillis = pastTime,
                status = "PENDING"
            )
        )

        OverdueReminderWorker.executeReminderAndSchedulePass(context, db)

        val smsLogs = db.messagingDao().getAllSmsLogsOnce()
        assertTrue("Expected zero silent SMS sends from worker", smsLogs.isEmpty())

        val scheduled = db.messagingDao().getAllScheduledMessagesOnce().first { it.id == msgId }
        assertEquals("READY_FOR_USER", scheduled.status)

        val notifications = db.systemDao().observeNotifications().first()
        assertTrue(notifications.any { it.type == NotificationType.SCHEDULED_TASK.name && it.targetId == msgId })
    }

    @Test
    fun `google drive backup service uses multipart related and rejects invalid file ids`() = runBlocking {
        var capturedUploadContentType = ""
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val url = req.url.toString()
            val jsonResponse = when {
                req.method == "GET" && url.contains("/files?") ->
                    """{"files":[]}"""
                req.method == "POST" && url.contains("uploadType=multipart") -> {
                    capturedUploadContentType = req.body?.contentType()?.toString().orEmpty()
                    """{"id":"drive_file_123","name":"backup.json","modifiedTime":"2026-11-28T00:00:00Z","size":"42"}"""
                }
                else -> """{"error":{"message":"Unexpected request"}}"""
            }
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(jsonResponse.toResponseBody("application/json".toMediaType()))
                .build()
        }

        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val driveService = GoogleDriveBackupService(context, client)

        val uploadRes = driveService.uploadOrUpdateBackup(
            accessToken = "fake-token",
            fileName = "backup.json",
            jsonContent = """{"version":1}"""
        )
        assertTrue(uploadRes.isSuccess)
        assertTrue(
            "Expected multipart/related Content-Type, got $capturedUploadContentType",
            capturedUploadContentType.startsWith("multipart/related")
        )

        val traversalRes = driveService.downloadBackupJson("fake-token", "../../etc/passwd")
        assertTrue(traversalRes.isFailure)
        val slashRes = driveService.downloadBackupJson("fake-token", "abc/def?alt=json")
        assertTrue(slashRes.isFailure)
        val blankRes = driveService.downloadBackupJson("fake-token", "   ")
        assertTrue(blankRes.isFailure)
    }

    @Test
    fun `backdated transactions recalculate chronological running balance and rapid docs do not collide`() = runBlocking {
        val custId = repo.addCustomer(
            CustomerEntity(fullName = "Nadia Mansoor", phone = "0554433221"),
            openingBalance = 0.0
        ).getOrThrow()

        val day1 = 1_700_000_000_000L
        val day2 = day1 + 86_400_000L
        val day3 = day2 + 86_400_000L

        // Insert Day 3 debt first (500.0)
        repo.recordDebt(custId, 500.0, day3, null, "Day 3 Debt", "").getOrThrow()
        // Insert Day 1 backdated debt (200.0)
        repo.recordDebt(custId, 200.0, day1, null, "Day 1 Backdated Debt", "").getOrThrow()
        // Insert Day 2 backdated payment (150.0)
        repo.recordPayment(custId, 150.0, day2, PaymentMethod.CASH.name, "", "Day 2 Backdated Payment").getOrThrow()

        val txs = db.accountingDao().getTransactionsForCustomerOnce(custId)
        assertEquals(3, txs.size)
        assertEquals(day1, txs[0].dateMillis)
        assertEquals(200.0, txs[0].balanceAfter, 0.001)
        assertEquals(day2, txs[1].dateMillis)
        assertEquals(50.0, txs[1].balanceAfter, 0.001)
        assertEquals(day3, txs[2].dateMillis)
        assertEquals(550.0, txs[2].balanceAfter, 0.001)

        // Rapid invoice creation produces unique document numbers
        val items = listOf(InvoiceLineItem(name = "Item A", quantity = 1.0, unitPrice = 100.0))
        val invId1 = repo.createInvoice(custId, "Nadia Mansoor", items, 0.0, 0.0, 0.0, "SAR", null, "").getOrThrow()
        val invId2 = repo.createInvoice(custId, "Nadia Mansoor", items, 0.0, 0.0, 0.0, "SAR", null, "").getOrThrow()
        val inv1 = repo.getInvoiceById(invId1)!!
        val inv2 = repo.getInvoiceById(invId2)!!
        assertNotEquals(inv1.invoiceNumber, inv2.invoiceNumber)

        // Rapid voucher creation produces unique voucher numbers
        val vId1 = repo.createVoucher("RECEIPT", "Nadia Mansoor", custId, null, 25.0, "SAR", "CASH", "R1", "").getOrThrow()
        val vId2 = repo.createVoucher("RECEIPT", "Nadia Mansoor", custId, null, 25.0, "SAR", "CASH", "R2", "").getOrThrow()
        val vouchers = db.operationsDao().getAllVouchersOnce().associateBy { it.id }
        assertNotEquals(vouchers[vId1]!!.voucherNumber, vouchers[vId2]!!.voucherNumber)
    }
}
