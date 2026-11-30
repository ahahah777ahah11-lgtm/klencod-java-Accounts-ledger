package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiRowCorrection
import com.example.database.AppDatabase
import com.example.importexport.DocumentImportExtractor
import com.example.importexport.ImportEngine
import com.example.importexport.ImportFieldKeys
import com.example.importexport.SqliteImporter
import com.example.importexport.TabularCodec
import com.example.models.CustomerEntity
import com.example.models.DuplicateAction
import com.example.models.SqliteTableRole
import com.example.repositories.LedgerRepository
import com.example.utils.Formatters
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImportAndAiRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var importEngine: ImportEngine
    private lateinit var sqliteImporter: SqliteImporter
    private lateinit var tabularCodec: TabularCodec
    private lateinit var documentExtractor: DocumentImportExtractor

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
        documentExtractor = DocumentImportExtractor(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `sqlite read-only inspection checks integrity, classifies tables, reads samples, and builds relational rows`(): Unit = runBlocking {
        val extFile = File(context.cacheDir, "accounting_source.sqlite3").apply { delete() }
        val extDb = SQLiteDatabase.openOrCreateDatabase(extFile, null)
        extDb.execSQL("PRAGMA user_version = 4")
        extDb.execSQL("CREATE TABLE customers (id INTEGER PRIMARY KEY, full_name TEXT NOT NULL, phone TEXT, notes TEXT)")
        extDb.execSQL("CREATE TABLE debts (id INTEGER PRIMARY KEY, customer_id INTEGER, amount REAL, date TEXT, description TEXT, FOREIGN KEY(customer_id) REFERENCES customers(id))")
        extDb.execSQL("CREATE TABLE payments (id INTEGER PRIMARY KEY, customer_id INTEGER, amount REAL, date TEXT, notes TEXT, FOREIGN KEY(customer_id) REFERENCES customers(id))")
        extDb.execSQL("CREATE TABLE invoices (id INTEGER PRIMARY KEY, total REAL)")
        extDb.execSQL("CREATE TABLE transfers (id INTEGER PRIMARY KEY, amount REAL)")
        extDb.execSQL("CREATE TABLE audit_misc (id INTEGER PRIMARY KEY, event_label TEXT)")

        extDb.execSQL("INSERT INTO customers VALUES (10, 'طارق النجار', '0501112233', 'VIP')")
        extDb.execSQL("INSERT INTO customers VALUES (20, 'ليلى سمير', '0554443322', '')")
        extDb.execSQL("INSERT INTO debts VALUES (1, 10, 900.0, '2025-10-01', 'بضاعة جملة')")
        extDb.execSQL("INSERT INTO payments VALUES (1, 10, 350.0, '2025-10-05', 'دفعة نقدية')")
        extDb.close()

        val insp = sqliteImporter.inspectDatabaseFile(extFile, "accounting_source.sqlite3").getOrThrow()
        assertTrue(insp.integrityOk)
        assertEquals(4, insp.schemaVersion)
        assertEquals("customers", insp.recommendedPrimaryTable)

        val roleMap = insp.tableProfiles.associateBy { it.name }
        assertEquals(SqliteTableRole.CUSTOMERS, roleMap.getValue("customers").role)
        assertEquals(SqliteTableRole.DEBTS, roleMap.getValue("debts").role)
        assertEquals(SqliteTableRole.PAYMENTS, roleMap.getValue("payments").role)
        assertEquals(SqliteTableRole.INVOICES, roleMap.getValue("invoices").role)
        assertEquals(SqliteTableRole.TRANSFERS, roleMap.getValue("transfers").role)
        assertEquals(SqliteTableRole.OTHER, roleMap.getValue("audit_misc").role)

        assertTrue(roleMap.getValue("customers").sampleRows.isNotEmpty())
        assertTrue(roleMap.getValue("debts").foreignKeys.any { it.targetTable == "customers" })

        val (cols, combinedRows) = sqliteImporter.buildRelationalCombinedRows(insp).getOrThrow()
        val mapping = importEngine.autoMapColumns(cols)
        val preview = importEngine.buildPreview(
            fileName = insp.fileName,
            fileType = "SQLITE",
            availableTables = insp.tables,
            selectedTable = "RELATIONAL_ALL",
            columns = cols,
            rawRows = combinedRows,
            columnMapping = mapping
        )
        val report = importEngine.executeImport(preview, "SAR", DuplicateAction.UPDATE_EXISTING)
        assertTrue(report.success)
        assertEquals(2, report.importedCustomers)
        assertEquals(2, report.importedTransactions)

        val tariq = db.customerDao().getAllCustomersOnce().first { it.fullName == "طارق النجار" }
        assertEquals(550.0, repo.computeCurrentBalanceInternal(tariq.id), 0.01)
        extFile.delete()
    }

    @Test
    fun `json multi-section and array import parses and maps cleanly`(): Unit = runBlocking {
        val jsonPayload = """
            {
              "customers": [
                {"customer_name": "سامي الحربي", "phone": "0509988776", "opening_balance": "750 SAR"},
                {"customer_name": "نورة العتيبي", "phone": "0551231234", "opening_balance": "0"}
              ],
              "payments": [
                {"customer_name": "سامي الحربي", "phone": "0509988776", "amount": "250", "transaction_type": "PAYMENT", "date": "2025-11-10"}
              ]
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val parsedCustomers = tabularCodec.parseJson(jsonPayload, "ledger.json").getOrThrow()
        assertEquals("JSON", parsedCustomers.fileType)
        assertEquals(listOf("customers", "payments"), parsedCustomers.availableSections)
        assertEquals("customers", parsedCustomers.selectedSection)
        assertEquals(2, parsedCustomers.rows.size)

        val parsedPayments = tabularCodec.parseJson(jsonPayload, "ledger.json", selectedSection = "payments").getOrThrow()
        assertEquals("payments", parsedPayments.selectedSection)
        assertEquals(1, parsedPayments.rows.size)
        assertEquals("250", parsedPayments.rows.first()["amount"])
    }

    @Test
    fun `xlsx natural sorting places sheet2 before sheet10`() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun add(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            val emptySheet = """<?xml version="1.0"?><worksheet><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Name</t></is></c></row><row r="2"><c r="A2" t="inlineStr"><is><t>Alpha</t></is></c></row></sheetData></worksheet>"""
            add("xl/worksheets/sheet10.xml", emptySheet)
            add("xl/worksheets/sheet2.xml", emptySheet)
            add("xl/worksheets/sheet1.xml", emptySheet)
        }
        val parsed = tabularCodec.parseXlsx(baos.toByteArray(), "multi.xlsx").getOrThrow()
        assertEquals(
            listOf("xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml", "xl/worksheets/sheet10.xml"),
            parsed.availableSections
        )
    }

    @Test
    fun `formatters handle currencies, negatives, arabic digits, iso timestamps, and excel dates`() {
        assertEquals(1250.5, Formatters.parseAmount("١٬٢٥٠٫٥٠ ر.س")!!, 0.001)
        assertEquals(500.0, Formatters.parseAmount("500 SAR")!!, 0.001)
        assertEquals(-420.0, Formatters.parseAmount("(420)")!!, 0.001)
        assertEquals(-125.5, Formatters.parseAmount("125,50-")!!, 0.001)

        assertNotNull(Formatters.parseFlexibleDate("2025-11-24T10:15:30Z"))
        assertNotNull(Formatters.parseFlexibleDate("45620"))
    }

    @Test
    fun `pdfbox extraction parses real pdf text and tabular fallback builds rows`(): Unit = runBlocking {
        PDFBoxResourceLoader.init(context)
        val pdfFile = File(context.cacheDir, "sample_ledger.pdf").apply { delete() }
        PDDocument().use { doc ->
            val page = PDPage()
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(50f, 700f)
                cs.showText("customer_name | phone | amount | transaction_type")
                cs.newLineAtOffset(0f, -20f)
                cs.showText("Omar Ali | 0507778899 | 450.00 | DEBT")
                cs.newLineAtOffset(0f, -20f)
                cs.showText("Huda Salem | 0556667788 | 200.00 | PAYMENT")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val extracted = documentExtractor.extractPdfUri(Uri.fromFile(pdfFile), "sample_ledger.pdf").getOrThrow()
        assertEquals("PDF", extracted.fileType)
        assertTrue(extracted.rawText.contains("Omar Ali"))
        assertEquals(2, extracted.rows.size)
        assertEquals("0507778899", extracted.rows[0]["phone"])
        assertEquals("450.00", extracted.rows[0]["amount"])
        pdfFile.delete()
    }

    @Test
    fun `import engine local cleanup, ai corrections merge, and existing customer transaction append work cleanly`(): Unit = runBlocking {
        // Existing customer in DB
        val existingId = repo.addCustomer(
            CustomerEntity(fullName = "فيصل الدوسري", phone = "0508889991"),
            openingBalance = 1000.0
        ).getOrThrow()

        val cols = listOf("customer_name", "phone", "amount", "transaction_type", "date")
        val rows = listOf(
            // Merged name + phone cell
            mapOf("customer_name" to "عادل حسن 0501122334", "phone" to "", "amount" to "300 SAR", "transaction_type" to "DEBT", "date" to "2025-11-01"),
            // Invalid row with missing name to be rescued by AI correction
            mapOf("customer_name" to "", "phone" to "0552233445", "amount" to "450", "transaction_type" to "PAYMENT", "date" to "2025-11-02"),
            // Transaction for existing customer should append rather than skip!
            mapOf("customer_name" to "فيصل الدوسري", "phone" to "0508889991", "amount" to "250", "transaction_type" to "PAYMENT", "date" to "2025-11-05")
        )
        val mapping = importEngine.autoMapColumns(cols)
        assertEquals("customer_name", mapping[ImportFieldKeys.CUSTOMER_NAME])

        val initialPreview = importEngine.buildPreview("mixed.csv", "CSV", emptyList(), "", cols, rows, mapping)
        assertEquals(2, initialPreview.validCount)
        assertEquals(1, initialPreview.invalidCount)
        assertTrue(initialPreview.parsedRows[2].isTransactionOnlyForExisting)
        assertFalse(initialPreview.parsedRows[2].chosenAction == DuplicateAction.SKIP)

        val locallyFixed = importEngine.applyLocalErrorCleanup(initialPreview)
        assertEquals("عادل حسن", locallyFixed.parsedRows[0].customerName)
        assertEquals("0501122334", locallyFixed.parsedRows[0].phone)
        assertTrue(locallyFixed.parsedRows[0].aiFixed)

        val aiFixed = importEngine.applyAiCorrections(
            locallyFixed,
            listOf(
                AiRowCorrection(
                    rowIndex = 2,
                    customerName = "ماجد القحطاني",
                    phone = "0552233445",
                    amount = 450.0,
                    transactionType = "DEBT",
                    dateIso = "2025-11-02",
                    fixNote = "Restored customer name"
                )
            )
        )
        assertEquals(3, aiFixed.validCount)
        assertEquals(0, aiFixed.invalidCount)
        assertEquals(2, aiFixed.aiCorrectedCount)

        val report = importEngine.executeImport(aiFixed, "SAR", defaultDuplicateAction = null)
        assertTrue(report.success)
        assertEquals(2, report.importedCustomers) // عادل + ماجد
        assertEquals(3, report.importedTransactions)
        assertEquals(750.0, repo.computeCurrentBalanceInternal(existingId), 0.01) // 1000 - 250 payment
    }

    @Test
    fun `currency preservation, reference id guard, nested json discovery, and pdf manual review gate work end-to-end`(): Unit = runBlocking {
        // 1. Nested JSON object wrapping arrays
        val nestedJson = """
            {
              "meta": {"version": 2},
              "payload": {
                "ledger": {
                  "entries": [
                    {"customer_name": "Yusuf Trade", "phone": "0507771122", "amount": "200", "currency": "USD", "transaction_type": "DEBT", "reference_number": "INV-9001"},
                    {"customer_name": "Bad Amount Row", "phone": "0507771133", "amount": "#10055", "currency": "YER", "transaction_type": "DEBT"}
                  ]
                }
              }
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val parsed = tabularCodec.parseJson(nestedJson, "nested_accounts.json").getOrThrow()
        assertEquals(2, parsed.rows.size)
        val map = importEngine.autoMapColumns(parsed.columns)
        val jsonPreview = importEngine.buildPreview(
            fileName = parsed.fileName,
            fileType = parsed.fileType,
            availableTables = parsed.availableSections,
            selectedTable = parsed.selectedSection,
            columns = parsed.columns,
            rawRows = parsed.rows,
            columnMapping = map,
            sourceFileSha256 = parsed.fileSha256
        )
        assertEquals(1, jsonPreview.validCount)
        assertEquals(1, jsonPreview.invalidCount)
        assertEquals("USD", jsonPreview.parsedRows[0].currencyCode)
        assertTrue(jsonPreview.parsedRows[1].validationError.contains("Reference ID", ignoreCase = true))

        val rep = importEngine.executeImport(jsonPreview, "SAR", DuplicateAction.SKIP)
        assertTrue(rep.success)
        val yusufTx = repo.allTransactionsFlow.let {
            db.accountingDao().getAllTransactionsOnce()
        }.firstOrNull { it.referenceNumber == "INV-9001" }
        assertNotNull(yusufTx)
        assertEquals("USD", yusufTx?.currencyCode)

        // 2. PDF manual review flagging & inline row edit
        val pdfPreview = importEngine.buildPreview(
            fileName = "scan.pdf",
            fileType = "PDF",
            availableTables = emptyList(),
            selectedTable = "PDF_TEXT",
            columns = listOf("customer_name", "phone", "amount"),
            rawRows = listOf(mapOf("customer_name" to "PDF Client", "phone" to "0551122334", "amount" to "320")),
            columnMapping = mapOf(
                ImportFieldKeys.CUSTOMER_NAME to "customer_name",
                ImportFieldKeys.PHONE to "phone",
                ImportFieldKeys.AMOUNT to "amount"
            )
        )
        assertEquals(1, pdfPreview.manualReviewCount)
        assertTrue(pdfPreview.parsedRows.first().requiresManualReview)
        val validator = com.example.importexport.DatabaseSchemaValidator(db)
        val blocked = validator.validateBeforeMerge(pdfPreview, allowUneditedPdfReview = false)
        assertFalse(blocked.isSafeToMerge)

        val edited = importEngine.updatePreviewRow(
            pdfPreview,
            pdfPreview.parsedRows.first().copy(amount = 350.0, currencyCode = "YER")
        )
        assertEquals(0, edited.manualReviewCount)
        assertTrue(validator.validateBeforeMerge(edited, allowUneditedPdfReview = false).isSafeToMerge)
    }
}
