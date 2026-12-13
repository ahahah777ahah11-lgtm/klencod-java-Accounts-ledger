package com.example

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.ai.configureAppCheck
import com.example.notifications.NotificationHelper
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import com.example.ui.MainViewModel
import com.example.ui.components.LedgerCard
import com.example.ui.components.LedgerTopBar
import com.example.ui.components.PrimaryActionButton
import com.example.ui.navigation.*
import com.example.ui.screens.*
import com.example.ui.theme.LocalAppIcons
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.SmartLedgerTheme
import com.example.utils.ArabicStrings
import com.example.utils.EnglishStrings
import com.example.utils.LocalAppStrings

class MainActivity : FragmentActivity() {
    private val pendingDeepLinkState = mutableStateOf<Pair<String, Long>?>(null)
    private var mainVm: MainViewModel? = null
    private var isBiometricPromptActive: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        extractDeepLink(intent)
        setContent {
            val vm: MainViewModel = viewModel()
            mainVm = vm
            SmartLedgerAppRoot(
                vm = vm,
                pendingDeepLink = pendingDeepLinkState.value,
                onDeepLinkConsumed = { pendingDeepLinkState.value = null },
                onRequestBiometricUnlock = { isArabic ->
                    triggerBiometricUnlock(vm, isArabic)
                },
                onVerifySensitiveAction = { isArabic, subtitle, forcePrompt, onVerified ->
                    verifySensitiveAction(vm, isArabic, subtitle, forcePrompt, onVerified)
                }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        if (!isBiometricPromptActive) {
            mainVm?.onAppReturnedToForeground(SystemClock.elapsedRealtime())
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isBiometricPromptActive) {
            mainVm?.onAppMovedToBackground(SystemClock.elapsedRealtime())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractDeepLink(intent)
    }

    private fun extractDeepLink(intent: Intent?) {
        val route = intent?.getStringExtra(NotificationHelper.EXTRA_TARGET_ROUTE).orEmpty()
        if (route.isNotBlank()) {
            val targetId = intent?.getLongExtra(NotificationHelper.EXTRA_TARGET_ID, -1L) ?: -1L
            pendingDeepLinkState.value = route to targetId
        }
    }

    private fun triggerBiometricUnlock(vm: MainViewModel, isArabic: Boolean) {
        if (isBiometricPromptActive) return
        val status = BiometricAuthHelper.checkBiometricStatus(this)
        if (status != BiometricCapabilityStatus.AVAILABLE) {
            vm.postMessage(BiometricAuthHelper.statusLabel(status, isArabic))
            return
        }
        val settings = vm.settings.value
        val hasPin = settings.pinLockEnabled && settings.pinCodeHash.isNotBlank()
        isBiometricPromptActive = true
        BiometricAuthHelper.showBiometricPrompt(
            activity = this,
            title = if (isArabic) "فتح دفتر الحسابات الذكي" else "Unlock Smart Ledger",
            subtitle = if (isArabic) "تحقق بالبصمة أو التعرف على الوجه للوصول للسجلات المالية" else "Authenticate with fingerprint or face unlock to access financial records",
            negativeButtonText = if (hasPin) (if (isArabic) "استخدام رمز PIN" else "Use PIN") else null,
            allowDeviceCredentialFallback = !hasPin,
            onSuccess = {
                isBiometricPromptActive = false
                vm.unlockWithBiometric()
            },
            onError = { _, err ->
                isBiometricPromptActive = false
                if (err.isNotBlank()) vm.postMessage(err)
            }
        )
    }

    private fun verifySensitiveAction(
        vm: MainViewModel,
        isArabic: Boolean,
        subtitle: String,
        forcePrompt: Boolean = false,
        onVerified: () -> Unit
    ) {
        val requireGate = forcePrompt ||
            vm.syncPreferences.value.requireBiometricForSensitiveActions ||
            vm.settings.value.biometricLockEnabled
        if (!requireGate) {
            onVerified()
            return
        }
        val status = BiometricAuthHelper.checkBiometricStatus(this)
        if (status != BiometricCapabilityStatus.AVAILABLE) {
            if (forcePrompt) {
                vm.postMessage(BiometricAuthHelper.statusLabel(status, isArabic))
            }
            onVerified()
            return
        }
        isBiometricPromptActive = true
        BiometricAuthHelper.showBiometricPrompt(
            activity = this,
            title = if (isArabic) "التحقق الأمني للعملية" else "Security Verification",
            subtitle = subtitle,
            negativeButtonText = if (isArabic) "إلغاء" else "Cancel",
            allowDeviceCredentialFallback = true,
            onSuccess = {
                isBiometricPromptActive = false
                onVerified()
            },
            onError = { _, err ->
                isBiometricPromptActive = false
                if (err.isNotBlank()) vm.postMessage(err)
            }
        )
    }
}

private data class BottomTabItem(
    val route: Any,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@Composable
fun SmartLedgerAppRoot(
    vm: MainViewModel,
    pendingDeepLink: Pair<String, Long>? = null,
    onDeepLinkConsumed: () -> Unit = {},
    onRequestBiometricUnlock: (Boolean) -> Unit = {},
    onVerifySensitiveAction: (Boolean, String, Boolean, () -> Unit) -> Unit = { _, _, _, action -> action() }
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val syncPrefs by vm.syncPreferences.collectAsStateWithLifecycle()
    val uiMessage by vm.uiMessage.collectAsStateWithLifecycle()
    val isAppLocked by vm.isAppLocked.collectAsStateWithLifecycle()
    val unreadNotifications by vm.unreadNotificationCount.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var dashboardUnlocked by remember { mutableStateOf(false) }

    val isArabic = settings.languageCode != "en"
    val appStrings = if (isArabic) ArabicStrings else EnglishStrings
    val layoutDirection = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    LaunchedEffect(uiMessage) {
        val msg = uiMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.consumeMessage()
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalAppStrings provides appStrings
    ) {
        SmartLedgerTheme(settings = settings) {
            val appIcons = LocalAppIcons.current
            val semantic = LocalLedgerColors.current
            val navController = rememberNavController()
            val backStackEntry by navController.currentBackStackEntryAsState()
            val destination = backStackEntry?.destination
            var scannedBarcode by remember { mutableStateOf<String?>(null) }

            fun navigateTo(route: Any) {
                navController.navigate(route) {
                    launchSingleTop = true
                }
            }

            fun navigateTab(route: Any) {
                navController.navigate(route) {
                    popUpTo<HomeRoute> { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            LaunchedEffect(pendingDeepLink, isAppLocked) {
                if (pendingDeepLink != null && !isAppLocked) {
                    val (targetRoute, targetId) = pendingDeepLink
                    when (targetRoute) {
                        "CUSTOMER_DETAILS" -> if (targetId > 0) navigateTo(CustomerDetailsRoute(targetId))
                        "REMINDERS" -> navigateTo(RemindersCenterRoute)
                        "OVERDUE" -> navigateTo(OverdueDebtsRoute)
                        "TRANSFERS" -> navigateTo(TransfersRoute)
                        "BATCH_SMS" -> navigateTo(BatchSmsRoute(targetId))
                        "SMS_HUB" -> navigateTo(SmsHubRoute)
                        "BACKUP" -> navigateTo(BackupRestoreRoute)
                        "CLOUD_SYNC" -> navigateTo(CloudSyncRoute)
                        "IMPORT_LOGS" -> navigateTo(ImportLogsRoute)
                        "NOTIFICATIONS" -> navigateTo(NotificationsCenterRoute)
                    }
                    onDeepLinkConsumed()
                }
            }

            val topTabs = listOf(
                BottomTabItem(HomeRoute, appStrings.home, appIcons.home, "nav_home"),
                BottomTabItem(DashboardRoute, appStrings.dashboard, appIcons.dashboard, "nav_dashboard"),
                BottomTabItem(CustomersRoute, appStrings.customers, appIcons.customers, "nav_customers"),
                BottomTabItem(OperationsHubRoute, appStrings.operations, appIcons.operations, "nav_operations"),
                BottomTabItem(MoreHubRoute, appStrings.more, appIcons.more, "nav_more")
            )

            val isTopLevel = destination == null ||
                destination.hasRoute<HomeRoute>() ||
                destination.hasRoute<DashboardRoute>() ||
                destination.hasRoute<CustomersRoute>() ||
                destination.hasRoute<OperationsHubRoute>() ||
                destination.hasRoute<MoreHubRoute>()

            val screenTitle = when {
                destination == null || destination.hasRoute<HomeRoute>() -> settings.storeName.ifBlank { appStrings.appTitle }
                destination.hasRoute<DashboardRoute>() -> appStrings.dashboard
                destination.hasRoute<CustomersRoute>() -> appStrings.customers
                destination.hasRoute<CustomerGroupsRoute>() -> appStrings.customerGroups
                destination.hasRoute<AddCustomerRoute>() -> appStrings.addCustomer
                destination.hasRoute<EditCustomerRoute>() -> appStrings.editCustomer
                destination.hasRoute<CustomerDetailsRoute>() -> appStrings.customers
                destination.hasRoute<RecordDebtRoute>() -> appStrings.recordDebt
                destination.hasRoute<RecordPaymentRoute>() -> appStrings.recordPayment
                destination.hasRoute<TransactionsRoute>() -> appStrings.transactionHistory
                destination.hasRoute<CustomerBalancesRoute>() -> appStrings.customerBalances
                destination.hasRoute<OverdueDebtsRoute>() -> appStrings.overdueDebts
                destination.hasRoute<RemindersCenterRoute>() -> appStrings.remindersCenter
                destination.hasRoute<SmsSingleRoute>() -> appStrings.sendSms
                destination.hasRoute<SmsBulkRoute>() -> appStrings.bulkSms
                destination.hasRoute<BatchSmsRoute>() -> appStrings.batchSms
                destination.hasRoute<SmsHubRoute>() -> appStrings.smsHub
                destination.hasRoute<TransfersRoute>() -> appStrings.incomingTransfers
                destination.hasRoute<InvoicesRoute>() -> appStrings.invoices
                destination.hasRoute<VouchersRoute>() -> appStrings.vouchers
                destination.hasRoute<AccountsRoute>() -> appStrings.accounts
                destination.hasRoute<SuppliersRoute>() -> appStrings.suppliers
                destination.hasRoute<ProductsRoute>() -> appStrings.enterItems
                destination.hasRoute<ItemsExcelImportRoute>() -> appStrings.itemsExcelImport
                destination.hasRoute<InventoryRoute>() -> appStrings.inventory
                destination.hasRoute<CurrenciesRoute>() -> appStrings.currencies
                destination.hasRoute<ExpensesIncomeRoute>() -> appStrings.expensesIncome
                destination.hasRoute<ReportsRoute>() -> appStrings.reports
                destination.hasRoute<AccountingStatementsRoute>() -> appStrings.accountingStatements
                destination.hasRoute<AccountStatementRoute>() -> appStrings.accountStatements
                destination.hasRoute<DbImportRoute>() -> appStrings.dbImport
                destination.hasRoute<ExcelCsvImportRoute>() -> appStrings.excelCsvImport
                destination.hasRoute<OcrScannerRoute>() -> appStrings.ocrScanner
                destination.hasRoute<DataExportRoute>() -> appStrings.dataExport
                destination.hasRoute<BackupRestoreRoute>() -> appStrings.backupRestore
                destination.hasRoute<CloudSyncRoute>() -> appStrings.cloudSync
                destination.hasRoute<SettingsRoute>() -> appStrings.settings
                destination.hasRoute<AppearanceCustomizerRoute>() -> appStrings.appearanceCustomizer
                destination.hasRoute<PermissionsRoute>() -> appStrings.permissionsManager
                destination.hasRoute<NotificationsCenterRoute>() -> appStrings.notificationsCenter
                destination.hasRoute<GlobalSearchRoute>() -> appStrings.globalSearch
                destination.hasRoute<SmsTemplatesRoute>() -> appStrings.smsTemplates
                destination.hasRoute<ImportLogsRoute>() -> appStrings.importLogs
                destination.hasRoute<OperationsHubRoute>() -> appStrings.operations
                destination.hasRoute<MoreHubRoute>() -> appStrings.more
                else -> appStrings.appTitle
            }

            Box(modifier = Modifier.fillMaxSize()) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            LedgerTopBar(
                                title = screenTitle,
                                canNavigateBack = !isTopLevel,
                                onBack = { navController.popBackStack() },
                                actions = {
                                    if ((settings.pinLockEnabled && settings.pinCodeHash.isNotBlank()) || settings.biometricLockEnabled) {
                                        IconButton(
                                            onClick = {
                                                dashboardUnlocked = false
                                                vm.lockAppNow()
                                            },
                                            modifier = Modifier.testTag("top_bar_lock_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Lock,
                                                contentDescription = if (isArabic) "قفل التطبيق" else "Lock App"
                                            )
                                        }
                                    }
                                    if (destination?.hasRoute<GlobalSearchRoute>() != true) {
                                        IconButton(
                                            onClick = { navigateTo(GlobalSearchRoute) },
                                            modifier = Modifier.testTag("top_bar_search_button")
                                        ) {
                                            Icon(
                                                imageVector = appIcons.search,
                                                contentDescription = appStrings.globalSearch
                                            )
                                        }
                                    }
                                    if (destination?.hasRoute<NotificationsCenterRoute>() != true) {
                                        IconButton(
                                            onClick = { navigateTo(NotificationsCenterRoute) },
                                            modifier = Modifier.testTag("top_bar_notifications_button")
                                        ) {
                                            BadgedBox(
                                                badge = {
                                                    if (unreadNotifications > 0) {
                                                        Badge {
                                                            Text(
                                                                if (unreadNotifications > 99) "99+"
                                                                else unreadNotifications.toString()
                                                            )
                                                        }
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = appIcons.notifications,
                                                    contentDescription = appStrings.notificationsCenter
                                                )
                                            }
                                        }
                                    }
                                }
                            )
                        },
                        bottomBar = {
                            if (!useNavRail) {
                                NavigationBar(containerColor = semantic.menuColor) {
                                    topTabs.forEach { tab ->
                                        val selected = when (tab.route) {
                                            is HomeRoute -> destination?.hasRoute<HomeRoute>() == true
                                            is DashboardRoute -> destination?.hasRoute<DashboardRoute>() == true
                                            is CustomersRoute -> destination?.hasRoute<CustomersRoute>() == true
                                            is OperationsHubRoute -> destination?.hasRoute<OperationsHubRoute>() == true
                                            else -> destination?.hasRoute<MoreHubRoute>() == true
                                        }
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTab(tab.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = tab.icon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        SelectionContainer {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                            if (useNavRail) {
                                NavigationRail(containerColor = semantic.menuColor) {
                                    topTabs.forEach { tab ->
                                        val selected = when (tab.route) {
                                            is HomeRoute -> destination?.hasRoute<HomeRoute>() == true
                                            is DashboardRoute -> destination?.hasRoute<DashboardRoute>() == true
                                            is CustomersRoute -> destination?.hasRoute<CustomersRoute>() == true
                                            is OperationsHubRoute -> destination?.hasRoute<OperationsHubRoute>() == true
                                            else -> destination?.hasRoute<MoreHubRoute>() == true
                                        }
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { navigateTab(tab.route) },
                                            icon = {
                                                Icon(
                                                    imageVector = tab.icon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            modifier = Modifier.testTag(tab.testTag)
                                        )
                                    }
                                }
                            }

                            NavHost(
                                navController = navController,
                                startDestination = HomeRoute,
                                modifier = Modifier
                                    .weight(1f)
                                    .widthIn(max = 840.dp)
                                    .align(Alignment.Top)
                            ) {
                                composable<HomeRoute> { HomeScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<DashboardRoute> {
                                    BiometricProtectedSection(
                                        isProtected = syncPrefs.requireBiometricForDashboard,
                                        isUnlocked = dashboardUnlocked,
                                        isArabic = isArabic,
                                        title = if (isArabic) "حماية لوحة التحكم المالية" else "Financial Dashboard Protected",
                                        subtitle = if (isArabic) "تحقق بالبصمة أو الوجه لعرض الرسوم البيانية والبيانات المالية الحساسة" else "Authenticate with fingerprint or face recognition to view the financial dashboard",
                                        onRequestAuth = {
                                            onVerifySensitiveAction(
                                                isArabic,
                                                if (isArabic) "التحقق لفتح لوحة التحكم المالية" else "Verify biometrics to open Financial Dashboard",
                                                true
                                            ) { dashboardUnlocked = true }
                                        }
                                    ) {
                                        DashboardScreen(vm = vm, onNavigate = ::navigateTo)
                                    }
                                }
                                composable<CustomersRoute> { CustomerListScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<CustomerGroupsRoute> { CustomerGroupsScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<AddCustomerRoute> {
                                    AddEditCustomerScreen(vm = vm, customerId = null) { newId ->
                                        navController.popBackStack()
                                        if (newId != null) navigateTo(CustomerDetailsRoute(newId))
                                    }
                                }
                                composable<EditCustomerRoute> { backEntry ->
                                    val args = backEntry.toRoute<EditCustomerRoute>()
                                    AddEditCustomerScreen(vm = vm, customerId = args.customerId) {
                                        navController.popBackStack()
                                    }
                                }
                                composable<CustomerDetailsRoute> { backEntry ->
                                    val args = backEntry.toRoute<CustomerDetailsRoute>()
                                    CustomerDetailsScreen(vm = vm, customerId = args.customerId, onNavigate = ::navigateTo)
                                }
                                composable<RecordDebtRoute> { backEntry ->
                                    val args = backEntry.toRoute<RecordDebtRoute>()
                                    RecordDebtScreen(vm = vm, preselectedCustomerId = args.customerId) {
                                        navController.popBackStack()
                                    }
                                }
                                composable<RecordPaymentRoute> { backEntry ->
                                    val args = backEntry.toRoute<RecordPaymentRoute>()
                                    RecordPaymentScreen(vm = vm, preselectedCustomerId = args.customerId) {
                                        navController.popBackStack()
                                    }
                                }
                                composable<TransactionsRoute> { TransactionHistoryScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<CustomerBalancesRoute> { CustomerBalancesScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<OverdueDebtsRoute> { OverdueDebtsScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<RemindersCenterRoute> { RemindersCenterScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<SmsSingleRoute> { backEntry ->
                                    val args = backEntry.toRoute<SmsSingleRoute>()
                                    SmsSingleScreen(vm = vm, preselectedCustomerId = args.customerId, onNavigate = ::navigateTo)
                                }
                                composable<SmsBulkRoute> { SmsBulkScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<BatchSmsRoute> { backEntry ->
                                    val args = backEntry.toRoute<BatchSmsRoute>()
                                    BatchSmsScreen(vm = vm, initialBatchId = args.batchId, onNavigate = ::navigateTo)
                                }
                                composable<SmsHubRoute> { SmsHubScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<TransfersRoute> { TransfersScreen(vm = vm) }
                                composable<InvoicesRoute> { backEntry ->
                                    val args = backEntry.toRoute<InvoicesRoute>()
                                    InvoicesScreen(
                                        vm = vm,
                                        preselectedCustomerId = args.customerId,
                                        initialOpenNewForm = args.openNewForm
                                    )
                                }
                                composable<VouchersRoute> { backEntry ->
                                    val args = backEntry.toRoute<VouchersRoute>()
                                    VouchersScreen(
                                        vm = vm,
                                        preselectedCustomerId = args.customerId,
                                        initialVoucherType = args.voucherType,
                                        initialOpenNewForm = args.openNewForm
                                    )
                                }
                                composable<AccountsRoute> { AccountsScreen(vm = vm) }
                                composable<SuppliersRoute> { SuppliersScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<ProductsRoute> { backEntry ->
                                    val args = backEntry.toRoute<ProductsRoute>()
                                    ProductsScreen(
                                        vm = vm,
                                        preselectedSupplierId = args.preselectedSupplierId,
                                        onNavigate = ::navigateTo
                                    )
                                }
                                composable<ItemsExcelImportRoute> { ItemsExcelImportScreen(vm = vm, onNavigate = ::navigateTo) }
                                 composable<InventoryRoute> { InventoryScreen(vm = vm) }
                                 composable<SupplierInvoicesRoute> {
                                     SupplierInvoicesAndPhotosScreen(
                                         vm = vm,
                                         onOpenBarcodeScanner = { navigateTo(BarcodeScannerRoute) },
                                         scannedInvoiceNumber = scannedBarcode,
                                         onClearScannedCode = { scannedBarcode = null }
                                     )
                                 }

                                 composable<EmployeeSalariesRoute> { EmployeeSalaryScreen(vm = vm) }
                                 composable<AnnualInventoryClosureRoute> { AnnualInventoryClosureScreen(vm = vm) }
                                 composable<BarcodeScannerRoute> {
                                     BarcodeScannerScreen(
                                         onCodeScanned = { code ->
                                             scannedBarcode = code
                                             navController.popBackStack()
                                         },
                                         onNavigateBack = { navController.popBackStack() }
                                     )
                                 }
                                composable<CurrenciesRoute> { CurrenciesScreen(vm = vm) }
                                composable<ExpensesIncomeRoute> { ExpensesIncomeScreen(vm = vm) }
                                composable<ReportsRoute> { ReportsScreen(vm = vm) }
                                composable<AccountingStatementsRoute> {
                                    BiometricProtectedSection(
                                        isProtected = syncPrefs.requireBiometricForDashboard,
                                        isUnlocked = dashboardUnlocked,
                                        isArabic = isArabic,
                                        title = if (isArabic) "حماية القوائم المالية" else "Financial Statements Protected",
                                        subtitle = if (isArabic) "تحقق بالبصمة لعرض القوائم المالية الحساسة" else "Authenticate with biometrics to access sensitive accounting statements",
                                        onRequestAuth = {
                                            onVerifySensitiveAction(
                                                isArabic,
                                                if (isArabic) "التحقق لفتح القوائم المالية" else "Verify biometrics to open Accounting Statements",
                                                true
                                            ) { dashboardUnlocked = true }
                                        }
                                    ) {
                                        AccountingStatementsScreen(vm = vm, onNavigate = ::navigateTo)
                                    }
                                }
                                composable<AccountStatementRoute> { backEntry ->
                                    val args = backEntry.toRoute<AccountStatementRoute>()
                                    BiometricProtectedSection(
                                        isProtected = syncPrefs.requireBiometricForDashboard,
                                        isUnlocked = dashboardUnlocked,
                                        isArabic = isArabic,
                                        title = if (isArabic) "حماية كشوف الحساب" else "Customer Statement Protected",
                                        subtitle = if (isArabic) "تحقق بالبصمة لعرض كشوف الحساب الحساسة" else "Authenticate with biometrics to access customer account statements",
                                        onRequestAuth = {
                                            onVerifySensitiveAction(
                                                isArabic,
                                                if (isArabic) "التحقق لفتح كشف الحساب" else "Verify biometrics to open Account Statement",
                                                true
                                            ) { dashboardUnlocked = true }
                                        }
                                    ) {
                                        AccountStatementScreen(vm = vm, preselectedCustomerId = args.customerId)
                                    }
                                }
                                composable<DbImportRoute> { DbImportScreen(vm = vm) }
                                composable<ExcelCsvImportRoute> { ExcelCsvImportScreen(vm = vm) }
                                composable<OcrScannerRoute> { OcrScannerScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<DataExportRoute> { DataExportScreen(vm = vm) }
                                composable<BackupRestoreRoute> {
                                    BackupRestoreScreen(
                                        vm = vm,
                                        onNavigate = ::navigateTo,
                                        onRequestSensitiveAuth = { subtitle, action ->
                                            onVerifySensitiveAction(isArabic, subtitle, false, action)
                                        }
                                    )
                                }
                                composable<CloudSyncRoute> {
                                    CloudSyncScreen(
                                        vm = vm,
                                        onRequestSensitiveAuth = { subtitle, action ->
                                            onVerifySensitiveAction(isArabic, subtitle, false, action)
                                        }
                                    )
                                }
                                composable<SettingsRoute> { SettingsScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<AppearanceCustomizerRoute> { AppearanceCustomizerScreen(vm = vm) }
                                composable<PermissionsRoute> { PermissionsScreen(vm = vm) }
                                composable<NotificationsCenterRoute> { NotificationsCenterScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<GlobalSearchRoute> { GlobalSearchScreen(vm = vm, onNavigate = ::navigateTo) }
                                composable<SmsTemplatesRoute> { SmsTemplatesScreen(vm = vm) }
                                composable<ImportLogsRoute> { ImportLogsScreen(vm = vm) }
                                composable<OperationsHubRoute> { OperationsHubScreen(onNavigate = ::navigateTo) }
                                composable<MoreHubRoute> { MoreHubScreen(onNavigate = ::navigateTo) }
                            }
                        }
                    }
                }
            }

                if (isAppLocked) {
                    AppLockOverlay(
                        biometricEnabled = settings.biometricLockEnabled,
                        pinEnabled = settings.pinLockEnabled && settings.pinCodeHash.isNotBlank(),
                        onVerifyPin = { pin -> vm.verifyPin(pin) },
                        onBiometricRequest = { onRequestBiometricUnlock(isArabic) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BiometricProtectedSection(
    isProtected: Boolean,
    isUnlocked: Boolean,
    isArabic: Boolean,
    title: String,
    subtitle: String,
    onRequestAuth: () -> Unit,
    content: @Composable () -> Unit
) {
    if (!isProtected || isUnlocked) {
        content()
        return
    }
    LaunchedEffect(Unit) {
        onRequestAuth()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        LedgerCard(modifier = Modifier.widthIn(max = 420.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Fingerprint,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                PrimaryActionButton(
                    text = if (isArabic) "تحقق بالبصمة للمتابعة" else "Unlock with Biometrics",
                    icon = Icons.Filled.Fingerprint,
                    onClick = onRequestAuth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("biometric_gate_unlock_btn")
                )
            }
        }
    }
}
