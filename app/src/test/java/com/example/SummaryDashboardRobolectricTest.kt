package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.models.CustomerEntity
import com.example.models.DashboardMetrics
import com.example.reports.SummaryDashboardAnalytics
import com.example.repositories.LedgerRepository
import com.example.ui.MainViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SummaryDashboardRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `summary dashboard analytics aggregates outstanding debts and daily transaction trends`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AppDatabase.seedDefaults(db)
            val repo = LedgerRepository(db)

            val dayMillis = 86_400_000L
            val now = Calendar.getInstance().apply {
                set(2026, Calendar.NOVEMBER, 20, 12, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val custA = repo.addCustomer(
                CustomerEntity(fullName = "Al-Futtaim Supplies", phone = "0501112233"),
                openingBalance = 0.0,
                currencyCode = "SAR"
            ).getOrThrow()
            val custB = repo.addCustomer(
                CustomerEntity(fullName = "Zayed Traders", phone = "0504445566"),
                openingBalance = 0.0,
                currencyCode = "SAR"
            ).getOrThrow()

            // Day -2: Debt 1500 to A, Payment 300 from A -> net outstanding A = 1200
            repo.recordDebt(custA, 1500.0, now - 2 * dayMillis, now - dayMillis, "Bulk Order", "", "SAR", null).getOrThrow()
            repo.recordPayment(custA, 300.0, now - 2 * dayMillis, "CASH", "P-1", "", "SAR", null).getOrThrow()
            // Day 0: Debt 800 to B -> net outstanding B = 800; total = 2000
            repo.recordDebt(custB, 800.0, now, null, "Hardware", "", "SAR", null).getOrThrow()

            val metrics = repo.dashboardMetricsFlow.first()
            val txs = repo.allTransactionsFlow.first()
            val customers = repo.customerSummariesFlow.first()

            val state7 = SummaryDashboardAnalytics.compute(
                metrics = metrics,
                transactions = txs,
                customers = customers,
                recentDaysWindow = 7,
                isArabic = false,
                nowMillis = now
            )

            assertEquals(7, state7.recentTransactionSeries.size)
            assertEquals(2000.0, state7.totalOutstandingDebts, 0.01)
            assertEquals(2, state7.activeDebtorsCount)
            assertEquals("Al-Futtaim Supplies", state7.topOutstandingDebtors.first().customerName)
            assertEquals(1200.0, state7.topOutstandingDebtors.first().outstandingBalance, 0.01)
            assertEquals(60.0, state7.topOutstandingDebtors.first().sharePercent, 0.1)

            assertEquals(2300.0, state7.recentPeriodDebts, 0.01)
            assertEquals(300.0, state7.recentPeriodPayments, 0.01)
            assertEquals(3, state7.recentPeriodTransactionCount)

            // Cumulative debt on final day matches total outstanding debts
            assertEquals(2000.0, state7.recentTransactionSeries.last().cumulativeOutstanding, 0.01)

            // Empty state check
            val emptyState = SummaryDashboardAnalytics.compute(
                metrics = DashboardMetrics(),
                transactions = emptyList(),
                customers = emptyList(),
                recentDaysWindow = 14,
                nowMillis = now
            )
            assertEquals(14, emptyState.recentTransactionSeries.size)
            assertEquals(0.0, emptyState.totalOutstandingDebts, 0.01)
            assertTrue(emptyState.topOutstandingDebtors.isEmpty())
            assertEquals(0, emptyState.recentPeriodTransactionCount)
        } finally {
            db.close()
        }
    }

    @Test
    fun `dashboard screen renders vico summary charts and switches between bar and line modes`() {
        val app = composeRule.activity.application as SmartLedgerApplication
        val repo = app.repository
        val now = System.currentTimeMillis()

        runBlocking {
            val custId = repo.addCustomer(
                CustomerEntity(fullName = "Riyadh Electronics", phone = "0557778899"),
                openingBalance = 0.0,
                currencyCode = "SAR"
            ).getOrThrow()
            repo.recordDebt(custId, 1800.0, now - 86_400_000L, null, "POS Devices", "", "SAR", null).getOrThrow()
            repo.recordPayment(custId, 500.0, now, "TRANSFER", "TRF-99", "", "SAR", null).getOrThrow()
        }

        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[MainViewModel::class.java]
        vm.unlockWithBiometric()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_dashboard").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("summary_dashboard_section"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("summary_dashboard_section"))
        composeRule.onNodeWithTag("summary_chart_style_bar").assertIsSelected()

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("summary_outstanding_debts_card"))
        composeRule.onNodeWithTag("summary_total_outstanding_value").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("summary_outstanding_debts_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("summary_selected_debtor_card").performScrollTo().assertIsDisplayed()

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("summary_recent_trends_card"))
        composeRule.onNodeWithTag("summary_recent_trends_chart").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("summary_selected_day_card").performScrollTo().assertIsDisplayed()

        // Switch recent window to 7D and 30D
        composeRule.onNodeWithTag("summary_window_7d_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("summary_window_7d_chip").assertIsSelected()

        composeRule.onNodeWithTag("summary_window_30d_chip").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("summary_window_30d_chip").assertIsSelected()

        // Switch Vico Summary Dashboard from Bar mode to Line mode
        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("summary_dashboard_section"))
        composeRule.onNodeWithTag("summary_chart_style_line").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("summary_chart_style_line").assertIsSelected()

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("summary_outstanding_debts_card"))
        composeRule.onNodeWithTag("summary_outstanding_debts_chart").performScrollTo().assertIsDisplayed()

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("summary_recent_trends_card"))
        composeRule.onNodeWithTag("summary_recent_trends_chart").performScrollTo().assertIsDisplayed()
    }
}
