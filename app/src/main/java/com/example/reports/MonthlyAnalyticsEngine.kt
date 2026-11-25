package com.example.reports

import com.example.models.ExpenseIncomeEntity
import com.example.models.InvoiceEntity
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.models.VoucherEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class ReportingChartMode {
    AREA_TREND,
    GROUPED_BAR
}

data class MonthlyFinancialPoint(
    val yearMonthKey: String,
    val shortLabel: String,
    val fullLabel: String,
    val incomeAmount: Double,
    val spendingAmount: Double,
    val ledgerPayments: Double,
    val ledgerDebts: Double,
    val extraIncome: Double,
    val operatingExpenses: Double,
    val transactionCount: Int
) {
    val netCashflow: Double get() = incomeAmount - spendingAmount
}

data class CategoryBreakdownItem(
    val categoryName: String,
    val amount: Double,
    val isIncome: Boolean,
    val shareFraction: Float
)

data class ReportingDashboardState(
    val monthsWindow: Int = 6,
    val monthlySeries: List<MonthlyFinancialPoint> = emptyList(),
    val categoryBreakdown: List<CategoryBreakdownItem> = emptyList(),
    val totalPeriodIncome: Double = 0.0,
    val totalPeriodSpending: Double = 0.0,
    val netPeriodCashflow: Double = 0.0,
    val avgMonthlyIncome: Double = 0.0,
    val avgMonthlySpending: Double = 0.0,
    val incomeMomChangePct: Double? = null,
    val spendingMomChangePct: Double? = null,
    val collectionRatioPct: Double = 0.0,
    val peakIncomeMonthLabel: String = "—",
    val peakSpendingMonthLabel: String = "—",
    val invoiceCountPeriod: Int = 0
)

/**
 * Pure analytics aggregator over Room-backed financial streams (transactions, expenses_income,
 * vouchers, and invoices) producing continuous monthly spending trends and income patterns.
 */
object MonthlyAnalyticsEngine {

    fun computeReportingDashboard(
        transactions: List<TransactionEntity>,
        expensesIncome: List<ExpenseIncomeEntity>,
        vouchers: List<VoucherEntity>,
        invoices: List<InvoiceEntity>,
        monthsWindow: Int = 6,
        isArabic: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): ReportingDashboardState {
        val window = monthsWindow.coerceIn(1, 24)
        val locale = if (isArabic) Locale.forLanguageTag("ar") else Locale.US
        val keyFmt = SimpleDateFormat("yyyy-MM", Locale.US)
        val shortFmt = SimpleDateFormat("MMM", locale)
        val fullFmt = SimpleDateFormat("MMM yyyy", locale)

        // Anchor timeline to latest transaction/expense month if future-dated in tests, otherwise current month
        val maxDataMillis = maxOf(
            nowMillis,
            transactions.maxOfOrNull { it.dateMillis } ?: 0L,
            expensesIncome.maxOfOrNull { it.dateMillis } ?: 0L,
            vouchers.maxOfOrNull { it.dateMillis } ?: 0L
        )

        val cal = Calendar.getInstance().apply {
            timeInMillis = maxDataMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val orderedMonthKeys = mutableListOf<Triple<String, String, String>>()
        cal.add(Calendar.MONTH, -(window - 1))
        val windowStartMillis = cal.timeInMillis

        repeat(window) {
            val d = cal.time
            orderedMonthKeys.add(
                Triple(
                    keyFmt.format(d),
                    shortFmt.format(d),
                    fullFmt.format(d)
                )
            )
            cal.add(Calendar.MONTH, 1)
        }
        val windowEndMillis = cal.timeInMillis - 1L

        val txByMonth = transactions.filter { it.dateMillis in windowStartMillis..windowEndMillis }
            .groupBy { keyFmt.format(Date(it.dateMillis)) }
        val expIncByMonth = expensesIncome.filter { it.dateMillis in windowStartMillis..windowEndMillis }
            .groupBy { keyFmt.format(Date(it.dateMillis)) }
        val voucherByMonth = vouchers.filter { it.dateMillis in windowStartMillis..windowEndMillis }
            .groupBy { keyFmt.format(Date(it.dateMillis)) }

        val monthlySeries = orderedMonthKeys.map { (key, shortLbl, fullLbl) ->
            val monthTxs = txByMonth[key].orEmpty()
            val monthExpInc = expIncByMonth[key].orEmpty()
            val monthVouchers = voucherByMonth[key].orEmpty()

            val ledgerPay = monthTxs.filter {
                it.type == TransactionType.PAYMENT.name ||
                    it.type == TransactionType.TRANSFER_PAYMENT.name ||
                    it.type == TransactionType.ADJUSTMENT_CREDIT.name
            }.sumOf { it.amount }

            val ledgerDebt = monthTxs.filter {
                it.type == TransactionType.DEBT.name ||
                    it.type == TransactionType.OPENING_BALANCE.name ||
                    it.type == TransactionType.ADJUSTMENT_DEBIT.name
            }.sumOf { it.amount }

            val extraInc = monthExpInc.filter { it.type == "INCOME" }.sumOf { it.amount } +
                monthVouchers.filter { it.type == "RECEIPT" && it.customerId == null && !it.voucherNumber.startsWith("TRF-") }.sumOf { it.amount }

            val operatingExp = monthExpInc.filter { it.type == "EXPENSE" }.sumOf { it.amount } +
                monthVouchers.filter { it.type == "DISBURSEMENT" && !it.voucherNumber.startsWith("TRF-") }.sumOf { it.amount }

            MonthlyFinancialPoint(
                yearMonthKey = key,
                shortLabel = shortLbl,
                fullLabel = fullLbl,
                incomeAmount = ledgerPay + extraInc,
                spendingAmount = ledgerDebt + operatingExp,
                ledgerPayments = ledgerPay,
                ledgerDebts = ledgerDebt,
                extraIncome = extraInc,
                operatingExpenses = operatingExp,
                transactionCount = monthTxs.size + monthExpInc.size + monthVouchers.size
            )
        }

        val totalIncome = monthlySeries.sumOf { it.incomeAmount }
        val totalSpending = monthlySeries.sumOf { it.spendingAmount }
        val avgIncome = if (monthlySeries.isNotEmpty()) totalIncome / monthlySeries.size else 0.0
        val avgSpending = if (monthlySeries.isNotEmpty()) totalSpending / monthlySeries.size else 0.0

        val momIncome = computeMomDelta(monthlySeries.dropLast(1).lastOrNull()?.incomeAmount, monthlySeries.lastOrNull()?.incomeAmount)
        val momSpending = computeMomDelta(monthlySeries.dropLast(1).lastOrNull()?.spendingAmount, monthlySeries.lastOrNull()?.spendingAmount)

        val collectionRatio = if (totalSpending > 0.0) {
            ((totalIncome / totalSpending) * 100.0).coerceIn(0.0, 999.0)
        } else if (totalIncome > 0.0) {
            100.0
        } else {
            0.0
        }

        val peakIncome = monthlySeries.filter { it.incomeAmount > 0.0 }.maxByOrNull { it.incomeAmount }
        val peakSpending = monthlySeries.filter { it.spendingAmount > 0.0 }.maxByOrNull { it.spendingAmount }

        // Category breakdown (top drivers across income & spending)
        val rawCategories = mutableListOf<Triple<String, Double, Boolean>>()
        val totalLedgerPayments = monthlySeries.sumOf { it.ledgerPayments }
        val totalLedgerDebts = monthlySeries.sumOf { it.ledgerDebts }
        if (totalLedgerPayments > 0.0) {
            rawCategories.add(Triple(if (isArabic) "تحصيل المدفوعات" else "Customer Collections", totalLedgerPayments, true))
        }
        if (totalLedgerDebts > 0.0) {
            rawCategories.add(Triple(if (isArabic) "ديون ومبيعات آجلة" else "Credit & Debts Issued", totalLedgerDebts, false))
        }
        expensesIncome
            .filter { it.dateMillis in windowStartMillis..windowEndMillis }
            .groupBy { (it.category.ifBlank { if (it.type == "INCOME") "Income" else "Expense" }) to (it.type == "INCOME") }
            .forEach { (key, entries) ->
                val sum = entries.sumOf { it.amount }
                if (sum > 0.0) rawCategories.add(Triple(key.first, sum, key.second))
            }

        val grandCatTotal = rawCategories.sumOf { it.second }.coerceAtLeast(1.0)
        val breakdown = rawCategories
            .sortedByDescending { it.second }
            .take(6)
            .map { (cat, amt, isInc) ->
                CategoryBreakdownItem(
                    categoryName = cat,
                    amount = amt,
                    isIncome = isInc,
                    shareFraction = (amt / grandCatTotal).toFloat().coerceIn(0.02f, 1f)
                )
            }

        val invCount = invoices.count { it.dateMillis in windowStartMillis..windowEndMillis }

        return ReportingDashboardState(
            monthsWindow = window,
            monthlySeries = monthlySeries,
            categoryBreakdown = breakdown,
            totalPeriodIncome = totalIncome,
            totalPeriodSpending = totalSpending,
            netPeriodCashflow = totalIncome - totalSpending,
            avgMonthlyIncome = avgIncome,
            avgMonthlySpending = avgSpending,
            incomeMomChangePct = momIncome,
            spendingMomChangePct = momSpending,
            collectionRatioPct = collectionRatio,
            peakIncomeMonthLabel = peakIncome?.fullLabel ?: "—",
            peakSpendingMonthLabel = peakSpending?.fullLabel ?: "—",
            invoiceCountPeriod = invCount
        )
    }

    private fun computeMomDelta(prev: Double?, current: Double?): Double? {
        if (prev == null || current == null || prev <= 0.001) return null
        return ((current - prev) / prev) * 100.0
    }
}
