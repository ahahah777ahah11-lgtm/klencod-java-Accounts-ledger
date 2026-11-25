package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.database.AppDatabase
import com.example.importexport.ImportEngine
import com.example.importexport.SqliteImporter
import com.example.importexport.TabularCodec
import com.example.models.CustomerEntity
import com.example.models.CustomerStatus
import com.example.models.DuplicateAction
import com.example.models.PaymentMethod
import com.example.models.SettingsEntity
import com.example.models.TransferCompany
import com.example.models.TransferEntity
import com.example.models.TransferStatus
import com.example.repositories.LedgerRepository
import com.example.sms.SmsTemplateEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmartLedgerRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var importEngine: ImportEngine
    private lateinit var sqliteImporter: SqliteImporter
    private lateinit var tabularCodec: TabularCodec
    private lateinit var backupManager: BackupManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
        importEngine = ImportEngine(db, repo)
        sqliteImporter = SqliteImporter(context)
        tabularCodec = TabularCodec(context)
        backupManager = BackupManager(context, db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `customer CRUD, duplicate detection, and archiving preserve records`() : Unit = runBlocking {
        val id = repo.addCustomer(
            CustomerEntity(fullName = "أحمد محمد", phone = "0501234567", companyName = "شركة الأفق"),
            openingBalance = 0.0
        ).getOrThrow()

        val similar = repo.findSimilarCustomers("أحمد", "0501234567")
        assertEquals(1, similar.size)

        repo.updateCustomer(db.customerDao().getCustomerById(id)!!.copy(address = "الرياض"))
        assertEquals("الرياض", db.customerDao().getCustomerById(id)?.address)

        repo.recordDebt(id, 500.0, System.currentTimeMillis(), null, "فاتورة 1", "", "SAR", null).getOrThrow()
        repo.setCustomerArchived(id, true)
        assertEquals(CustomerStatus.ARCHIVED.name, db.customerDao().getCustomerById(id)?.status)
        // Financial transaction is preserved after archiving
        assertEquals(1, db.accountingDao().getTransactionsForCustomerOnce(id).size)
    }

    @Test
    fun `accounting formula and overpayment protection work accurately`() : Unit = runBlocking {
        val cid = repo.addCustomer(CustomerEntity(fullName = "سالم علي", phone = "777123456")).getOrThrow()
        val t0 = System.currentTimeMillis() - 120_000L

        // Debt 1000 -> Balance 1000
        repo.recordDebt(cid, 1000.0, t0, null, "بضاعة", "", "SAR", null).getOrThrow()
        // Payment 300 -> Balance 700
        repo.recordPayment(cid, 300.0, t0 + 1000L, PaymentMethod.CASH.name, "REC-1", "", "SAR", null).getOrThrow()
        assertEquals(700.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Overpayment 800 rejected when allowCreditBalances = false
        val overpayResult = repo.recordPayment(cid, 800.0, t0 + 2000L, PaymentMethod.CASH.name, "REC-2", "", "SAR", null)
        assertTrue(overpayResult.isFailure)

        // Additional Payment 700 -> Final Balance 0
        repo.recordPayment(cid, 700.0, t0 + 3000L, PaymentMethod.CASH.name, "REC-3", "", "SAR", null).getOrThrow()
        assertEquals(0.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        val txs = db.accountingDao().getTransactionsForCustomerOnce(cid)
        assertEquals(3, txs.size)
        assertEquals(1000.0, txs[0].balanceAfter, 0.01)
        assertEquals(700.0, txs[1].balanceAfter, 0.01)
        assertEquals(0.0, txs[2].balanceAfter, 0.01)
    }

    @Test
    fun `overdue status requires past due date and respects grace period`() : Unit = runBlocking {
        val now = System.currentTimeMillis()
        val cNoDue = repo.addCustomer(CustomerEntity(fullName = "بدون موعد", phone = "771000111"), openingBalance = 500.0).getOrThrow()
        val cPastDue = repo.addCustomer(
            CustomerEntity(fullName = "متأخر", phone = "771000222", dueDateMillis = now - TimeUnit.DAYS.toMillis(5)),
            openingBalance = 500.0
        ).getOrThrow()

        val summaries = repo.customerSummariesFlow.first()
        val s1 = summaries.first { it.customer.id == cNoDue }
        val s2 = summaries.first { it.customer.id == cPastDue }
        assertFalse(s1.isOverdue)
        assertTrue(s2.isOverdue)
        assertTrue(s2.overdueDays >= 5)
    }

    @Test
    fun `transfers prevent duplicates and require confirmation before becoming payments`() : Unit = runBlocking {
        val cid = repo.addCustomer(CustomerEntity(fullName = "خالد", phone = "770112233"), openingBalance = 1200.0).getOrThrow()
        val tId = repo.addTransfer(
            TransferEntity(
                company = TransferCompany.AL_NAJM.name,
                referenceNumber = "NJ-9001",
                senderName = "خالد",
                beneficiaryName = "المتجر",
                amount = 400.0
            )
        ).getOrThrow()

        // Duplicate blocked
        val dupRes = repo.addTransfer(
            TransferEntity(
                company = TransferCompany.AL_NAJM.name,
                referenceNumber = "NJ-9001",
                senderName = "خالد",
                beneficiaryName = "المتجر",
                amount = 400.0
            )
        )
        assertTrue(dupRes.isFailure)

        // Balance unchanged while transfer is PENDING
        assertEquals(1200.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Confirm converts to payment
        val transfer = db.operationsDao().getAllTransfersOnce().first { it.id == tId }
        assertEquals(TransferStatus.PENDING.name, transfer.status)
        repo.confirmTransferAsPayment(transfer, cid, null).getOrThrow()
        assertEquals(800.0, repo.computeCurrentBalanceInternal(cid), 0.01)
    }

    @Test
    fun `sms template engine substitutes variables and excludes invalid, archived, and opted-out customers`() : Unit = runBlocking {
        val validId = repo.addCustomer(CustomerEntity(fullName = "فهد", phone = "0559988776"), openingBalance = 250.0).getOrThrow()
        val invalidPhoneId = db.customerDao().insertCustomer(CustomerEntity(fullName = "رقم ناقص", phone = "123"))
        val optedOutId = repo.addCustomer(CustomerEntity(fullName = "ملغي اشتراك", phone = "0551112223", isOptedOutSms = true)).getOrThrow()
        val archivedId = repo.addCustomer(CustomerEntity(fullName = "مؤرشف", phone = "0554445556", status = CustomerStatus.ARCHIVED.name)).getOrThrow()

        val summaries = repo.customerSummariesFlow.first()
        val settings = SettingsEntity(storeName = "متجر النور", contactPhone = "0500000000")
        val tpl = "مرحبًا {اسم_العميل}، نود تذكيرك بأن رصيدك المستحق هو {الرصيد}. يرجى التواصل معنا لتسوية الحساب. شكرًا لك."

        val validations = SmsTemplateEngine.validateRecipients(summaries, tpl, settings, "ر.س")
        assertTrue(validations.first { it.customer.customer.id == validId }.isEligible)
        assertTrue(validations.first { it.customer.customer.id == validId }.renderedMessage.contains("فهد"))
        assertTrue(validations.first { it.customer.customer.id == validId }.renderedMessage.contains("250"))
        assertFalse(validations.first { it.customer.customer.id == invalidPhoneId }.isEligible)
        assertFalse(validations.first { it.customer.customer.id == optedOutId }.isEligible)
        assertFalse(validations.first { it.customer.customer.id == archivedId }.isEligible)
    }

    @Test
    fun `arabic csv, xlsx roundtrip, and external sqlite database import work without data loss`() : Unit = runBlocking {
        // 1. Arabic CSV (Windows-1256 + quotes)
        val csvContent = "الاسم,الهاتف,الرصيد الافتتاحي\n\"ياسين, التاجر\",773344556,950\n"
        val csvBytes = csvContent.toByteArray(Charset.forName("windows-1256"))
        val csvParsed = tabularCodec.parseCsv(csvBytes, "clients.csv").getOrThrow()
        val map = importEngine.autoMapColumns(csvParsed.columns)
        val preview = importEngine.buildPreview("clients.csv", "CSV", emptyList(), "", csvParsed.columns, csvParsed.rows, map)
        val report = importEngine.executeImport(preview, "SAR", DuplicateAction.SKIP)
        assertEquals(1, report.importedCustomers)
        assertEquals(1, report.importedTransactions)

        // 2. XLSX Export + Re-parse
        val xlsxOut = ByteArrayOutputStream()
        tabularCodec.writeXlsx(xlsxOut, "Sheet1", listOf("Name", "Phone", "Balance"), listOf(listOf("Nadia", "774455667", "320")))
        val xlsxParsed = tabularCodec.parseXlsx(xlsxOut.toByteArray(), "export.xlsx").getOrThrow()
        assertEquals("Nadia", xlsxParsed.rows.first()["Name"])
        assertEquals(320.0, xlsxParsed.rows.first()["Balance"]!!.toDouble(), 0.001)

        // 3. External SQLite DB with non-standard Arabic columns
        val extDbFile = File(context.cacheDir, "external_test.db").apply { delete() }
        val extDb = SQLiteDatabase.openOrCreateDatabase(extDbFile, null)
        extDb.execSQL("CREATE TABLE legacy_clients (client_name TEXT, mobile TEXT, balance REAL)")
        extDb.execSQL("INSERT INTO legacy_clients VALUES ('منصور', '775566778', 1500.0)")
        extDb.close()

        val (_, extRows) = sqliteImporter.readTable(extDbFile, "legacy_clients").getOrThrow()
        val extCols = extRows.first().keys.toList()
        val extMap = importEngine.autoMapColumns(extCols)
        val extPrev = importEngine.buildPreview("external_test.db", "SQLITE", listOf("legacy_clients"), "legacy_clients", extCols, extRows, extMap)
        val extRep = importEngine.executeImport(extPrev, "SAR", DuplicateAction.SKIP)
        assertEquals(1, extRep.importedCustomers)
        extDbFile.delete()
    }

    @Test
    fun `backup json export and restore preserve all customers and transactions`() : Unit = runBlocking {
        val cid = repo.addCustomer(CustomerEntity(fullName = "عميل النسخ", phone = "779900112")).getOrThrow()
        repo.recordDebt(cid, 600.0, System.currentTimeMillis(), null, "دين اختبار", "", "SAR", null).getOrThrow()

        val (jsonText, _) = backupManager.buildBackupJson()
        val preview = backupManager.inspectBackupFromJson(jsonText, BackupManager.DEFAULT_BACKUP_FILENAME).getOrThrow()
        assertTrue(preview.isChecksumValid)
        assertEquals(1, preview.customerCount)
        assertEquals(1, preview.transactionCount)

        // Wipe and restore
        db.accountingDao().deleteAllTransactions()
        db.accountingDao().deleteAllDebts()
        db.customerDao().deleteAll()
        assertEquals(0, db.customerDao().getAllCustomersOnce().size)

        val restoreRes = backupManager.restoreFromPreview(preview)
        assertTrue(restoreRes.success)
        assertEquals(1, db.customerDao().getAllCustomersOnce().size)
        assertEquals(600.0, repo.computeCurrentBalanceInternal(cid), 0.01)
    }
}
