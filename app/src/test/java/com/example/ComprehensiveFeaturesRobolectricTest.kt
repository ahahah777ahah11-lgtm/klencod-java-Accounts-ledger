package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.cloud.GoogleAuthHelper
import com.example.database.AppDatabase
import com.example.models.AccountType
import com.example.models.CustomerEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.InvoiceLineItem
import com.example.models.NotificationType
import com.example.models.PaymentMethod
import com.example.repositories.LedgerRepository
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComprehensiveFeaturesRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun withInMemoryRepo(block: suspend (AppDatabase, LedgerRepository) -> Unit) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AppDatabase.seedDefaults(db)
            val repo = LedgerRepository(db)
            block(db, repo)
        } finally {
            db.close()
        }
    }

    @Test
    fun `migration 2 to 3 creates category_budgets and recurring_invoices tables cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "migration_2_3_test.db").apply {
            if (exists()) delete()
        }
        try {
            val helper = FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context)
                    .name(dbFile.absolutePath)
                    .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            db.execSQL("CREATE TABLE IF NOT EXISTS dummy_v2 (id INTEGER PRIMARY KEY)")
                        }

                        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                    })
                    .build()
            )
            val v2Db = helper.writableDatabase
            AppDatabase.MIGRATION_2_3.migrate(v2Db)

            v2Db.query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('category_budgets','recurring_invoices')").use { cursor ->
                val names = mutableSetOf<String>()
                while (cursor.moveToNext()) names.add(cursor.getString(0))
                assertTrue(names.contains("category_budgets"))
                assertTrue(names.contains("recurring_invoices"))
            }
            v2Db.close()
            helper.close()
        } finally {
            dbFile.delete()
        }
    }

    @Test
    fun `category spending limits trigger warning and exceeded alerts with monthly deduplication`() = withInMemoryRepo { db, repo ->
        repo.saveCategoryBudget(
            categoryName = "Utilities",
            monthlyLimit = 1000.0,
            warningThresholdPct = 80
        ).getOrThrow()

        val now = System.currentTimeMillis()
        // 500 / 1000 = 50% -> below warning threshold
        val res50 = repo.saveExpenseIncomeWithBudgetCheck(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Utilities",
                amount = 500.0,
                dateMillis = now,
                title = "Water Bill"
            )
        ).getOrThrow()
        assertNull(res50.second)

        // +350 -> 850 / 1000 = 85% -> triggers WARNING
        val res85 = repo.saveExpenseIncomeWithBudgetCheck(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Utilities",
                amount = 350.0,
                dateMillis = now,
                title = "Internet Bill"
            )
        ).getOrThrow()
        assertNotNull(res85.second)
        assertEquals(NotificationType.BUDGET_WARNING, res85.second!!.notificationType)

        // +50 -> 900 / 1000 = 90% -> still WARNING in same month, should NOT re-alert
        val res90 = repo.saveExpenseIncomeWithBudgetCheck(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Utilities",
                amount = 50.0,
                dateMillis = now,
                title = "Extra Fee"
            )
        ).getOrThrow()
        assertNull(res90.second)

        // +200 -> 1100 / 1000 = 110% -> escalates to EXCEEDED
        val res110 = repo.saveExpenseIncomeWithBudgetCheck(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Utilities",
                amount = 200.0,
                dateMillis = now,
                title = "Power Bill"
            )
        ).getOrThrow()
        assertNotNull(res110.second)
        assertEquals(NotificationType.BUDGET_EXCEEDED, res110.second!!.notificationType)

        val notifications = db.systemDao().observeNotifications().first()
        assertEquals(1, notifications.count { it.type == NotificationType.BUDGET_WARNING.name })
        assertEquals(1, notifications.count { it.type == NotificationType.BUDGET_EXCEEDED.name })
    }

    @Test
    fun `recurring monthly invoices clamp day 31 in February and prevent duplicate monthly generation`() = withInMemoryRepo { db, repo ->
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Monthly Rent Client", phone = "0554443322"),
            openingBalance = 0.0
        ).getOrThrow()

        repo.saveRecurringInvoice(
            title = "Monthly Retainer",
            customerId = cid,
            customerName = "Monthly Rent Client",
            dayOfMonth = 31,
            items = listOf(InvoiceLineItem(name = "Consulting Retainer", quantity = 1.0, unitPrice = 750.0)),
            discount = 0.0,
            tax = 0.0,
            notes = "Auto billed end of month",
            currencyCode = "SAR"
        ).getOrThrow()

        // Feb 28, 2025 -> day 31 clamps to 28, so it MUST fire on Feb 28!
        val feb28 = Calendar.getInstance().apply {
            set(2025, Calendar.FEBRUARY, 28, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val firstRunIds = repo.processDueRecurringInvoices(feb28)
        assertEquals(1, firstRunIds.size)

        // Second run same month -> MUST NOT generate a duplicate
        val duplicateRunIds = repo.processDueRecurringInvoices(feb28)
        assertTrue(duplicateRunIds.isEmpty())

        val invoices = db.operationsDao().getAllInvoicesOnce()
        assertEquals(1, invoices.size)
        assertEquals(750.0, invoices.first().totalAmount, 0.01)

        val recurring = db.operationsDao().getAllRecurringInvoicesOnce().first()
        assertEquals("2025-02", recurring.lastGeneratedMonthKey)

        val notifications = db.systemDao().observeNotifications().first()
        assertEquals(1, notifications.count { it.type == NotificationType.RECURRING_INVOICE.name })
    }

    @Test
    fun `recordPayment with receipt bond and direct customer receipt voucher avoid double-counting`() = withInMemoryRepo { db, repo ->
        val cashAcc = repo.accountsWithBalancesFlow.first().first { it.account.type == AccountType.CASH.name }.account
        repo.saveAccount(cashAcc.copy(initialBalance = 1000.0))

        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Bond Client", phone = "0508889999"),
            openingBalance = 500.0
        ).getOrThrow()

        // Payment 200 WITH linked receipt bond -> customer balance 300, cash 1200, 1 receipt voucher
        repo.recordPayment(
            customerId = cid,
            amount = 200.0,
            dateMillis = System.currentTimeMillis(),
            paymentMethod = PaymentMethod.CASH.name,
            referenceNumber = "PAY-BOND-1",
            notes = "Partial payment",
            currencyCode = "SAR",
            accountId = cashAcc.id,
            issueReceiptBond = true
        ).getOrThrow()

        val afterBondSummary = repo.getAllCustomerSummariesOnce().first { it.customer.id == cid }
        assertEquals(300.0, afterBondSummary.currentBalance, 0.01)
        val cashAfterBond = repo.accountsWithBalancesFlow.first().first { it.account.id == cashAcc.id }.currentBalance
        assertEquals(1200.0, cashAfterBond, 0.01)
        assertEquals(1, db.operationsDao().getAllVouchersOnce().size)

        // Direct customer RECEIPT voucher 400 when allowCreditBalances = false -> rejected (300 < 400)
        val creditRejected = repo.createVoucher(
            type = "RECEIPT",
            partyName = "Bond Client",
            customerId = cid,
            accountId = cashAcc.id,
            amount = 400.0,
            currencyCode = "SAR",
            paymentMethod = PaymentMethod.CASH.name,
            description = "Over receipt test",
            notes = ""
        )
        assertTrue(creditRejected.isFailure)

        // Direct customer RECEIPT voucher 150 -> accepted, customer balance 150, cash 1350
        repo.createVoucher(
            type = "RECEIPT",
            partyName = "Bond Client",
            customerId = cid,
            accountId = cashAcc.id,
            amount = 150.0,
            currencyCode = "SAR",
            paymentMethod = PaymentMethod.CASH.name,
            description = "Direct receipt bond",
            notes = ""
        ).getOrThrow()

        assertEquals(150.0, repo.getAllCustomerSummariesOnce().first { it.customer.id == cid }.currentBalance, 0.01)
        val cashAfterDirectVoucher = repo.accountsWithBalancesFlow.first().first { it.account.id == cashAcc.id }.currentBalance
        assertEquals(1350.0, cashAfterDirectVoucher, 0.01)
    }

    @Test
    fun `google auth error formatter detects UNREGISTERED_ON_API_CONSOLE and formats package and sha1 safely`() {
        val appContext = ApplicationProvider.getApplicationContext<Application>()
        val apiEx = ApiException(Status(8, "Unknown error [8]:8 ,[status=UNREGISTERED_ON_API_CONSOLE]"))
        assertTrue(GoogleAuthHelper.isUnregisteredApiConsoleError(apiEx))

        val formattedEn = GoogleAuthHelper.formatGoogleAuthError(appContext, apiEx, isArabic = false)
        assertTrue(formattedEn.contains(appContext.packageName))
        assertTrue(formattedEn.contains("SHA-1"))

        val formattedAr = GoogleAuthHelper.formatGoogleAuthError(appContext, apiEx, isArabic = true)
        assertTrue(formattedAr.contains(appContext.packageName))
        assertTrue(formattedAr.contains("SHA-1"))

        assertFalse(GoogleAuthHelper.isUnregisteredApiConsoleError(IllegalStateException("Network timeout")))
    }

    @Test
    fun `compose UI verifies customer invoice and receipt actions, customer search, recurring form, dashboard charts, and settings controls`() {
        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[com.example.ui.MainViewModel::class.java]
        vm.unlockWithBiometric()
        composeRule.waitForIdle()

        // 1. Dashboard shows Daily Backup card & Vico Monthly Trends chart
        composeRule.onNodeWithTag("nav_dashboard").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_period_6m_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_daily_backup_card").assertIsDisplayed()

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("monthly_trends_chart_card"))
        composeRule.onNodeWithTag("monthly_trends_chart_card").assertIsDisplayed()

        // 2. Create customer -> CustomerDetailsScreen exposes Invoice & Receipt Bond actions
        composeRule.onNodeWithTag("nav_customers").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("fab_add_customer"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("fab_add_customer").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("customer_name_input"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("customer_name_input").performScrollTo().performTextInput("Nadia Commerce")
        composeRule.onNodeWithTag("customer_phone_input").performScrollTo().performTextInput("0551239876")
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("save_customer_button"))
        composeRule.onNodeWithTag("save_customer_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 8_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("detail_create_invoice_btn"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("detail_create_invoice_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("detail_receipt_bond_btn").performScrollTo().assertIsDisplayed()

        // Allow "Customer saved" snackbar at bottom of viewport to dismiss before tapping button behind it
        composeRule.mainClock.advanceTimeBy(4_500)
        composeRule.waitForIdle()

        // 3. Open Create Invoice from Customer Details -> CustomerSelector search dialog + Recurring Invoices UI
        composeRule.onNodeWithTag("detail_create_invoice_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        try {
            composeRule.waitUntil(timeoutMillis = 5_000) {
                Thread.sleep(25)
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodes(hasTestTag("recurring_invoices_toggle_btn"))
                    .fetchSemanticsNodes().isNotEmpty()
            }
        } catch (t: Throwable) {
            throw AssertionError("Failed to navigate to InvoicesScreen. Tree:\n" + composeRule.onRoot().printToString(), t)
        }

        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("customer_selector_field"))
        composeRule.onNodeWithTag("customer_selector_field").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("customer_selector_search_input"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("customer_selector_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_selector_search_input").performTextInput("Nadia")
        composeRule.waitForIdle()
        val dialogCustomerMatcher = hasText("Nadia Commerce", substring = true) and !hasTestTag("customer_selector_field")
        composeRule.onNode(dialogCustomerMatcher).assertIsDisplayed()
        composeRule.onNode(dialogCustomerMatcher).performClick()
        composeRule.waitForIdle()

        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("recurring_invoices_toggle_btn"))
        composeRule.onNodeWithTag("recurring_invoices_toggle_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("recurring_title_input"))
        composeRule.onNodeWithTag("recurring_title_input").performScrollTo().assertIsDisplayed()
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("recurring_day_input"))
        composeRule.onNodeWithTag("recurring_day_input").performScrollTo().assertIsDisplayed()
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("save_recurring_invoice_btn"))
        composeRule.onNodeWithTag("save_recurring_invoice_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("run_recurring_now_btn"))
        composeRule.onNodeWithTag("run_recurring_now_btn").performScrollTo().assertIsDisplayed()

        // 4. Settings exposes Dashboard Biometric lock toggle & Category Spending Limits card
        composeRule.onNodeWithTag("nav_more").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("more_sms_hub"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("more_settings"))
        composeRule.onNodeWithTag("more_settings").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("more_settings")).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodes(verticalScroller).fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("settings_dashboard_biometric_switch"))
        composeRule.onNodeWithTag("settings_dashboard_biometric_switch").performScrollTo().assertIsDisplayed()

        composeRule.onNode(verticalScroller)
            .performScrollToNode(hasTestTag("category_budget_settings_card"))
        composeRule.onNodeWithTag("category_budget_settings_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `ml kit receipt ocr prefill opens new invoice form and populates merchant, date, and total`() {
        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[com.example.ui.MainViewModel::class.java]
        vm.unlockWithBiometric()
        composeRule.waitForIdle()

        // Navigate to Invoices via Home shortcut
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("home_invoices"))
        composeRule.onNodeWithTag("home_invoices").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("invoice_new_toggle_btn"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Open New Invoice form and verify receipt camera/gallery scan buttons are visible
        composeRule.onNodeWithTag("invoice_new_toggle_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("invoice_scan_receipt_camera_btn"))
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("invoice_scan_receipt_camera_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("invoice_scan_receipt_gallery_btn").performScrollTo().assertIsDisplayed()

        // Run ML Kit structured receipt parser on sample receipt text and populate draft via ViewModel
        val parsed = vm.ocrModule.structureRecognizedText(
            rawText = """
                FRESH MARKET BAKERY
                Receipt #: RM-209
                Date: 2026-11-22
                Grand Total: SAR 195.75
            """.trimIndent(),
            sourceName = "bakery_receipt.jpg"
        )
        vm.prepareNewInvoiceFromOcr(parsed.invoice, parsed.confidenceNotes)

        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodes(hasTestTag("invoice_ocr_prefill_banner"))
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("invoice_ocr_prefill_banner"))
        composeRule.onNodeWithTag("invoice_ocr_prefill_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("invoice_merchant_name_input"))
        composeRule.onNodeWithTag("invoice_merchant_name_input").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasTestTag("invoice_merchant_name_input") and hasText("FRESH MARKET BAKERY", substring = true))
            .assertIsDisplayed()
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("invoice_save_button"))
        composeRule.onNodeWithTag("invoice_save_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            vm.invoices.value.any { it.customerName == "FRESH MARKET BAKERY" && kotlin.math.abs(it.totalAmount - 195.75) < 0.01 }
        }
    }
}
