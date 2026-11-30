package com.example

import com.example.importexport.ItemFieldKeys
import com.example.importexport.ItemsExcelImporter
import com.example.models.AccountEntity
import com.example.models.AccountType
import com.example.models.AccountWithBalance
import com.example.models.CustomerEntity
import com.example.models.CustomerStatus
import com.example.models.CustomerSummary
import com.example.models.DashboardMetrics
import com.example.models.ExpenseIncomeEntity
import com.example.models.InventoryMovementEntity
import com.example.models.InvoiceEntity
import com.example.models.ProductEntity
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.models.VoucherEntity
import com.example.reports.AccountingStatementsEngine
import com.example.reports.MonthlyAnalyticsEngine
import com.example.reports.SummaryDashboardAnalytics
import com.example.utils.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class AccountingCalculationsUnitTest {

    private val dayMs = TimeUnit.DAYS.toMillis(1)
    private val nowMs = 1_750_000_000_000L

    private fun makeCustomerSummary(
        id: Long,
        name: String,
        balance: Double,
        debts: Double = balance.coerceAtLeast(0.0),
        payments: Double = 0.0,
        dueDateMillis: Long? = null,
        overdueDays: Int = 0
    ): CustomerSummary {
        return CustomerSummary(
            customer = CustomerEntity(
                id = id,
                fullName = name,
                phone = "+96650000000$id",
                status = CustomerStatus.ACTIVE.name,
                dueDateMillis = dueDateMillis
            ),
            totalDebts = debts,
            totalPayments = payments,
            currentBalance = balance,
            lastPaymentDateMillis = null,
            transactionCount = 1,
            isOverdue = overdueDays > 0,
            overdueDays = overdueDays
        )
    }

    @Test
    fun formatters_parseAmountAndNormalizeArabicDigits_handleEdgeCases() {
        assertEquals("1234.56", Formatters.normalizeArabicDigits("١٬٢٣٤٫٥٦"))
        assertEquals(1250.5, Formatters.parseAmount("1,250.50 SAR")!!, 0.001)
        assertEquals(125.5, Formatters.parseAmount("125,50")!!, 0.001)
        assertEquals(500.0, Formatters.parseAmount("٥٠٠ ريال")!!, 0.001)
        assertEquals(-320.25, Formatters.parseAmount("(320.25)")!!, 0.001)
        assertEquals(-45.0, Formatters.parseAmount("45-")!!, 0.001)
        assertNull(Formatters.parseAmount("   "))
        assertEquals("+966551234567", Formatters.normalizePhone("+966 ٥٥-١٢٣-٤٥٦٧"))
        assertTrue(Formatters.isValidPhone("+966551234567"))
        assertFalse(Formatters.isValidPhone("123"))
    }

    @Test
    fun summaryDashboardAnalytics_computesOutstandingDebtsAndTrendSeries() {
        val customers = listOf(
            makeCustomerSummary(1, "Alpha Trading", balance = 1200.0, debts = 2000.0, payments = 800.0, overdueDays = 10),
            makeCustomerSummary(2, "Beta Market", balance = 300.0, debts = 300.0, payments = 0.0, overdueDays = 0),
            makeCustomerSummary(3, "Gamma Settled", balance = 0.0, debts = 500.0, payments = 500.0, overdueDays = 0)
        )
        val transactions = listOf(
            TransactionEntity(
                id = 1,
                customerId = 1,
                type = TransactionType.DEBT.name,
                amount = 1000.0,
                balanceAfter = 1000.0,
                dateMillis = nowMs - 2 * dayMs
            ),
            TransactionEntity(
                id = 2,
                customerId = 1,
                type = TransactionType.PAYMENT.name,
                amount = 300.0,
                balanceAfter = 700.0,
                dateMillis = nowMs - 1 * dayMs
            ),
            TransactionEntity(
                id = 3,
                customerId = 2,
                type = TransactionType.DEBT.name,
                amount = 300.0,
                balanceAfter = 300.0,
                dateMillis = nowMs
            )
        )
        val metrics = DashboardMetrics(
            totalDebts = 2800.0,
            totalPayments = 1300.0,
            outstandingBalances = 1500.0
        )

        val state = SummaryDashboardAnalytics.compute(
            metrics = metrics,
            transactions = transactions,
            customers = customers,
            recentDaysWindow = 7,
            isArabic = false,
            nowMillis = nowMs
        )

        assertEquals(7, state.recentTransactionSeries.size)
        assertEquals(1500.0, state.totalOutstandingDebts, 0.001)
        assertEquals(2, state.activeDebtorsCount)
        assertEquals(1, state.overdueDebtorsCount)
        assertEquals(1200.0, state.overdueAmount, 0.001)
        assertEquals(1300.0, state.recentPeriodDebts, 0.001)
        assertEquals(300.0, state.recentPeriodPayments, 0.001)
        assertEquals(3, state.recentPeriodTransactionCount)
        assertEquals(1500.0, state.recentTransactionSeries.last().cumulativeOutstanding, 0.001)
        assertEquals(1L, state.topOutstandingDebtors.first().customerId)
        assertEquals(80.0, state.topOutstandingDebtors.first().sharePercent, 0.01)
    }

    @Test
    fun accountingStatementsEngine_balancesAssetsLiabilitiesEquityAndComputesAging() {
        val cashAccount = AccountWithBalance(
            account = AccountEntity(
                id = 1,
                name = "Main Cash",
                type = AccountType.CASH.name,
                initialBalance = 1000.0,
                isDefault = true
            ),
            currentBalance = 1450.0
        )
        val customers = listOf(
            makeCustomerSummary(
                id = 1,
                name = "Overdue Debtor",
                balance = 400.0,
                dueDateMillis = nowMs - 45 * dayMs,
                overdueDays = 45
            ),
            makeCustomerSummary(
                id = 2,
                name = "Credit Advance Customer",
                balance = -100.0
            )
        )
        val products = listOf(
            ProductEntity(
                id = 1,
                name = "Coffee 1kg",
                costPrice = 30.0,
                sellPrice = 50.0,
                stockQuantity = 10.0
            )
        )
        val movements = listOf(
            InventoryMovementEntity(
                id = 1,
                productId = 1,
                type = "OUT",
                quantity = 4.0,
                unitCost = 30.0,
                dateMillis = nowMs
            )
        )
        val invoices = listOf(
            InvoiceEntity(
                id = 1,
                invoiceNumber = "INV-1001",
                customerId = 1,
                customerName = "Overdue Debtor",
                dateMillis = nowMs - 46 * dayMs,
                subtotal = 500.0,
                discount = 50.0,
                tax = 67.5,
                totalAmount = 517.5,
                paidAmount = 117.5
            )
        )
        val transactions = listOf(
            TransactionEntity(
                id = 1,
                customerId = 1,
                type = TransactionType.DEBT.name,
                amount = 517.5,
                balanceAfter = 517.5,
                referenceNumber = "INV-1001",
                dateMillis = nowMs - 46 * dayMs
            ),
            TransactionEntity(
                id = 2,
                customerId = 1,
                type = TransactionType.PAYMENT.name,
                amount = 117.5,
                balanceAfter = 400.0,
                referenceNumber = "PAY-1",
                dateMillis = nowMs - 10 * dayMs
            ),
            TransactionEntity(
                id = 3,
                customerId = 2,
                type = TransactionType.PAYMENT.name,
                amount = 100.0,
                balanceAfter = -100.0,
                referenceNumber = "PAY-2",
                dateMillis = nowMs - 2 * dayMs
            )
        )
        val expenses = listOf(
            ExpenseIncomeEntity(
                id = 1,
                type = "EXPENSE",
                category = "Rent",
                accountId = 1,
                amount = 80.0,
                title = "Shop Rent",
                dateMillis = nowMs
            ),
            ExpenseIncomeEntity(
                id = 2,
                type = "INCOME",
                category = "Service",
                accountId = 1,
                amount = 200.0,
                title = "Delivery Fee",
                dateMillis = nowMs
            )
        )
        val vouchers = listOf(
            VoucherEntity(
                id = 1,
                voucherNumber = "VCH-1",
                type = "DISBURSEMENT",
                partyName = "Utilities",
                customerId = null,
                accountId = 1,
                amount = 20.0,
                dateMillis = nowMs
            )
        )

        val result = AccountingStatementsEngine.compute(
            customers = customers,
            accounts = listOf(cashAccount),
            transactions = transactions,
            invoices = invoices,
            vouchers = vouchers,
            expensesIncome = expenses,
            products = products,
            inventoryMovements = movements,
            nowMillis = nowMs
        )

        // Revenue: (500 - 50) + 0 directDebts + 200 extraIncome = 650
        assertEquals(650.0, result.incomeStatement.totalRevenue, 0.001)
        // COGS: 4 * 30 = 120 -> Gross profit = 530
        assertEquals(120.0, result.incomeStatement.costOfGoodsSold, 0.001)
        assertEquals(530.0, result.incomeStatement.grossProfit, 0.001)
        // OpEx: 80 + 20 = 100 -> Net profit = 430
        assertEquals(100.0, result.incomeStatement.operatingExpenses, 0.001)
        assertEquals(430.0, result.incomeStatement.netProfit, 0.001)

        // Balance sheet equation: Assets = Liabilities + Equity
        assertEquals(1450.0 + 400.0 + 300.0, result.balanceSheet.totalAssets, 0.001)
        assertEquals(100.0 + 67.5, result.balanceSheet.totalLiabilities, 0.001)
        assertEquals(
            result.balanceSheet.totalAssets,
            result.balanceSheet.totalLiabilitiesAndEquity,
            0.001
        )

        // Aging bucket check: 45 days overdue belongs to DAYS_31_60
        assertEquals(1, result.agingCustomers.size)
        assertEquals("DAYS_31_60", result.agingCustomers.first().bucketKey)
        assertEquals(400.0, result.agingBuckets.first { it.bucketKey == "DAYS_31_60" }.totalAmount, 0.001)
    }

    @Test
    fun monthlyAnalyticsEngine_computesMonthlyIncomeSpendingAndMomDelta() {
        val oneMonthAgo = nowMs - 32 * dayMs
        val transactions = listOf(
            TransactionEntity(
                id = 1,
                customerId = 1,
                type = TransactionType.PAYMENT.name,
                amount = 1000.0,
                balanceAfter = 0.0,
                dateMillis = oneMonthAgo
            ),
            TransactionEntity(
                id = 2,
                customerId = 1,
                type = TransactionType.PAYMENT.name,
                amount = 1500.0,
                balanceAfter = 0.0,
                dateMillis = nowMs
            ),
            TransactionEntity(
                id = 3,
                customerId = 1,
                type = TransactionType.DEBT.name,
                amount = 800.0,
                balanceAfter = 800.0,
                dateMillis = nowMs
            )
        )
        val expenses = listOf(
            ExpenseIncomeEntity(
                id = 1,
                type = "EXPENSE",
                category = "Supplies",
                amount = 200.0,
                title = "Paper",
                dateMillis = nowMs
            )
        )

        val state = MonthlyAnalyticsEngine.computeReportingDashboard(
            transactions = transactions,
            expensesIncome = expenses,
            vouchers = emptyList(),
            invoices = emptyList(),
            monthsWindow = 6,
            isArabic = false,
            nowMillis = nowMs
        )

        assertEquals(6, state.monthlySeries.size)
        assertEquals(2500.0, state.totalPeriodIncome, 0.001)
        assertEquals(1000.0, state.totalPeriodSpending, 0.001)
        assertEquals(1500.0, state.netPeriodCashflow, 0.001)
        // Current month 1500 vs previous month 1000 => +50% MoM increase
        assertEquals(50.0, state.incomeMomChangePct!!, 0.5)
    }

    @Test
    fun itemsExcelImporter_mapsArabicAndEnglishHeadersAndHandlesReimportExclusion() {
        val importer = ItemsExcelImporter()
        val mapping = importer.autoMapColumns(
            listOf("اسم الصنف", "SKU", "سعر التكلفة", "سعر البيع", "الكمية", "المورد")
        )

        assertEquals("اسم الصنف", mapping[ItemFieldKeys.NAME])
        assertEquals("SKU", mapping[ItemFieldKeys.SKU])
        assertEquals("سعر التكلفة", mapping[ItemFieldKeys.COST_PRICE])
        assertEquals("سعر البيع", mapping[ItemFieldKeys.SELL_PRICE])
        assertEquals("الكمية", mapping[ItemFieldKeys.STOCK_QTY])
        assertEquals("المورد", mapping[ItemFieldKeys.SUPPLIER_NAME])

        val existing = listOf(
            ProductEntity(
                id = 10,
                name = "Tea Pack",
                sku = "SKU-1",
                importSourceKey = "ITEMS_EXCEL:items.xlsx"
            ),
            ProductEntity(
                id = 11,
                name = "Sugar 5kg",
                sku = "SKU-2",
                importSourceKey = "ITEMS_EXCEL:other.xlsx"
            )
        )

        val rows = listOf(
            // Re-imported from same source -> excluded from duplicate check against old same-file record
            mapOf(
                "اسم الصنف" to "Tea Pack",
                "SKU" to "SKU-1",
                "سعر التكلفة" to "10",
                "سعر البيع" to "15",
                "الكمية" to "20",
                "المورد" to "Al Noor"
            ),
            // Collides with item from another file
            mapOf(
                "اسم الصنف" to "Sugar 5kg",
                "SKU" to "SKU-2",
                "سعر التكلفة" to "12",
                "سعر البيع" to "18",
                "الكمية" to "5",
                "المورد" to "Al Noor"
            ),
            // Invalid negative cost price & blank name
            mapOf(
                "اسم الصنف" to "",
                "SKU" to "SKU-3",
                "سعر التكلفة" to "-4",
                "سعر البيع" to "10",
                "الكمية" to "1",
                "المورد" to ""
            )
        )

        val preview = importer.buildPreview(
            fileName = "items.xlsx",
            fileType = "EXCEL",
            availableSheets = listOf("Sheet1"),
            selectedSheet = "Sheet1",
            columns = listOf("اسم الصنف", "SKU", "سعر التكلفة", "سعر البيع", "الكمية", "المورد"),
            rawRows = rows,
            columnMapping = mapping,
            existingProducts = existing
        )

        assertEquals(2, preview.validCount)
        assertEquals(1, preview.invalidCount)
        assertEquals(1, preview.duplicateCount)
        assertFalse(preview.parsedRows[0].isDuplicate)
        assertTrue(preview.parsedRows[1].isDuplicate)
        assertFalse(preview.parsedRows[2].isValid)
    }
}
