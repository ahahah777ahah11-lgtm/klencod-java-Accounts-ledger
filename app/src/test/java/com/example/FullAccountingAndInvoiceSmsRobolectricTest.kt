package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.models.AccountEntity
import com.example.models.AccountType
import com.example.models.CustomerEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.InvoiceLineItem
import com.example.models.ProductEntity
import com.example.models.ReminderEntity
import com.example.models.SettingsEntity
import com.example.models.TransactionType
import com.example.reports.AccountingStatementsEngine
import com.example.reports.MonthlyAnalyticsEngine
import com.example.reports.PdfReportGenerator
import com.example.repositories.LedgerRepository
import com.example.sms.SmsManagerService
import com.example.sms.SmsTemplateEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.flow.first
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
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FullAccountingAndInvoiceSmsRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var smsService: SmsManagerService
    private lateinit var pdfGenerator: PdfReportGenerator

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
        smsService = SmsManagerService(context, db.messagingDao())
        pdfGenerator = PdfReportGenerator(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `invoice creation renders SMS with invoice details and total balance due and logs INVOICE SMS`(): Unit = runBlocking {
        // Customer starts with 400 opening debt
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "خالد المنصور", phone = "0509988776"),
            openingBalance = 400.0,
            currencyCode = "SAR"
        ).getOrThrow()

        val accounts = repo.accountsWithBalancesFlow.first()
        val cashAccId = accounts.first().account.id

        // Enter invoice: 300 total, 100 paid -> 200 remaining on invoice -> total balance due = 600
        val invId = repo.createInvoice(
            customerId = cid,
            customerName = "خالد المنصور",
            items = listOf(InvoiceLineItem(name = "شاحن سريع", quantity = 3.0, unitPrice = 100.0)),
            discount = 0.0,
            tax = 0.0,
            paidAmount = 100.0,
            currencyCode = "SAR",
            dueDateMillis = null,
            notes = "فاتورة مبيعات",
            accountId = cashAccId
        ).getOrThrow()

        val invoice = repo.getInvoiceById(invId)!!
        val summary = repo.getFreshCustomerSummary(cid)!!
        assertEquals(600.0, summary.currentBalance, 0.01)

        val settingsAr = repo.getSettings().copy(languageCode = "ar", storeName = "متجر النور", contactPhone = "0115554433")
        val smsAr = SmsTemplateEngine.renderInvoiceSms(
            invoice = invoice,
            summary = summary,
            settings = settingsAr,
            currencySymbol = "SAR"
        )
        assertTrue(smsAr.contains(invoice.invoiceNumber))
        assertTrue(smsAr.contains("300"))
        assertTrue(smsAr.contains("100"))
        assertTrue(smsAr.contains("200"))
        assertTrue(smsAr.contains("600"))
        assertTrue(smsAr.contains("متجر النور"))

        val settingsEn = settingsAr.copy(languageCode = "en")
        val smsEn = SmsTemplateEngine.renderInvoiceSms(
            invoice = invoice,
            summary = summary,
            settings = settingsEn,
            currencySymbol = "SAR"
        )
        assertTrue(smsEn.contains(invoice.invoiceNumber))
        assertTrue(smsEn.contains("Invoice Total"))
        assertTrue(smsEn.contains("Total Balance Due: 600"))

        val openRes = smsService.openMessagingApp(
            customerId = cid,
            customerName = summary.customer.fullName,
            phone = summary.customer.phone,
            message = smsAr,
            category = "INVOICE"
        )
        assertTrue(openRes.isSuccess)
        val logs = db.messagingDao().observeAllSmsLogs().first()
        assertTrue(logs.any { it.customerId == cid && it.category == "INVOICE" && it.messageBody.contains(invoice.invoiceNumber) })
    }

    @Test
    fun `editing customer name and phone syncs across customer record and invoices`(): Unit = runBlocking {
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Old Name", phone = "0501112233"),
            openingBalance = 150.0
        ).getOrThrow()

        val invId = repo.createInvoice(
            customerId = cid,
            customerName = "Old Name",
            items = listOf(InvoiceLineItem(name = "Item A", quantity = 1.0, unitPrice = 100.0)),
            discount = 0.0,
            tax = 0.0,
            paidAmount = 0.0,
            currencyCode = "SAR",
            dueDateMillis = null,
            notes = ""
        ).getOrThrow()

        val existing = db.customerDao().getCustomerById(cid)!!
        repo.updateCustomer(existing.copy(fullName = "New Verified Name", phone = "0554443322")).getOrThrow()

        val updatedCust = db.customerDao().getCustomerById(cid)!!
        assertEquals("New Verified Name", updatedCust.fullName)
        assertEquals("0554443322", updatedCust.phone)

        val updatedInv = repo.getInvoiceById(invId)!!
        assertEquals("New Verified Name", updatedInv.customerName)
    }

    @Test
    fun `editing customer balance, recording adjustments, and editing or deleting transactions recalculate running balances`(): Unit = runBlocking {
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Youssef Ledger", phone = "0507654321"),
            openingBalance = 200.0
        ).getOrThrow()

        val t1 = System.currentTimeMillis() + 1_000L
        val debtTxId = repo.recordDebt(cid, 300.0, t1, null, "Supplies", "", "SAR", null).getOrThrow()
        assertEquals(500.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Edit the debt transaction from 300 -> 450 (balance becomes 200 + 450 = 650)
        repo.editTransaction(debtTxId, 450.0, t1, "Supplies Updated", "Edited qty").getOrThrow()
        assertEquals(650.0, repo.computeCurrentBalanceInternal(cid), 0.01)
        val editedTx = db.accountingDao().getTransactionById(debtTxId)!!
        assertEquals(650.0, editedTx.balanceAfter, 0.01)

        // Direct target balance edit: 650 -> 400 (creates credit adjustment of 250)
        repo.editCustomerBalance(cid, 400.0, "Agreed settlement discount").getOrThrow()
        assertEquals(400.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Explicit debit adjustment: +100 -> 500
        val adjTxId = repo.recordBalanceAdjustment(cid, 100.0, isDebit = true, reason = "Late fee").getOrThrow()
        assertEquals(500.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Delete the debit adjustment -> back to 400
        repo.deleteTransaction(adjTxId).getOrThrow()
        assertEquals(400.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Seed an active reminder then zero out balance -> reminder stops automatically
        db.messagingDao().insertReminder(ReminderEntity(customerId = cid, dueDateMillis = t1, status = "ACTIVE"))
        repo.editCustomerBalance(cid, 0.0, "Final write-off").getOrThrow()
        assertEquals(0.0, repo.computeCurrentBalanceInternal(cid), 0.01)
        assertEquals("STOPPED_PAID", db.messagingDao().getReminderForCustomer(cid)?.status)
    }

    @Test
    fun `editing and deleting an invoice restores inventory stock and updates customer ledger accurately`(): Unit = runBlocking {
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Amira Store", phone = "0531122334"),
            openingBalance = 0.0
        ).getOrThrow()

        val prodId = repo.saveProduct(
            ProductEntity(
                name = "Thermal Printer",
                sku = "TP-01",
                costPrice = 200.0,
                sellPrice = 350.0,
                stockQuantity = 10.0
            )
        )

        val invId = repo.createInvoice(
            customerId = cid,
            customerName = "Amira Store",
            items = listOf(InvoiceLineItem(productId = prodId, name = "Thermal Printer", quantity = 4.0, unitPrice = 350.0)),
            discount = 0.0,
            tax = 0.0,
            paidAmount = 400.0,
            currencyCode = "SAR",
            dueDateMillis = null,
            notes = "Initial"
        ).getOrThrow()

        // 10 - 4 = 6 left in stock; 1400 - 400 = 1000 customer balance
        assertEquals(6.0, db.operationsDao().getProductById(prodId)!!.stockQuantity, 0.01)
        assertEquals(1000.0, repo.computeCurrentBalanceInternal(cid), 0.01)

        // Update invoice: quantity 2 instead of 4, discount 50, tax 0, paid 250 -> total 650, due 400, stock 8
        repo.updateInvoice(
            invoiceId = invId,
            customerId = cid,
            customerName = "Amira Store",
            items = listOf(InvoiceLineItem(productId = prodId, name = "Thermal Printer", quantity = 2.0, unitPrice = 350.0)),
            discount = 50.0,
            tax = 0.0,
            paidAmount = 250.0,
            currencyCode = "SAR",
            dueDateMillis = null,
            notes = "Edited qty"
        ).getOrThrow()

        assertEquals(8.0, db.operationsDao().getProductById(prodId)!!.stockQuantity, 0.01)
        assertEquals(400.0, repo.computeCurrentBalanceInternal(cid), 0.01)
        val updatedInv = repo.getInvoiceById(invId)!!
        assertEquals(650.0, updatedInv.totalAmount, 0.01)
        assertEquals("PARTIAL", updatedInv.status)

        // Delete invoice -> stock restored to 10, customer balance restored to 0
        repo.deleteInvoice(invId).getOrThrow()
        assertEquals(10.0, db.operationsDao().getProductById(prodId)!!.stockQuantity, 0.01)
        assertEquals(0.0, repo.computeCurrentBalanceInternal(cid), 0.01)
        assertEquals(null, repo.getInvoiceById(invId))
    }

    @Test
    fun `accounting statements, treasury transfers, and PDF export compute balanced P&L, Balance Sheet, Trial Balance, and Aging`(): Unit = runBlocking {
        val now = System.currentTimeMillis()
        // Setup two accounts: Cash (1000 initial) & Bank (500 initial)
        val defaultAccounts = repo.accountsWithBalancesFlow.first()
        val cashAcc = defaultAccounts.first { it.account.type == AccountType.CASH.name }.account
        val bankAcc = defaultAccounts.first { it.account.type == AccountType.BANK.name }.account
        val cashAccId = cashAcc.id
        val bankAccId = bankAcc.id
        repo.saveAccount(cashAcc.copy(initialBalance = 1000.0))
        repo.saveAccount(bankAcc.copy(name = "AlRajhi Bank", initialBalance = 500.0))

        // Internal treasury transfer: 300 from Cash -> Bank
        repo.transferBetweenAccounts(cashAccId, bankAccId, 300.0, "Bank deposit").getOrThrow()

        val afterTransferAccs = repo.accountsWithBalancesFlow.first()
        assertEquals(700.0, afterTransferAccs.first { it.account.id == cashAccId }.currentBalance, 0.01)
        assertEquals(800.0, afterTransferAccs.first { it.account.id == bankAccId }.currentBalance, 0.01)

        // Add product & overdue customer + invoice + operating expense
        val prodId = repo.saveProduct(
            ProductEntity(name = "POS Paper", sku = "PP-10", costPrice = 40.0, sellPrice = 100.0, stockQuantity = 10.0)
        )
        val overdueCid = repo.addCustomer(
            CustomerEntity(
                fullName = "Overdue Client",
                phone = "0556677889",
                dueDateMillis = now - TimeUnit.DAYS.toMillis(45)
            ),
            openingBalance = 0.0
        ).getOrThrow()

        repo.createInvoice(
            customerId = overdueCid,
            customerName = "Overdue Client",
            items = listOf(InvoiceLineItem(productId = prodId, name = "POS Paper", quantity = 3.0, unitPrice = 100.0)),
            discount = 20.0,
            tax = 0.0,
            paidAmount = 100.0,
            currencyCode = "SAR",
            dueDateMillis = now - TimeUnit.DAYS.toMillis(45),
            notes = "",
            accountId = cashAccId
        ).getOrThrow()

        repo.saveExpenseIncome(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Rent",
                amount = 60.0,
                accountId = cashAccId,
                dateMillis = now,
                title = "Monthly Shop Rent"
            )
        ).getOrThrow()

        val summaries = repo.customerSummariesFlow.first()
        val accounts = repo.accountsWithBalancesFlow.first()
        val txs = db.accountingDao().getAllTransactionsOnce()
        val invoices = db.operationsDao().getAllInvoicesOnce()
        val vouchers = db.operationsDao().getAllVouchersOnce()
        val expInc = db.operationsDao().getAllExpensesIncomeOnce()
        val products = db.operationsDao().getAllProductsOnce()
        val movements = db.operationsDao().getAllInventoryMovementsOnce()

        // Ensure MonthlyAnalyticsEngine excludes TRF- internal transfers from revenue/spending
        val monthly = MonthlyAnalyticsEngine.computeReportingDashboard(
            transactions = txs,
            expensesIncome = expInc,
            vouchers = vouchers,
            invoices = invoices,
            monthsWindow = 6,
            isArabic = false,
            nowMillis = now
        )
        assertEquals(100.0, monthly.totalPeriodIncome, 0.01) // only the 100 invoice payment, NOT TRF-IN
        assertEquals(340.0, monthly.totalPeriodSpending, 0.01) // 280 debt + 60 rent, NOT TRF-OUT

        val statements = AccountingStatementsEngine.compute(
            customers = summaries,
            accounts = accounts,
            transactions = txs,
            invoices = invoices,
            vouchers = vouchers,
            expensesIncome = expInc,
            products = products,
            inventoryMovements = movements,
            nowMillis = now
        )

        // Income statement checks:
        // Gross sales = 300, discount = 20, netSales = 280, COGS = 3*40 = 120, grossProfit = 160, opEx = 60, netProfit = 100
        assertEquals(300.0, statements.incomeStatement.grossInvoiceSales, 0.01)
        assertEquals(20.0, statements.incomeStatement.salesDiscounts, 0.01)
        assertEquals(280.0, statements.incomeStatement.totalRevenue, 0.01)
        assertEquals(120.0, statements.incomeStatement.costOfGoodsSold, 0.01)
        assertEquals(160.0, statements.incomeStatement.grossProfit, 0.01)
        assertEquals(60.0, statements.incomeStatement.operatingExpenses, 0.01)
        assertEquals(100.0, statements.incomeStatement.netProfit, 0.01)

        // Balance sheet equation check: Assets == Liabilities + Equity
        assertEquals(
            statements.balanceSheet.totalAssets,
            statements.balanceSheet.totalLiabilitiesAndEquity,
            0.01
        )
        // Cash & Bank: (700 + 100 payment - 60 rent) + 800 = 1540; AR = 180; Inventory = 7 * 40 = 280 -> Total Assets = 2000
        assertEquals(1540.0, statements.balanceSheet.cashAndBankAssets, 0.01)
        assertEquals(180.0, statements.balanceSheet.accountsReceivable, 0.01)
        assertEquals(280.0, statements.balanceSheet.inventoryValuation, 0.01)
        assertEquals(2000.0, statements.balanceSheet.totalAssets, 0.01)

        // Trial Balance has key accounts
        assertTrue(statements.trialBalance.any { it.code == "1010" })
        assertTrue(statements.trialBalance.any { it.code == "4000" })
        assertTrue(statements.trialTotalDebit > 0.0)
        assertTrue(statements.trialTotalCredit > 0.0)

        // AR Aging places 45-days overdue client into DAYS_31_60
        val agingRow = statements.agingCustomers.firstOrNull { it.customerId == overdueCid }
        assertNotNull(agingRow)
        assertEquals("DAYS_31_60", agingRow!!.bucketKey)
        assertEquals(180.0, agingRow.balance, 0.01)

        // PDFBox statement export produces valid PDF
        val baos = ByteArrayOutputStream()
        pdfGenerator.generateReportPdf(
            output = baos,
            title = "Income Statement",
            subtitle = "Test Store",
            summaryPairs = listOf("Net Profit" to "100.00 SAR"),
            headers = listOf("Line Item", "Amount"),
            rows = listOf(listOf("Total Revenue", "280.00 SAR"), listOf("Net Profit", "100.00 SAR")),
            isArabic = false,
            storeName = "Test Store"
        )
        val pdfBytes = baos.toByteArray()
        PDDocument.load(pdfBytes).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val text = PDFTextStripper().getText(doc)
            assertTrue(text.contains("Income Statement"))
            assertTrue(text.contains("280.00 SAR"))
        }
    }
}
