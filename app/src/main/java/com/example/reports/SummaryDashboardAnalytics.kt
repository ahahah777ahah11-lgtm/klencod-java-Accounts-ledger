package com.example.reports

import com.example.models.CustomerSummary
import com.example.models.DashboardMetrics
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class SummaryChartStyle {
    BAR,
    LINE
}

data class RecentTransactionDayPoint(
    val dateKey: String,
    val shortLabel: String,
    val fullLabel: String,
    val debtsAmount: Double,
    val paymentsAmount: Double,
    val cumulativeOutstanding: Double,
    val transactionCount: Int
) {
    val netDelta: Double get() = debtsAmount - paymentsAmount
    val totalVolume: Double get() = debtsAmount + paymentsAmount
}

data class OutstandingDebtorBar(
    val customerId: Long,
    val customerName: String,
    val shortName: String,
    val outstandingBalance: Double,
    val isOverdue: Boolean,
    val overdueDays: Int,
    val sharePercent: Double
)

data class SummaryDashboardState(
    val recentDaysWindow: Int = 14,
    val totalOutstandingDebts: Double = 0.0,
    val totalDebtsIssued: Double = 0.0,
    val totalPaymentsCollected: Double = 0.0,
    val collectionRatePct: Double = 0.0,
    val activeDebtorsCount: Int = 0,
    val overdueDebtorsCount: Int = 0,
    val overdueAmount: Double = 0.0,
    val topOutstandingDebtors: List<OutstandingDebtorBar> = emptyList(),
    val recentTransactionSeries: List<RecentTransactionDayPoint> = emptyList(),
    val recentPeriodDebts: Double = 0.0,
    val recentPeriodPayments: Double = 0.0,
    val recentPeriodTransactionCount: Int = 0
)

/**
 * Pure analytics engine powering the Vico Summary Dashboard:
 * - Total Outstanding Debts & top debtor distribution / cumulative debt trajectory
 * - Recent Transaction Trends grouped daily over a selectable 7D / 14D / 30D window
 */
object SummaryDashboardAnalytics {

    fun compute(
        metrics: DashboardMetrics,
        transactions: List<TransactionEntity>,
        customers: List<CustomerSummary>,
        recentDaysWindow: Int = 14,
        isArabic: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): SummaryDashboardState {
        val window = recentDaysWindow.coerceIn(7, 30)
        val locale = if (isArabic) Locale.forLanguageTag("ar") else Locale.US
        val keyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val shortFmt = if (window <= 7) {
            SimpleDateFormat("EEE", locale)
        } else {
            SimpleDateFormat("dd/MM", Locale.US)
        }
        val fullFmt = SimpleDateFormat("dd MMM yyyy", locale)

        // Anchor timeline to latest transaction date if ahead of clock, otherwise current day
        val anchorMillis = maxOf(
            nowMillis,
            transactions.maxOfOrNull { it.dateMillis } ?: 0L
        )

        val cal = Calendar.getInstance().apply {
            timeInMillis = anchorMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        cal.add(Calendar.DAY_OF_YEAR, -(window - 1))
        val windowStartMillis = cal.timeInMillis

        val orderedDays = mutableListOf<Triple<String, String, String>>()
        repeat(window) {
            val d = cal.time
            orderedDays.add(
                Triple(
                    keyFmt.format(d),
                    shortFmt.format(d),
                    fullFmt.format(d)
                )
            )
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val windowEndMillis = cal.timeInMillis - 1L

        val txInWindow = transactions.filter { it.dateMillis in windowStartMillis..windowEndMillis }
        val txByDay = txInWindow.groupBy { keyFmt.format(Date(it.dateMillis)) }

        var windowDebtsSum = 0.0
        var windowPaymentsSum = 0.0
        var windowTxCount = 0

        val rawDailyTotals = orderedDays.map { (key, shortLbl, fullLbl) ->
            val dayTxs = txByDay[key].orEmpty()
            val dayDebts = dayTxs.filter(::isDebtTransaction).sumOf { it.amount }
            val dayPayments = dayTxs.filter(::isPaymentTransaction).sumOf { it.amount }
            windowDebtsSum += dayDebts
            windowPaymentsSum += dayPayments
            windowTxCount += dayTxs.size
            DailyBucket(
                key = key,
                shortLabel = shortLbl,
                fullLabel = fullLbl,
                debts = dayDebts,
                payments = dayPayments,
                count = dayTxs.size
            )
        }

        // Derive cumulative outstanding debt curve ending at current totalOutstandingDebts
        val totalOutstanding = metrics.outstandingBalances.coerceAtLeast(
            customers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
        )
        var runningOutstanding = (totalOutstanding - (windowDebtsSum - windowPaymentsSum)).coerceAtLeast(0.0)
        val recentSeries = rawDailyTotals.map { bucket ->
            runningOutstanding = (runningOutstanding + bucket.debts - bucket.payments).coerceAtLeast(0.0)
            RecentTransactionDayPoint(
                dateKey = bucket.key,
                shortLabel = bucket.shortLabel,
                fullLabel = bucket.fullLabel,
                debtsAmount = bucket.debts,
                paymentsAmount = bucket.payments,
                cumulativeOutstanding = runningOutstanding,
                transactionCount = bucket.count
            )
        }

        val debtors = customers
            .filter { it.currentBalance > 0.005 }
            .sortedByDescending { it.currentBalance }

        val debtorDenom = debtors.sumOf { it.currentBalance }.coerceAtLeast(1.0)
        val topDebtors = debtors.take(6).map { cs ->
            val cleanName = cs.customer.fullName.trim().ifBlank { "#${cs.customer.id}" }
            val shortName = cleanName.split(" ").firstOrNull()?.take(8) ?: cleanName.take(8)
            OutstandingDebtorBar(
                customerId = cs.customer.id,
                customerName = cleanName,
                shortName = shortName,
                outstandingBalance = cs.currentBalance,
                isOverdue = cs.isOverdue,
                overdueDays = cs.overdueDays,
                sharePercent = (cs.currentBalance / debtorDenom) * 100.0
            )
        }

        val totalDebtsIssued = metrics.totalDebts.coerceAtLeast(
            transactions.filter(::isDebtTransaction).sumOf { it.amount }
        )
        val totalPaymentsCollected = metrics.totalPayments.coerceAtLeast(
            transactions.filter(::isPaymentTransaction).sumOf { it.amount }
        )
        val collectionRate = if (totalDebtsIssued > 0.005) {
            ((totalPaymentsCollected / totalDebtsIssued) * 100.0).coerceIn(0.0, 100.0)
        } else if (totalPaymentsCollected > 0.005) {
            100.0
        } else {
            0.0
        }

        val overdueAmount = debtors.filter { it.isOverdue }.sumOf { it.currentBalance }

        return SummaryDashboardState(
            recentDaysWindow = window,
            totalOutstandingDebts = totalOutstanding,
            totalDebtsIssued = totalDebtsIssued,
            totalPaymentsCollected = totalPaymentsCollected,
            collectionRatePct = collectionRate,
            activeDebtorsCount = debtors.size,
            overdueDebtorsCount = debtors.count { it.isOverdue },
            overdueAmount = overdueAmount,
            topOutstandingDebtors = topDebtors,
            recentTransactionSeries = recentSeries,
            recentPeriodDebts = windowDebtsSum,
            recentPeriodPayments = windowPaymentsSum,
            recentPeriodTransactionCount = windowTxCount
        )
    }

    private fun isDebtTransaction(tx: TransactionEntity): Boolean =
        tx.type == TransactionType.DEBT.name ||
            tx.type == TransactionType.OPENING_BALANCE.name ||
            tx.type == TransactionType.ADJUSTMENT_DEBIT.name

    private fun isPaymentTransaction(tx: TransactionEntity): Boolean =
        tx.type == TransactionType.PAYMENT.name ||
            tx.type == TransactionType.TRANSFER_PAYMENT.name ||
            tx.type == TransactionType.ADJUSTMENT_CREDIT.name

    private data class DailyBucket(
        val key: String,
        val shortLabel: String,
        val fullLabel: String,
        val debts: Double,
        val payments: Double,
        val count: Int
    )
}
