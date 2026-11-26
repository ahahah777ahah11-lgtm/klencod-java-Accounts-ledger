package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.importexport.DataImportService
import com.example.importexport.DatabaseSchemaValidator
import com.example.importexport.DocumentImportExtractor
import com.example.importexport.ImportEngine
import com.example.importexport.SqliteImporter
import com.example.importexport.TabularCodec
import com.example.importexport.ValidationSeverity
import com.example.models.DuplicateAction
import com.example.ocr.OcrDocumentKind
import com.example.ocr.PaperInvoiceOcrModule
import com.example.repositories.LedgerRepository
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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OcrAndValidationRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var sqliteImporter: SqliteImporter
    private lateinit var tabularCodec: TabularCodec
    private lateinit var documentExtractor: DocumentImportExtractor
    private lateinit var ocrModule: PaperInvoiceOcrModule
    private lateinit var schemaValidator: DatabaseSchemaValidator
    private lateinit var importEngine: ImportEngine
    private lateinit var dataImportService: DataImportService

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
        sqliteImporter = SqliteImporter(context)
        tabularCodec = TabularCodec(context)
        documentExtractor = DocumentImportExtractor(context)
        ocrModule = PaperInvoiceOcrModule(context, documentExtractor)
        schemaValidator = DatabaseSchemaValidator(db)
        importEngine = ImportEngine(db, repo)
        dataImportService = DataImportService(
            db = db,
            repository = repo,
            sqliteImporter = sqliteImporter,
            tabularCodec = tabularCodec,
            documentExtractor = documentExtractor,
            ocrModule = ocrModule,
            schemaValidator = schemaValidator,
            importEngine = importEngine
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `ocr module parses structured paper invoice with line items and saves invoice plus debt into Room`(): Unit = runBlocking {
        val rawPaperInvoice = """
            INVOICE No: INV-2026-441
            Date: 2026-03-14
            Due Date: 2026-04-14
            Customer: Khalid Al-Mansour
            Phone: 0551239876
            Printer Toner   2   150.00   300.00
            A4 Paper Box    4   25.00    100.00
            Subtotal: 400.00
            Discount: 20.00
            Tax: 57.00
            Total Due: 437.00
            Paid: 137.00
        """.trimIndent()

        val ocr = ocrModule.structureRecognizedText(rawPaperInvoice, "paper_inv.jpg")
        assertEquals(OcrDocumentKind.INVOICE, ocr.documentKind)
        assertEquals("Khalid Al-Mansour", ocr.invoice.partyName)
        assertEquals("0551239876", ocr.invoice.phone)
        assertEquals("INV-2026-441", ocr.invoice.invoiceNumber)
        assertEquals(2, ocr.invoice.items.size)
        assertEquals(437.0, ocr.invoice.totalAmount, 0.01)
        assertEquals(137.0, ocr.invoice.paidAmount, 0.01)

        val saveRes = dataImportService.saveOcrInvoiceToRoom(ocr.invoice, existingCustomerId = null, currencyCode = "SAR")
        assertTrue(saveRes.isSuccess)

        val customers = db.customerDao().getAllCustomersOnce()
        val invoices = db.operationsDao().getAllInvoicesOnce()
        assertEquals(1, customers.size)
        assertEquals("Khalid Al-Mansour", customers.first().fullName)
        assertEquals(1, invoices.size)
        assertEquals(437.0, invoices.first().totalAmount, 0.01)
        assertEquals(137.0, invoices.first().paidAmount, 0.01)

        val summary = repo.getFreshCustomerSummary(customers.first().id)!!
        assertEquals(300.0, summary.currentBalance, 0.01)
    }

    @Test
    fun `ocr module extracts merchant header, receipt date with timestamp, and grand total while ignoring item count and TRN`(): Unit = runBlocking {
        val rawPosReceipt = """
            AL-NOOR SUPERMARKET
            TRN: 300112233400003
            Tax Invoice
            Receipt #: POS-8841
            Date: 26 Nov 2026 14:22
            Milk 2L   2   12.00   24.00
            Olive Oil   1   105.13   105.13
            Total Items: 3
            Subtotal: 129.13
            VAT 15%: 19.37
            Grand Total: SAR 148.50
            Cash: 150.00
            Change: 1.50
        """.trimIndent()

        val ocr = ocrModule.structureRecognizedText(rawPosReceipt, "pos_receipt.jpg")
        assertEquals("AL-NOOR SUPERMARKET", ocr.invoice.merchantName)
        assertEquals("POS-8841", ocr.invoice.invoiceNumber)
        assertEquals(148.50, ocr.invoice.totalAmount, 0.01)
        assertEquals(19.37, ocr.invoice.tax, 0.01)
        assertEquals(150.00, ocr.invoice.paidAmount, 0.01)
        assertTrue("Expected dateMillis to be parsed from '26 Nov 2026 14:22'", ocr.invoice.dateMillis != null)

        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ocr.invoice.dateMillis!! }
        assertEquals(2026, cal.get(java.util.Calendar.YEAR))
        assertEquals(java.util.Calendar.NOVEMBER, cal.get(java.util.Calendar.MONTH))
        assertEquals(26, cal.get(java.util.Calendar.DAY_OF_MONTH))

        val saveRes = dataImportService.saveOcrInvoiceToRoom(ocr.invoice, existingCustomerId = null, currencyCode = "SAR")
        assertTrue(saveRes.isSuccess)
        val savedInv = db.operationsDao().getAllInvoicesOnce().first()
        assertEquals("AL-NOOR SUPERMARKET", savedInv.customerName)
        assertEquals(ocr.invoice.dateMillis!!, savedInv.dateMillis)
        assertEquals(148.50, savedInv.totalAmount, 0.01)
    }

    @Test
    fun `ocr module extracts bilingual Arabic receipt merchant, date, and final total`(): Unit = runBlocking {
        val rawArabicReceipt = """
            فاتورة ضريبية مبسطة
            المتجر: صيدلية الشفاء الحديثة
            الرقم الضريبي: 310044556600003
            التاريخ: 2026/11/20
            عدد الأصناف: 4
            المجموع الفرعي: 240.00
            ضريبة القيمة المضافة: 35.00
            الإجمالي النهائي: 275.00 ر.س
        """.trimIndent()

        val ocr = ocrModule.structureRecognizedText(rawArabicReceipt, "ar_receipt.jpg")
        assertEquals("صيدلية الشفاء الحديثة", ocr.invoice.merchantName)
        assertEquals(275.0, ocr.invoice.totalAmount, 0.01)
        assertEquals(35.0, ocr.invoice.tax, 0.01)
        assertTrue("Expected Arabic receipt dateMillis to be parsed", ocr.invoice.dateMillis != null)

        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ocr.invoice.dateMillis!! }
        assertEquals(2026, cal.get(java.util.Calendar.YEAR))
        assertEquals(java.util.Calendar.NOVEMBER, cal.get(java.util.Calendar.MONTH))
        assertEquals(20, cal.get(java.util.Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `ocr module parses multi-row ledger table and merges safely into Room`(): Unit = runBlocking {
        val rawLedgerSheet = """
            customer_name | phone | amount | transaction_type
            Nasser Omar | 0509988776 | 500.0 | DEBT
            Salma Adel | 0561122334 | 200.0 | PAYMENT
        """.trimIndent()

        val ocr = ocrModule.structureRecognizedText(rawLedgerSheet, "ledger_page.jpg")
        assertEquals(OcrDocumentKind.LEDGER_TABLE, ocr.documentKind)
        assertEquals(2, ocr.ledgerRows.size)

        val preview = dataImportService.buildPreviewFromOcr(ocr)
        val (validation, report) = dataImportService.validateAndMergeWithRoom(
            preview = preview,
            defaultCurrencyCode = "SAR",
            defaultDuplicateAction = DuplicateAction.IMPORT_NEW
        )

        assertTrue(validation.isSafeToMerge)
        assertTrue(report.success)
        assertEquals(2, report.importedCustomers)
        assertEquals(2, report.importedTransactions)
        assertEquals(2, db.customerDao().getAllCustomersOnce().size)
    }

    @Test
    fun `schema validator blocks corrupted sqlite, unmapped schema, and negative amounts without corrupting Room`(): Unit = runBlocking {
        // Seed baseline customer to prove failed/blocked imports do not touch Room
        val baseId = repo.addCustomer(
            com.example.models.CustomerEntity(fullName = "Baseline Client", phone = "0500001111"),
            openingBalance = 100.0,
            currencyCode = "SAR"
        ).getOrThrow()
        val txCountBefore = db.accountingDao().getAllTransactionsOnce().size

        // 1. Corrupt non-SQLite file must fail signature verification
        val bogusFile = File(context.cacheDir, "corrupt.db").apply {
            writeText("NOT_A_VALID_SQLITE_BINARY_FILE_PAYLOAD_CORRUPTED_DATA")
        }
        val fileChecks = schemaValidator.validateExternalSqliteFile(bogusFile)
        assertTrue(fileChecks.any { !it.passed && it.severity == ValidationSeverity.CRITICAL_ERROR })

        // 2. External SQLite with orphaned foreign key triggers FK check warning
        val fkBrokenFile = File(context.cacheDir, "fk_broken.sqlite").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(fkBrokenFile, null).use { s ->
            s.execSQL("PRAGMA foreign_keys = OFF")
            s.execSQL("CREATE TABLE customers (id INTEGER PRIMARY KEY, name TEXT)")
            s.execSQL("CREATE TABLE debts (id INTEGER PRIMARY KEY, customer_id INTEGER, amount REAL, FOREIGN KEY(customer_id) REFERENCES customers(id))")
            s.execSQL("INSERT INTO customers VALUES (1, 'Tariq')")
            s.execSQL("INSERT INTO debts VALUES (1, 999, 250.0)") // Orphaned FK
        }
        val fkChecks = schemaValidator.validateExternalSqliteFile(fkBrokenFile)
        assertTrue(fkChecks.any { it.checkName.contains("Foreign Key") && !it.passed })

        // 3. Preview with negative amount & missing name mapping must be blocked before Room merge
        val badPreview = importEngine.buildPreview(
            fileName = "malformed.csv",
            fileType = "CSV",
            availableTables = emptyList(),
            selectedTable = "",
            columns = listOf("title", "amount"),
            rawRows = listOf(mapOf("title" to "Row1", "amount" to "-450")),
            columnMapping = mapOf("amount" to "amount")
        )
        val (validation, report) = dataImportService.validateAndMergeWithRoom(
            preview = badPreview,
            defaultCurrencyCode = "SAR"
        )
        assertFalse(validation.isSafeToMerge)
        assertTrue(validation.blockingReasons.isNotEmpty())
        assertFalse(report.success)

        // Room database remains completely intact & blocked attempt logged
        assertEquals(1, db.customerDao().getAllCustomersOnce().size)
        assertEquals(baseId, db.customerDao().getAllCustomersOnce().first().id)
        assertEquals(txCountBefore, db.accountingDao().getAllTransactionsOnce().size)
        assertTrue(db.systemDao().observeImportHistory().first().any { it.status == "BLOCKED_VALIDATION" })
    }

    @Test
    fun `data import service validates schema and merges SQLite, CSV, and XLSX into Room cleanly`(): Unit = runBlocking {
        // 1. Valid SQLite merge via DataImportService
        val extDbFile = File(context.cacheDir, "valid_ext.sqlite3").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(extDbFile, null).use { s ->
            s.execSQL("CREATE TABLE clients (id INTEGER PRIMARY KEY, full_name TEXT, phone TEXT, balance REAL)")
            s.execSQL("INSERT INTO clients VALUES (1, 'Faisal Qasim', '0552223344', 650.0)")
        }
        val (insp, sqlitePreview) = dataImportService.inspectAndBuildSqlitePreview(Uri.fromFile(extDbFile), "valid_ext.sqlite3").getOrThrow()
        val (sqliteVal, sqliteRep) = dataImportService.validateAndMergeWithRoom(sqlitePreview, "SAR", DuplicateAction.UPDATE_EXISTING, insp)
        assertTrue(sqliteVal.summary, sqliteVal.isSafeToMerge)
        assertTrue(sqliteVal.checks.any { it.checkName == "Target Room Schema Compatibility" && it.passed })
        assertTrue(sqliteRep.success)
        assertEquals(1, sqliteRep.importedCustomers)

        // 2. Valid CSV merge via DataImportService
        val csvFile = File(context.cacheDir, "valid_customers.csv").apply {
            writeText("customer_name,phone,amount,transaction_type\nReem Saleh,0507778899,180,DEBT\n")
        }
        val (_, csvPreview) = dataImportService.inspectTabularUri(Uri.fromFile(csvFile), "valid_customers.csv").getOrThrow()
        val (csvVal, csvRep) = dataImportService.validateAndMergeWithRoom(csvPreview, "SAR", DuplicateAction.UPDATE_EXISTING)
        assertTrue(csvVal.isSafeToMerge)
        assertTrue(csvRep.success)

        // 3. Valid XLSX merge via DataImportService
        val xlsxBytes = buildMinimalXlsx(
            sheetName = "Ledger",
            rows = listOf(
                listOf("customer_name", "phone", "amount", "transaction_type"),
                listOf("Omar Ziad", "0534445566", "320", "DEBT")
            )
        )
        val xlsxFile = File(context.cacheDir, "valid_ledger.xlsx").apply { writeBytes(xlsxBytes) }
        val (_, xlsxPreview) = dataImportService.inspectTabularUri(Uri.fromFile(xlsxFile), "valid_ledger.xlsx").getOrThrow()
        val (xlsxVal, xlsxRep) = dataImportService.validateAndMergeWithRoom(xlsxPreview, "SAR", DuplicateAction.UPDATE_EXISTING)
        assertTrue(xlsxVal.isSafeToMerge)
        assertTrue(xlsxRep.success)

        assertEquals(3, db.customerDao().getAllCustomersOnce().size)
    }

    private fun buildMinimalXlsx(sheetName: String, rows: List<List<String>>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("[Content_Types].xml"))
            zos.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
                </Types>""".trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("_rels/.rels"))
            zos.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
                </Relationships>""".trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/workbook.xml"))
            zos.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheets><sheet name="$sheetName" sheetId="1" r:id="rId1"/></sheets>
                </workbook>""".trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
            zos.write(
                """<?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
                </Relationships>""".trimIndent().toByteArray()
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val sb = StringBuilder(
                """<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>"""
            )
            rows.forEachIndexed { rIdx, cols ->
                sb.append("<row r=\"${rIdx + 1}\">")
                cols.forEachIndexed { cIdx, v ->
                    val ref = "${('A' + cIdx)}${rIdx + 1}"
                    val num = v.toDoubleOrNull()
                    if (num != null) {
                        sb.append("<c r=\"$ref\"><v>$v</v></c>")
                    } else {
                        val esc = v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                        sb.append("<c r=\"$ref\" t=\"inlineStr\"><is><t>$esc</t></is></c>")
                    }
                }
                sb.append("</row>")
            }
            sb.append("</sheetData></worksheet>")
            zos.write(sb.toString().toByteArray())
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
