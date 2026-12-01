package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.models.CustomerEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.InvoiceLineItem
import com.example.models.SettingsEntity
import com.example.reports.ArabicStatementBuilder
import com.example.reports.MerchantProfileInfo
import com.example.reports.MonthlyAnalyticsEngine
import com.example.reports.PdfBoxDocumentService
import com.example.reports.PdfTransactionRow
import com.example.reports.PdfReportGenerator
import com.example.reports.StatementExcelExporter
import com.example.repositories.LedgerRepository
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReportingAndPdfBoxRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var pdfBoxService: PdfBoxDocumentService
    private lateinit var pdfGenerator: PdfReportGenerator

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
        pdfBoxService = PdfBoxDocumentService(context)
        pdfGenerator = PdfReportGenerator(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun monthMillis(year: Int, monthZeroBased: Int, day: Int = 10): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    @Test
    fun `monthly analytics computes 6M spending trends, income patterns, MoM deltas, and category drivers from Room`(): Unit = runBlocking {
        val custId = repo.addCustomer(
            CustomerEntity(fullName = "Tariq Trading", phone = "0501234567"),
            openingBalance = 0.0,
            currencyCode = "SAR"
        ).getOrThrow()

        // Month 1: Oct 2026 -> Debt 1000, Payment 400, Expense 200 (Rent)
        val octMillis = monthMillis(2026, Calendar.OCTOBER)
        repo.recordDebt(custId, 1000.0, octMillis, null, "Oct Stock", "", "SAR", null).getOrThrow()
        repo.recordPayment(custId, 400.0, octMillis, "CASH", "PAY-1", "", "SAR", null).getOrThrow()
        repo.saveExpenseIncome(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Rent",
                amount = 200.0,
                dateMillis = octMillis,
                title = "Shop Rent"
            )
        ).getOrThrow()

        // Month 2: Nov 2026 -> Payment 500 (remaining debt is 600), Extra Income 300 (Commission), Expense 150 (Utilities)
        val novMillis = monthMillis(2026, Calendar.NOVEMBER)
        repo.recordPayment(custId, 500.0, novMillis, "CASH", "PAY-2", "", "SAR", null).getOrThrow()
        repo.saveExpenseIncome(
            ExpenseIncomeEntity(
                type = "INCOME",
                category = "Commission",
                amount = 300.0,
                dateMillis = novMillis,
                title = "Wholesale Bonus"
            )
        ).getOrThrow()
        repo.saveExpenseIncome(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Utilities",
                amount = 150.0,
                dateMillis = novMillis,
                title = "Electricity"
            )
        ).getOrThrow()

        val txs = db.accountingDao().getAllTransactionsOnce()
        val expInc = db.operationsDao().getAllExpensesIncomeOnce()
        val vouchers = db.operationsDao().getAllVouchersOnce()
        val invoices = db.operationsDao().getAllInvoicesOnce()

        val state = MonthlyAnalyticsEngine.computeReportingDashboard(
            transactions = txs,
            expensesIncome = expInc,
            vouchers = vouchers,
            invoices = invoices,
            monthsWindow = 6,
            isArabic = false,
            nowMillis = novMillis
        )

        assertEquals(6, state.monthlySeries.size)
        assertEquals(1200.0, state.totalPeriodIncome, 0.01)   // 400 + 500 + 300
        assertEquals(1350.0, state.totalPeriodSpending, 0.01) // 1000 + 200 + 150
        assertEquals(-150.0, state.netPeriodCashflow, 0.01)

        val octPoint = state.monthlySeries.first { it.yearMonthKey == "2026-10" }
        val novPoint = state.monthlySeries.first { it.yearMonthKey == "2026-11" }
        assertEquals(400.0, octPoint.incomeAmount, 0.01)
        assertEquals(1200.0, octPoint.spendingAmount, 0.01)
        assertEquals(800.0, novPoint.incomeAmount, 0.01)
        assertEquals(150.0, novPoint.spendingAmount, 0.01)

        // MoM Income growth: (800 - 400) / 400 = +100%
        assertNotNull(state.incomeMomChangePct)
        assertEquals(100.0, state.incomeMomChangePct!!, 0.1)

        assertTrue(state.categoryBreakdown.any { it.categoryName == "Rent" })
        assertTrue(state.categoryBreakdown.any { it.categoryName == "Commission" })
    }

    @Test
    fun `pdfbox service generates valid multi-page transaction PDF and readable text`(): Unit = runBlocking {
        val rows = (1..48).map { i ->
            PdfTransactionRow(
                date = "2026/11/${(i % 28 + 1).toString().padStart(2, '0')}",
                customerName = "Customer #$i",
                typeLabel = if (i % 2 == 0) "PAYMENT" else "DEBT",
                referenceNumber = "REF-${1000 + i}",
                amount = "${100 + i * 5} SAR",
                balanceAfter = "${500 + i} SAR",
                isPayment = i % 2 == 0
            )
        }

        val baos = ByteArrayOutputStream()
        pdfBoxService.exportTransactionsReportPdf(
            output = baos,
            reportTitle = "Monthly Transaction Ledger",
            storeName = "Al-Noor Commercial",
            subtitle = "48 Verified Transactions",
            summaryPairs = listOf("Total Income" to "4,800 SAR", "Total Debts" to "3,200 SAR"),
            rows = rows,
            isArabic = false
        )

        val pdfBytes = baos.toByteArray()
        assertTrue(pdfBytes.isNotEmpty())
        assertTrue(String(pdfBytes, 0, 5, Charsets.US_ASCII).startsWith("%PDF-"))

        PDDocument.load(pdfBytes).use { doc ->
            assertTrue("Expected multi-page PDF for 48 rows", doc.numberOfPages >= 2)
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("Al-Noor Commercial"))
            assertTrue(text.contains("Monthly Transaction Ledger"))
            assertTrue(text.contains("Customer #1"))
            assertTrue(text.contains("REF-1048"))
            assertTrue(text.contains("Page 2"))
        }
    }

    @Test
    fun `pdfbox generator exports Room invoice with decoded line items and totals`(): Unit = runBlocking {
        val custId = repo.addCustomer(
            CustomerEntity(fullName = "Sami Hardware", phone = "0559988776"),
            openingBalance = 0.0,
            currencyCode = "SAR"
        ).getOrThrow()

        val items = listOf(
            InvoiceLineItem(name = "Laser Scanner Pro", quantity = 2.0, unitPrice = 250.0),
            InvoiceLineItem(name = "Thermal Paper Roll", quantity = 10.0, unitPrice = 15.0)
        )
        val invId = repo.createInvoice(
            customerId = custId,
            customerName = "Sami Hardware",
            items = items,
            discount = 50.0,
            tax = 90.0,
            paidAmount = 200.0,
            currencyCode = "SAR",
            dueDateMillis = monthMillis(2026, Calendar.DECEMBER, 20),
            notes = "Net 30 Days"
        ).getOrThrow()

        val inv = db.operationsDao().getAllInvoicesOnce().first { it.id == invId }
        val baos = ByteArrayOutputStream()
        pdfGenerator.exportInvoiceDocumentPdf(
            output = baos,
            invoice = inv,
            items = items,
            customerPhone = "0559988776",
            storeName = "Smart Ledger Store",
            storePhone = "0112223344",
            currencySymbol = "SAR",
            isArabic = false
        )

        val pdfBytes = baos.toByteArray()
        PDDocument.load(pdfBytes).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains(inv.invoiceNumber))
            assertTrue(text.contains("Sami Hardware"))
            assertTrue(text.contains("Laser Scanner Pro"))
            assertTrue(text.contains("Thermal Paper Roll"))
            assertTrue(text.contains("Net 30 Days"))
            assertTrue(text.contains("690 SAR")) // 650 - 50 + 90 = 690
            assertTrue(text.contains("490 SAR")) // Balance due = 690 - 200
        }
    }

    @Test
    fun `arabic customer statement generates consistent PDF and RTL Excel with merchant logo, name, address, invoices, receipts, and balance`(): Unit = runBlocking {
        val custId = repo.addCustomer(
            CustomerEntity(fullName = "مؤسسة الأفق للتجارة", phone = "0508887766", address = "جدة - حي الروضة"),
            openingBalance = 200.0,
            currencyCode = "SAR"
        ).getOrThrow()

        repo.createInvoice(
            customerId = custId,
            customerName = "مؤسسة الأفق للتجارة",
            items = listOf(InvoiceLineItem(name = "شاشة باركود", quantity = 2.0, unitPrice = 300.0)),
            discount = 0.0,
            tax = 0.0,
            paidAmount = 100.0,
            currencyCode = "SAR",
            dueDateMillis = monthMillis(2026, Calendar.DECEMBER, 25),
            notes = "فاتورة أجهزة"
        ).getOrThrow()

        repo.createVoucher(
            type = "RECEIPT",
            partyName = "مؤسسة الأفق للتجارة",
            customerId = custId,
            accountId = null,
            amount = 250.0,
            currencyCode = "SAR",
            paymentMethod = "BANK_TRANSFER",
            description = "سند قبض دفعة ثانية",
            notes = "تحويل بنكي"
        ).getOrThrow()

        val logoFile = File(context.cacheDir, "test_merchant_logo.png")
        val bmp = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.BLUE)
        FileOutputStream(logoFile).use { out ->
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()

        val summary = repo.getFreshCustomerSummary(custId)!!
        val statementData = ArabicStatementBuilder.build(
            merchant = MerchantProfileInfo.fromSettings(
                settings = SettingsEntity(storeName = "متجر النور التجاري", contactPhone = "0114445566"),
                merchantAddress = "الرياض - شارع الملك فهد",
                merchantLogoPath = logoFile.absolutePath
            ),
            customer = summary,
            currencySymbol = "ر.س",
            allTransactions = db.accountingDao().getAllTransactionsOnce(),
            allInvoices = db.operationsDao().getAllInvoicesOnce(),
            allVouchers = db.operationsDao().getAllVouchersOnce(),
            fromMillis = null,
            toMillis = null
        )

        assertEquals(1, statementData.invoices.size)
        assertTrue(statementData.receipts.isNotEmpty())
        assertEquals(450.0, statementData.customer.currentBalance, 0.01) // 200 + 600 - 100 - 250

        // Verify Arabic PDF export
        val pdfOut = ByteArrayOutputStream()
        pdfGenerator.generateArabicCustomerStatementPdf(pdfOut, statementData)
        val pdfBytes = pdfOut.toByteArray()
        assertTrue(pdfBytes.isNotEmpty())
        assertTrue(String(pdfBytes, 0, 5, Charsets.US_ASCII).startsWith("%PDF-"))

        // Verify Arabic RTL Multi-Sheet Excel (.xlsx) export with embedded logo
        val xlsxOut = ByteArrayOutputStream()
        StatementExcelExporter.exportArabicStatementXlsx(xlsxOut, statementData)
        val xlsxBytes = xlsxOut.toByteArray()
        assertTrue(xlsxBytes.isNotEmpty())

        val zipEntries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                zipEntries[entry.name] = zis.readBytes()
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(zipEntries.containsKey("xl/workbook.xml"))
        assertTrue(zipEntries.containsKey("xl/media/logo.png"))
        assertTrue(zipEntries.containsKey("xl/drawings/drawing1.xml"))
        assertTrue(zipEntries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(zipEntries.containsKey("xl/worksheets/sheet2.xml"))
        assertTrue(zipEntries.containsKey("xl/worksheets/sheet3.xml"))
        assertTrue(zipEntries.containsKey("xl/worksheets/sheet4.xml"))

        val workbookXml = String(zipEntries.getValue("xl/workbook.xml"), Charsets.UTF_8)
        assertTrue(workbookXml.contains("كشف الحساب"))
        assertTrue(workbookXml.contains("الفواتير"))
        assertTrue(workbookXml.contains("سندات القبض والمدفوعات"))
        assertTrue(workbookXml.contains("ملخص الرصيد"))

        val sheet1Xml = String(zipEntries.getValue("xl/worksheets/sheet1.xml"), Charsets.UTF_8)
        assertTrue(sheet1Xml.contains("rightToLeft=\"1\""))
        assertTrue(sheet1Xml.contains("متجر النور التجاري"))
        assertTrue(sheet1Xml.contains("الرياض - شارع الملك فهد"))
        assertTrue(sheet1Xml.contains("مؤسسة الأفق للتجارة"))
        assertTrue(sheet1Xml.contains("<drawing r:id=\"rId1\"/>"))

        val sheet2Xml = String(zipEntries.getValue("xl/worksheets/sheet2.xml"), Charsets.UTF_8)
        assertTrue(sheet2Xml.contains("شاشة باركود"))

        val sheet3Xml = String(zipEntries.getValue("xl/worksheets/sheet3.xml"), Charsets.UTF_8)
        assertTrue(sheet3Xml.contains("سند قبض"))

        val sheet4Xml = String(zipEntries.getValue("xl/worksheets/sheet4.xml"), Charsets.UTF_8)
        assertTrue(sheet4Xml.contains("450.0"))

        logoFile.delete()
    }
}
