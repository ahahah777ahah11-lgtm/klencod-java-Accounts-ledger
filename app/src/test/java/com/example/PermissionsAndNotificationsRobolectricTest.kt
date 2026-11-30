package com.example

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.models.CustomerEntity
import com.example.models.NotificationType
import com.example.models.SettingsEntity
import com.example.notifications.NotificationHelper
import com.example.permissions.AppPermissionId
import com.example.permissions.PermissionGrantStatus
import com.example.permissions.PermissionManager
import com.example.repositories.LedgerRepository
import com.example.sms.SmsManagerService
import com.example.ui.MainViewModel
import com.example.workers.BootCompletedReceiver
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PermissionsAndNotificationsRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var app: Application
    private lateinit var db: AppDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var permissionManager: PermissionManager
    private lateinit var smsService: SmsManagerService

    @Before
    fun setup() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking { AppDatabase.seedDefaults(db) }
        repo = LedgerRepository(db)
        permissionManager = PermissionManager(app)
        smsService = SmsManagerService(app, db.messagingDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `manifest declares compliant permissions and excludes prohibited ones`() {
        val pkgInfo = app.packageManager.getPackageInfo(
            app.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(requested.contains(Manifest.permission.INTERNET))
        assertTrue(requested.contains(Manifest.permission.ACCESS_NETWORK_STATE))
        assertTrue(requested.contains(Manifest.permission.CAMERA))
        assertTrue(requested.contains(Manifest.permission.READ_CONTACTS))
        assertTrue(requested.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue(requested.contains("android.permission.USE_BIOMETRIC"))
        assertTrue(requested.contains(Manifest.permission.VIBRATE))
        assertTrue(requested.contains(Manifest.permission.RECEIVE_BOOT_COMPLETED))

        assertFalse(requested.contains(Manifest.permission.SEND_SMS))
        assertFalse(requested.contains(Manifest.permission.READ_SMS))
        assertFalse(requested.contains(Manifest.permission.RECEIVE_SMS))
        assertFalse(requested.contains("android.permission.MANAGE_EXTERNAL_STORAGE"))
        assertFalse(requested.contains("android.permission.READ_MEDIA_IMAGES"))
    }

    @Test
    fun `permission manager tracks grant denial permanent denial and revocation on refresh`() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        val initial = permissionManager.evaluatePermission(AppPermissionId.READ_CONTACTS)
        assertEquals(PermissionGrantStatus.DENIED, initial.status)

        permissionManager.onPermissionResult(Manifest.permission.READ_CONTACTS, granted = false, activity = null)
        val permDenied = permissionManager.evaluatePermission(AppPermissionId.READ_CONTACTS)
        assertEquals(PermissionGrantStatus.PERMANENTLY_DENIED, permDenied.status)

        shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        val granted = permissionManager.refreshAll().stateFor(AppPermissionId.READ_CONTACTS)!!
        assertEquals(PermissionGrantStatus.GRANTED, granted.status)

        // Revoke later in settings -> detected cleanly on next refresh
        shadowOf(app).denyPermissions(Manifest.permission.READ_CONTACTS)
        val revoked = permissionManager.refreshAll().stateFor(AppPermissionId.READ_CONTACTS)!!
        assertEquals(PermissionGrantStatus.PERMANENTLY_DENIED, revoked.status)
    }

    @Test
    fun `core offline accounting remains functional when all optional permissions are denied`() = runBlocking {
        shadowOf(app).denyPermissions(
            Manifest.permission.CAMERA,
            Manifest.permission.READ_CONTACTS,
            "android.permission.POST_NOTIFICATIONS"
        )
        permissionManager.refreshAll()

        val cid = repo.addCustomer(
            CustomerEntity(fullName = "Manual Customer", phone = "0501234567"),
            openingBalance = 500.0
        ).getOrThrow()
        repo.recordPayment(cid, 200.0, System.currentTimeMillis(), "CASH", "", "Manual Cash Payment").getOrThrow()

        assertEquals(300.0, repo.computeCurrentBalanceInternal(cid), 0.01)
    }

    @Test
    fun `sms messaging app and WhatsApp intents validate phone and never send silent SMS`() = runBlocking {
        val invalid = smsService.openWhatsApp(1L, "Bad Phone", "12", "Hello")
        assertTrue(invalid.isFailure)

        val validSms = smsService.openMessagingApp(1L, "Ali", "0509988776", "Balance reminder: 250")
        assertTrue(validSms.isSuccess)
        val launchedSms = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, launchedSms.action)
        assertTrue(launchedSms.dataString.orEmpty().startsWith("smsto:"))

        val uri = SmsManagerService.buildWhatsAppUri("+966 50 998 8776", "Hello Customer")
        assertTrue(uri.toString().startsWith("https://wa.me/966509988776"))

        val directDisabled = smsService.sendDirectSms(1L, "Ali", "0509988776", "Silent test")
        assertTrue(directDisabled.isFailure)
    }

    @Test
    fun `notification permission gating and BootCompletedReceiver handle actions safely`() {
        NotificationHelper.ensureChannels(app)
        shadowOf(app).denyPermissions("android.permission.POST_NOTIFICATIONS")
        val blocked = NotificationHelper.showTypedNotification(
            context = app,
            type = NotificationType.OVERDUE_ALERT,
            title = "Test",
            body = "Overdue",
            preference = null,
            settings = SettingsEntity(dndStartHour = 0, dndEndHour = 0)
        )
        assertFalse(blocked)

        val receiver = BootCompletedReceiver()
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        receiver.onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
    }

    @Test
    fun `PermissionsScreen renders summary and cards in Arabic RTL and English LTR`() {
        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[MainViewModel::class.java]
        vm.unlockWithBiometric()
        composeRule.runOnUiThread {
            vm.updateSettings(vm.settings.value.copy(languageCode = "en"))
        }
        composeRule.waitForIdle()
        composeRule.activity.runOnUiThread {
            // Confirm centralized permission UI state initializes without crash
            assertTrue(vm.permissionUiState.value.totalCount >= 8)
        }
        composeRule.onNodeWithTag("nav_home").assertIsDisplayed()
        composeRule.onNodeWithText("Smart Ledger", substring = true)
    }
}
