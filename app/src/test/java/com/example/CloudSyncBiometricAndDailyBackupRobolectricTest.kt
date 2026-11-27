package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.backup.BackupManager
import com.example.cloud.BackupArchiveCodec
import com.example.cloud.CloudBackupSnapshot
import com.example.cloud.SyncedCustomer
import com.example.cloud.SyncedTransaction
import com.example.cloud.UserCloudProfile
import com.example.database.AppDatabase
import com.example.models.AccountType
import com.example.models.CustomerEntity
import com.example.models.ExpenseIncomeEntity
import com.example.models.InvoiceLineItem
import com.example.models.ProductEntity
import com.example.reports.AccountingStatementsEngine
import android.hardware.biometrics.BiometricManager
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.repositories.LedgerRepository
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import com.example.ui.MainViewModel
import com.example.ui.screens.AppLockOverlay
import com.example.ui.theme.SmartLedgerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudSyncBiometricAndDailyBackupRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var backupManager: BackupManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
        backupManager = BackupManager(context, db)
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "daily_backups").deleteRecursively()
    }

    @Test
    fun `cloud sync models produce rules-aligned maps and GZIP archive round-trips cleanly`() {
        val uid = "user_uid_123"
        val profile = UserCloudProfile(
            id = uid,
            userId = uid,
            email = "owner@example.com",
            displayName = "Owner Name",
            storeName = "Al-Noor Trading",
            lastSyncedDevice = "Pixel 9",
            customerCount = 5,
            transactionCount = 12,
            backupChecksum = "abc123checksum"
        )
        val profileCreate = profile.toCreateMap(uid)
        assertFalse(profileCreate.containsKey("id"))
        assertEquals(uid, profileCreate["userId"])
        assertTrue(profileCreate.containsKey("createdAt"))
        assertTrue(profileCreate.containsKey("updatedAt"))

        val profileUpdate = profile.toUpdateMap()
        assertFalse(profileUpdate.containsKey("id"))
        assertFalse(profileUpdate.containsKey("userId"))
        assertFalse(profileUpdate.containsKey("createdAt"))
        assertTrue(profileUpdate.containsKey("updatedAt"))

        val customerNoDue = SyncedCustomer(
            id = "cust_1",
            userId = uid,
            localId = 1L,
            accountNumber = "ACC-01",
            fullName = "Sami Ahmad",
            phone = "0501234567",
            dueDateMillis = null,
            optedOutSms = true
        )
        val custCreate = customerNoDue.toCreateMap(uid)
        assertFalse(custCreate.containsKey("id"))
        assertFalse(custCreate.containsKey("dueDateMillis"))
        assertEquals(true, custCreate["optedOutSms"])

        val txMap = SyncedTransaction(
            id = "tx_9",
            userId = uid,
            localId = 9L,
            customerLocalId = 1L,
            customerName = "Sami Ahmad",
            type = "UNKNOWN_CUSTOM",
            amount = -50.0,
            balanceAfter = 100.0
        ).toCreateMap(uid)
        assertFalse(txMap.containsKey("id"))
        assertEquals("DEBT", txMap["type"])
        assertEquals(0.0, txMap["amount"] as Double, 0.001)

        val snapshotMap = CloudBackupSnapshot(
            id = "latest",
            userId = uid,
            deviceName = "Pixel",
            checksumSha256 = "0123456789abcdef",
            archiveData = BackupArchiveCodec.compressToGzipBase64("""{"hello":"smart-ledger"}""")
        ).toCreateMap(uid)
        assertEquals("GZIP_BASE64", snapshotMap["archiveFormat"])
        val decoded = BackupArchiveCodec.decompressFromGzipBase64(snapshotMap["archiveData"] as String)
        assertEquals("""{"hello":"smart-ledger"}""", decoded)
    }

    @Test
    fun `daily local backup enforces 7-file retention, verifies SHA-256 checksum, and restores data`() = runBlocking {
        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Daily Snapshot Client", phone = "0550001122"),
            openingBalance = 350.0
        ).getOrThrow()
        assertTrue(cid > 0L)

        // Seed 9 synthetic old snapshots so saving a fresh daily snapshot enforces <= 7 retained files
        val dir = File(context.filesDir, "daily_backups").apply { mkdirs() }
        val baseTime = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(15)
        repeat(9) { idx ->
            val f = File(dir, "SmartLedger-daily-old-$idx.json")
            f.writeText("""{"old":$idx}""")
            f.setLastModified(baseTime + idx * 10_000L)
        }

        val savedFile = backupManager.saveDailyLocalBackup(maxRetainedFiles = 7).getOrThrow()
        assertTrue(savedFile.exists())
        val remaining = backupManager.listDailyLocalBackups()
        assertTrue("Expected <= 7 retained daily backups, was ${remaining.size}", remaining.size <= 7)
        assertTrue(remaining.any { it.name == savedFile.name })

        val preview = backupManager.inspectBackupFile(savedFile).getOrThrow()
        assertTrue(preview.isChecksumValid)
        assertEquals(1, preview.customerCount)

        // Wipe DB safely (respecting foreign keys) and restore from inspected daily snapshot
        db.clearAllTables()
        assertEquals(0, db.customerDao().getAllCustomersOnce().size)

        val restoreResult = backupManager.restoreFromPreview(preview)
        assertTrue(restoreResult.success)
        assertEquals(1, restoreResult.customersRestored)
        assertEquals("Daily Snapshot Client", db.customerDao().getAllCustomersOnce().first().fullName)
    }

    @Test
    fun `standalone biometric security lock and sensitive preference toggle work cleanly`() = runBlocking {
        val app = context as Application
        val vm = MainViewModel(app)

        vm.configureSecurityLock(
            pinEnabled = false,
            newPin = null,
            biometricEnabled = true,
            requireBiometricSensitive = true
        )

        withTimeout(5_000) {
            while (!vm.settings.value.biometricLockEnabled || !vm.syncPreferences.value.requireBiometricForSensitiveActions) {
                shadowOf(Looper.getMainLooper()).idle()
                kotlinx.coroutines.delay(25)
            }
        }
        assertTrue(vm.settings.value.biometricLockEnabled)
        assertFalse(vm.settings.value.pinLockEnabled)
        assertTrue(vm.syncPreferences.value.requireBiometricForSensitiveActions)

        vm.lockAppNow()
        assertTrue(vm.isAppLocked.value)

        vm.unlockWithBiometric()
        assertFalse(vm.isAppLocked.value)

        val bioStatus = BiometricAuthHelper.checkBiometricStatus(context)
        assertTrue(BiometricCapabilityStatus.entries.contains(bioStatus))
        assertTrue(BiometricAuthHelper.statusLabel(bioStatus, isArabic = false).isNotBlank())
        assertTrue(BiometricAuthHelper.statusLabel(bioStatus, isArabic = true).isNotBlank())
    }

    @Test
    fun `biometric launch lock engages automatically when biometrics available and unlocks via biometric callback`() = runBlocking {
        val sysBioManager = context.getSystemService(BiometricManager::class.java)!!
        val shadowBio = Shadow.extract<ShadowBiometricManager>(sysBioManager)
        shadowBio.setCanAuthenticate(true)

        val app = context as Application
        val vm = MainViewModel(app)

        // Biometrics are enabled by default and hardware reports available -> locked immediately on launch
        assertTrue(vm.isBiometricAvailable())
        assertTrue(vm.isAppLocked.value)

        // Unlocking via biometric callback clears launch lock
        vm.unlockWithBiometric()
        assertFalse(vm.isAppLocked.value)

        // Backgrounding for >= 1.5s re-locks on return to foreground
        vm.onAppMovedToBackground(10_000L)
        vm.onAppReturnedToForeground(12_000L)
        assertTrue(vm.isAppLocked.value)

        // Suppressing background lock (e.g., during receipt camera or Drive consent) skips re-lock
        vm.unlockWithBiometric()
        vm.suppressNextBackgroundLock()
        vm.onAppMovedToBackground(20_000L)
        vm.onAppReturnedToForeground(25_000L)
        assertFalse(vm.isAppLocked.value)

        shadowBio.setCanAuthenticate(false)
    }

    @Test
    fun `app lock overlay auto-triggers biometric prompt on launch and exposes unlock button`() {
        var biometricRequests = 0
        composeRule.setContent {
            SmartLedgerTheme {
                AppLockOverlay(
                    biometricEnabled = true,
                    pinEnabled = false,
                    onVerifyPin = { false },
                    onBiometricRequest = { biometricRequests++ }
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(1, biometricRequests)
        composeRule.onNodeWithTag("app_lock_biometric_button").assertIsDisplayed()
        composeRule.onNodeWithTag("app_lock_biometric_button").performClick()
        assertEquals(2, biometricRequests)
    }

    @Test
    fun `complete accounting engine computes cash flow, journal entries, chart of accounts, and VAT summary`() = runBlocking {
        val now = System.currentTimeMillis()
        val accounts = repo.accountsWithBalancesFlow.first()
        val cashAcc = accounts.first { it.account.type == AccountType.CASH.name }.account
        repo.saveAccount(cashAcc.copy(initialBalance = 1000.0))

        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Tax Client", phone = "0507778899"),
            openingBalance = 0.0
        ).getOrThrow()
        val prodId = repo.saveProduct(
            ProductEntity(name = "Scanner Pro", sku = "SC-1", costPrice = 100.0, sellPrice = 200.0, stockQuantity = 5.0)
        )

        // Invoice: subtotal 400, tax 60 (15% VAT), paid 200
        repo.createInvoice(
            customerId = cid,
            customerName = "Tax Client",
            items = listOf(InvoiceLineItem(productId = prodId, name = "Scanner Pro", quantity = 2.0, unitPrice = 200.0)),
            discount = 0.0,
            tax = 60.0,
            paidAmount = 200.0,
            currencyCode = "SAR",
            dueDateMillis = null,
            notes = "VAT Invoice",
            accountId = cashAcc.id
        ).getOrThrow()

        repo.saveExpenseIncome(
            ExpenseIncomeEntity(
                type = "EXPENSE",
                category = "Utilities",
                amount = 50.0,
                accountId = cashAcc.id,
                dateMillis = now,
                title = "Electricity Bill"
            )
        ).getOrThrow()

        val state = AccountingStatementsEngine.compute(
            customers = repo.getAllCustomerSummariesOnce(now),
            accounts = repo.accountsWithBalancesFlow.first(),
            transactions = db.accountingDao().getAllTransactionsOnce(),
            invoices = db.operationsDao().getAllInvoicesOnce(),
            vouchers = db.operationsDao().getAllVouchersOnce(),
            expensesIncome = db.operationsDao().getAllExpensesIncomeOnce(),
            products = db.operationsDao().getAllProductsOnce(),
            inventoryMovements = db.operationsDao().getAllInventoryMovementsOnce(),
            nowMillis = now
        )

        // Cash flow: 200 collected - 50 paid = +150 net operating cash flow
        assertEquals(200.0, state.cashFlow.totalOperatingInflows, 0.01)
        assertEquals(50.0, state.cashFlow.operatingExpensesOutflow, 0.01)
        assertEquals(150.0, state.cashFlow.netOperatingCashFlow, 0.01)
        assertEquals(1150.0, state.cashFlow.endingCashAndBank, 0.01)

        // Double-entry Journal & Chart of Accounts populated
        assertTrue(state.journalEntries.isNotEmpty())
        assertTrue(state.journalEntries.any { it.description.contains("Utilities") || it.description.contains("Electricity") })
        assertTrue(state.chartOfAccounts.any { it.code == "1100" })
        assertTrue(state.chartOfAccounts.any { it.code == "2100" })

        // VAT summary check
        assertEquals(1, state.taxSummary.invoiceCountWithTax)
        assertEquals(400.0, state.taxSummary.grossTaxableSales, 0.01)
        assertEquals(60.0, state.taxSummary.taxCollected, 0.01)
        assertNotNull(state.balanceSheet)
    }
}
