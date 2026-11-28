package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GroupWork
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MoneyOff
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.TransactionType
import com.example.models.TransferStatus
import com.example.reports.ReportingChartMode
import com.example.reports.SummaryChartStyle
import com.example.ui.MainViewModel
import com.example.ui.components.CategoryBreakdownCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GradientHeroBanner
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.MonthlyTrendsChartCard
import com.example.ui.components.OutstandingDebtsSummaryCard
import com.example.ui.components.RecentTransactionTrendsCard
import com.example.ui.components.StatusPill
import com.example.ui.components.SummaryDashboardHeader
import com.example.ui.navigation.*
import com.example.ui.theme.LocalAppIcons
import com.example.ui.theme.LocalLedgerAppearance
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale

private data class ShortcutItem(
    val key: String,
    val title: String,
    val icon: ImageVector,
    val tint: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val icons = LocalAppIcons.current
    val metrics by vm.dashboardMetrics.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val unreadNotifications by vm.unreadNotificationCount.collectAsStateWithLifecycle()
    val smsStats by vm.smsPerformanceStats.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val customerMap = customers.associateBy { it.customer.id }

    val allShortcuts = listOf(
        ShortcutItem("add_customer", strings.addCustomer, icons.addCustomer, MaterialTheme.colorScheme.primary, "home_add_customer") { onNavigate(AddCustomerRoute) },
        ShortcutItem("record_debt", strings.recordDebt, icons.debts, semantic.danger, "home_record_debt") { onNavigate(RecordDebtRoute()) },
        ShortcutItem("record_payment", strings.recordPayment, icons.payments, semantic.success, "home_record_payment") { onNavigate(RecordPaymentRoute()) },
        ShortcutItem("transfers", strings.incomingTransfers, icons.transfers, semantic.warning, "home_transfers") { onNavigate(TransfersRoute) },
        ShortcutItem("overdue", strings.remindersCenter, icons.overdue, semantic.danger, "home_overdue") { onNavigate(RemindersCenterRoute) },
        ShortcutItem("sms_hub", strings.smsHub, icons.messaging, MaterialTheme.colorScheme.primary, "home_sms") { onNavigate(SmsHubRoute) },
        ShortcutItem("bulk_sms", strings.bulkSms, icons.send, semantic.gradientMid, "home_bulk_sms") { onNavigate(SmsBulkRoute) },
        ShortcutItem("groups", strings.customerGroups, Icons.Default.GroupWork, MaterialTheme.colorScheme.primary, "home_groups") { onNavigate(CustomerGroupsRoute) },
        ShortcutItem("invoices", strings.invoices, icons.invoices, semantic.gradientStart, "home_invoices") { onNavigate(InvoicesRoute()) },
        ShortcutItem("vouchers", strings.vouchers, icons.vouchers, semantic.success, "home_vouchers") { onNavigate(VouchersRoute()) },
        ShortcutItem("reports", strings.reports, icons.reports, MaterialTheme.colorScheme.primary, "home_reports") { onNavigate(ReportsRoute) },
        ShortcutItem("appearance", strings.appearanceCustomizer, Icons.Default.Palette, semantic.gradientMid, "home_appearance") { onNavigate(AppearanceCustomizerRoute) },
        ShortcutItem("backup", strings.backupRestore, icons.backup, semantic.gradientMid, "home_backup") { onNavigate(BackupRestoreRoute) },
        ShortcutItem("cloud_sync", strings.cloudSync, Icons.Default.CloudSync, semantic.gradientStart, "home_cloud_sync") { onNavigate(CloudSyncRoute) },
        ShortcutItem("settings", strings.settings, icons.settings, MaterialTheme.colorScheme.onSurfaceVariant, "home_settings") { onNavigate(SettingsRoute) }
    )

    val savedKeys = remember(settings.homeShortcutsJson) {
        runCatching { Json.decodeFromString<List<String>>(settings.homeShortcutsJson) }.getOrNull().orEmpty()
    }
    val visibleShortcuts = remember(savedKeys, allShortcuts) {
        if (savedKeys.isEmpty()) allShortcuts.take(12)
        else allShortcuts.filter { savedKeys.contains(it.key) }.ifEmpty { allShortcuts.take(12) }
    }
    var showCustomizeDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top utility strip: Global Search + Notifications Bell + Permissions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onNavigate(GlobalSearchRoute) },
                    modifier = Modifier.weight(1f).testTag("home_global_search_button")
                ) {
                    Icon(icons.search, contentDescription = strings.globalSearch)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.globalSearch, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = { onNavigate(NotificationsCenterRoute) },
                    modifier = Modifier.testTag("home_notifications_button")
                ) {
                    BadgedBox(
                        badge = {
                            if (unreadNotifications > 0) {
                                Badge { Text("$unreadNotifications") }
                            }
                        }
                    ) {
                        Icon(icons.notifications, contentDescription = strings.notificationsCenter)
                    }
                }
                IconButton(
                    onClick = { onNavigate(PermissionsRoute) },
                    modifier = Modifier.testTag("home_permissions_button")
                ) {
                    Icon(icons.security, contentDescription = strings.permissionsManager)
                }
            }
        }

        item {
            GradientHeroBanner(
                title = settings.storeName.ifBlank { strings.appTitle },
                subtitle = if (strings.isArabic) "النظام المتكامل للحسابات والديون والرسائل" else "Integrated Accounts, Debts & SMS Ledger",
                primaryLabel = strings.outstandingBalances,
                primaryValue = Formatters.formatAmount(metrics.outstandingBalances, currency)
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroMiniPill(strings.totalCustomers, metrics.totalCustomers.toString(), Modifier.weight(1f))
                    HeroMiniPill(strings.overdueCustomers, metrics.overdueCustomersCount.toString(), Modifier.weight(1f))
                    HeroMiniPill("SMS", "${smsStats.deliveredOrOpened + smsStats.requested}", Modifier.weight(1f))
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                KpiMetricCard(
                    title = strings.totalDebts,
                    value = Formatters.formatAmount(metrics.totalDebts, currency),
                    icon = icons.trending,
                    accentColor = semantic.danger,
                    containerColor = semantic.dangerContainer,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(CustomerBalancesRoute) }
                )
                KpiMetricCard(
                    title = strings.totalPayments,
                    value = Formatters.formatAmount(metrics.totalPayments, currency),
                    icon = icons.payments,
                    accentColor = semantic.success,
                    containerColor = semantic.successContainer,
                    modifier = Modifier.weight(1f),
                    onClick = { onNavigate(TransactionsRoute) }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (strings.isArabic) "الوصول السريع للوحدات" else "Quick Module Launcher",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = { showCustomizeDialog = true }) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (strings.isArabic) "تخصيص" else "Customize")
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleShortcuts.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            ModuleShortcutTile(item = item, modifier = Modifier.weight(1f))
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.recentTransactions,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (strings.isArabic) "عرض الكل" else "View All",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onNavigate(TransactionsRoute) }
                )
            }
        }

        if (transactions.isEmpty()) {
            item {
                EmptyStateCard(
                    title = strings.noDataYet,
                    subtitle = if (strings.isArabic) "ابدأ بإضافة عميل وتسجيل أول معاملة مالية" else "Start by adding a customer and recording your first transaction",
                    actionLabel = strings.addCustomer,
                    onAction = { onNavigate(AddCustomerRoute) }
                )
            }
        } else {
            items(transactions.take(5), key = { it.id }) { tx ->
                val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
                val isPayment = tx.type == TransactionType.PAYMENT.name ||
                    tx.type == TransactionType.TRANSFER_PAYMENT.name ||
                    tx.type == TransactionType.ADJUSTMENT_CREDIT.name
                LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(tx.customerId)) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${tx.description} • ${Formatters.formatDate(tx.dateMillis, strings.isArabic)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = (if (isPayment) "-" else "+") + Formatters.formatAmount(tx.amount, currency),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isPayment) semantic.success else semantic.danger
                        )
                    }
                }
            }
        }
    }

    if (showCustomizeDialog) {
        var draftKeys by remember(visibleShortcuts) { mutableStateOf(visibleShortcuts.map { it.key }.toSet()) }
        AlertDialog(
            onDismissRequest = { showCustomizeDialog = false },
            title = { Text(if (strings.isArabic) "تخصيص اختصارات الرئيسية" else "Customize Home Shortcuts") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.height(320.dp)) {
                    items(allShortcuts, key = { it.key }) { sc ->
                        val checked = draftKeys.contains(sc.key)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    draftKeys = if (checked) draftKeys - sc.key else draftKeys + sc.key
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = checked, onCheckedChange = {
                                draftKeys = if (checked) draftKeys - sc.key else draftKeys + sc.key
                            })
                            Text(sc.title, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val encoded = Json.encodeToString(draftKeys.toList())
                    vm.updateSettings(settings.copy(homeShortcutsJson = encoded))
                    showCustomizeDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomizeDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun HeroMiniPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.16f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ModuleShortcutTile(item: ShortcutItem, modifier: Modifier = Modifier) {
    val semantic = LocalLedgerColors.current
    val appearance = LocalLedgerAppearance.current
    val radius = (appearance.cornerRadiusDp - 2).coerceAtLeast(8).dp
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(radius))
            .clickable(onClick = item.onClick)
            .testTag(item.testTag),
        shape = RoundedCornerShape(radius),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, semantic.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(item.tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(item.icon, contentDescription = item.title, tint = item.tint, modifier = Modifier.size(22.dp))
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DashboardScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val icons = LocalAppIcons.current
    val metrics by vm.dashboardMetrics.collectAsStateWithLifecycle()
    val summaryState by vm.summaryDashboardState.collectAsStateWithLifecycle()
    val reportingState by vm.reportingDashboardState.collectAsStateWithLifecycle()
    val monthsWindow by vm.reportingMonthsWindow.collectAsStateWithLifecycle()
    val syncPrefs by vm.syncPreferences.collectAsStateWithLifecycle()
    val localDailyFiles by vm.localDailyBackups.collectAsStateWithLifecycle()
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val transfers by vm.allTransfers.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val customerMap = customers.associateBy { it.customer.id }

    var summaryChartStyle by remember { mutableStateOf(SummaryChartStyle.BAR) }
    var chartMode by remember { mutableStateOf(ReportingChartMode.AREA_TREND) }

    val dashboardActions = listOf(
        ShortcutItem("add_c", strings.addCustomer, icons.addCustomer, MaterialTheme.colorScheme.primary, "dash_add_customer") { onNavigate(AddCustomerRoute) },
        ShortcutItem("rec_d", strings.recordDebt, icons.debts, semantic.danger, "dash_record_debt") { onNavigate(RecordDebtRoute()) },
        ShortcutItem("rec_p", strings.recordPayment, icons.payments, semantic.success, "dash_record_payment") { onNavigate(RecordPaymentRoute()) },
        ShortcutItem("bal", strings.customerBalances, icons.operations, semantic.gradientMid, "dash_balances") { onNavigate(CustomerBalancesRoute) },
        ShortcutItem("over", strings.remindersCenter, Icons.Default.Warning, semantic.danger, "dash_overdue") { onNavigate(RemindersCenterRoute) },
        ShortcutItem("sms", strings.smsHub, icons.messaging, MaterialTheme.colorScheme.primary, "dash_sms") { onNavigate(SmsHubRoute) },
        ShortcutItem("tr", strings.incomingTransfers, icons.transfers, semantic.warning, "dash_transfers") { onNavigate(TransfersRoute) },
        ShortcutItem("rep", strings.reports, icons.reports, semantic.gradientStart, "dash_reports") { onNavigate(ReportsRoute) },
        ShortcutItem("stmt_fin", strings.accountingStatements, Icons.Default.AccountBalance, MaterialTheme.colorScheme.primary, "dash_fin_statements") { onNavigate(AccountingStatementsRoute) },
        ShortcutItem("imp", strings.dbImport, Icons.Default.FileDownload, MaterialTheme.colorScheme.primary, "dash_import") { onNavigate(DbImportRoute) },
        ShortcutItem("bak", strings.backupRestore, icons.backup, semantic.success, "dash_backup") { onNavigate(BackupRestoreRoute) },
        ShortcutItem("cld", strings.cloudSync, Icons.Default.CloudSync, semantic.gradientStart, "dash_cloud_sync") { onNavigate(CloudSyncRoute) }
    )

    val recentPayments = transactions.filter {
        it.type == TransactionType.PAYMENT.name || it.type == TransactionType.TRANSFER_PAYMENT.name
    }.take(5)
    val outstandingCustomers = customers.filter { it.currentBalance > 0.005 }.sortedByDescending { it.currentBalance }.take(5)
    val pendingTransfers = transfers.filter { it.status == TransferStatus.PENDING.name }.take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.dashboard, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = monthsWindow == 6,
                        onClick = { vm.setReportingMonthsWindow(6) },
                        label = { Text(if (strings.isArabic) "6 أشهر" else "6M") },
                        modifier = Modifier.testTag("dashboard_period_6m_chip")
                    )
                    FilterChip(
                        selected = monthsWindow == 12,
                        onClick = { vm.setReportingMonthsWindow(12) },
                        label = { Text(if (strings.isArabic) "12 شهراً" else "12M") },
                        modifier = Modifier.testTag("dashboard_period_12m_chip")
                    )
                }
            }
        }

        // Daily Automatic Phone Backup Status Card
        item {
            LedgerCard(
                modifier = Modifier.testTag("dashboard_daily_backup_card"),
                onClick = { onNavigate(CloudSyncRoute) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Backup,
                            contentDescription = null,
                            tint = if (syncPrefs.autoDailyBackupEnabled) semantic.success else semantic.warning
                        )
                        Column {
                            Text(
                                text = if (strings.isArabic) "النسخ الاحتياطي اليومي التلقائي للهاتف" else "Automatic Daily Phone Backup",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (syncPrefs.lastAutoBackupMillis > 0L) {
                                    "${if (strings.isArabic) "آخر نسخة:" else "Last:"} ${Formatters.formatDateTime(syncPrefs.lastAutoBackupMillis, strings.isArabic)} • ${localDailyFiles.size} ${if (strings.isArabic) "ملف" else "snapshots"}"
                                } else {
                                    if (strings.isArabic) "مجدول يومياً (${localDailyFiles.size} نسخة محفوظة)" else "Scheduled daily (${localDailyFiles.size} snapshots stored)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    StatusPill(
                        text = if (syncPrefs.autoDailyBackupEnabled) (if (strings.isArabic) "نشط" else "Active")
                        else (if (strings.isArabic) "متوقف" else "Paused"),
                        textColor = if (syncPrefs.autoDailyBackupEnabled) semantic.success else semantic.warning,
                        backgroundColor = (if (syncPrefs.autoDailyBackupEnabled) semantic.success else semantic.warning).copy(alpha = 0.14f)
                    )
                }
            }
        }

        // Vico Summary Dashboard: Total Outstanding Debts & Recent Transaction Trends (Bar / Line)
        item {
            SummaryDashboardHeader(
                chartStyle = summaryChartStyle,
                onChartStyleChange = { summaryChartStyle = it },
                isArabic = strings.isArabic
            )
        }
        item {
            OutstandingDebtsSummaryCard(
                state = summaryState,
                chartStyle = summaryChartStyle,
                currencySymbol = currency,
                isArabic = strings.isArabic,
                onOpenCustomerBalances = { onNavigate(CustomerBalancesRoute) },
                onOpenCustomerDetails = { customerId -> onNavigate(CustomerDetailsRoute(customerId)) }
            )
        }
        item {
            RecentTransactionTrendsCard(
                state = summaryState,
                chartStyle = summaryChartStyle,
                onDaysWindowChange = { vm.setSummaryDaysWindow(it) },
                currencySymbol = currency,
                isArabic = strings.isArabic
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(strings.totalDebts, Formatters.formatAmount(metrics.totalDebts, currency), icons.trending, semantic.danger, semantic.dangerContainer, Modifier.weight(1f))
                    KpiMetricCard(strings.totalPayments, Formatters.formatAmount(metrics.totalPayments, currency), icons.payments, semantic.success, semantic.successContainer, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(strings.outstandingBalances, Formatters.formatAmount(metrics.outstandingBalances, currency), icons.operations, semantic.warning, semantic.warningContainer, Modifier.weight(1f))
                    KpiMetricCard(strings.creditBalances, Formatters.formatAmount(metrics.totalCreditBalances, currency), icons.accounts, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(strings.totalCustomers, "${metrics.totalCustomers}", icons.customers, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f)) { onNavigate(CustomersRoute) }
                    KpiMetricCard(strings.customersWithDebts, "${metrics.customersWithOutstandingDebts}", Icons.Default.MoneyOff, semantic.warning, semantic.warningContainer, Modifier.weight(1f)) { onNavigate(CustomerBalancesRoute) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(strings.overdueCustomers, "${metrics.overdueCustomersCount}", icons.overdue, semantic.danger, semantic.dangerContainer, Modifier.weight(1f)) { onNavigate(RemindersCenterRoute) }
                    KpiMetricCard(strings.settledAccounts, "${metrics.fullySettledAccounts}", Icons.Default.MarkEmailRead, semantic.success, semantic.successContainer, Modifier.weight(1f)) { onNavigate(CustomerBalancesRoute) }
                }
            }
        }

        // Monthly Spending & Income Visualization (Vico)
        item {
            MonthlyTrendsChartCard(
                series = reportingState.monthlySeries,
                chartMode = chartMode,
                onChartModeChange = { chartMode = it },
                currencySymbol = currency,
                isArabic = strings.isArabic
            )
        }

        // MoM Deltas + Income & Spending Drivers
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (strings.isArabic) "ملخص الاتجاهات الشهرية" else "Monthly Cashflow Summary",
                        fontWeight = FontWeight.Bold
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${if (strings.isArabic) "متوسط الدخل:" else "Avg Income:"} ${Formatters.formatAmount(reportingState.avgMonthlyIncome, currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.success
                        )
                        reportingState.incomeMomChangePct?.let { delta ->
                            StatusPill(
                                text = (if (delta >= 0) "+" else "") + String.format(Locale.US, "%.1f%% MoM", delta),
                                textColor = if (delta >= 0) semantic.success else semantic.danger,
                                backgroundColor = if (delta >= 0) semantic.successContainer else semantic.dangerContainer
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${if (strings.isArabic) "متوسط الإنفاق:" else "Avg Spending:"} ${Formatters.formatAmount(reportingState.avgMonthlySpending, currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.danger
                        )
                        reportingState.spendingMomChangePct?.let { delta ->
                            StatusPill(
                                text = (if (delta >= 0) "+" else "") + String.format(Locale.US, "%.1f%% MoM", delta),
                                textColor = if (delta <= 0) semantic.success else semantic.danger,
                                backgroundColor = if (delta <= 0) semantic.successContainer else semantic.dangerContainer
                            )
                        }
                    }
                }
            }
        }

        item {
            CategoryBreakdownCard(
                items = reportingState.categoryBreakdown,
                currencySymbol = currency,
                isArabic = strings.isArabic
            )
        }

        item {
            Text(
                text = if (strings.isArabic) "إجراءات لوحة التحكم" else "Dashboard Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(dashboardActions) { action ->
                    ModuleShortcutTile(item = action, modifier = Modifier.size(width = 112.dp, height = 104.dp))
                }
            }
        }

        item {
            SectionTitleRow(strings.pendingTransfers, if (strings.isArabic) "إدارة" else "Manage") {
                onNavigate(TransfersRoute)
            }
            if (pendingTransfers.isEmpty()) {
                LedgerCard { Text(strings.noDataYet, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pendingTransfers.forEach { tr ->
                        LedgerCard(onClick = { onNavigate(TransfersRoute) }) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("${tr.company} • #${tr.referenceNumber}", fontWeight = FontWeight.Bold)
                                    Text("${tr.senderName} -> ${tr.beneficiaryName}", style = MaterialTheme.typography.bodySmall)
                                }
                                StatusPill(Formatters.formatAmount(tr.amount, currency), semantic.warning, semantic.warningContainer)
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionTitleRow(strings.customersWithDebts, if (strings.isArabic) "الكل" else "All") {
                onNavigate(CustomerBalancesRoute)
            }
            if (outstandingCustomers.isEmpty()) {
                LedgerCard { Text(strings.noDataYet, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    outstandingCustomers.forEach { cs ->
                        LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(cs.customer.id)) }) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(cs.customer.fullName, fontWeight = FontWeight.Bold)
                                    Text(cs.customer.phone, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(Formatters.formatAmount(cs.currentBalance, currency), semantic.danger, semantic.dangerContainer)
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionTitleRow(strings.recentPayments, if (strings.isArabic) "السجل" else "History") {
                onNavigate(TransactionsRoute)
            }
            if (recentPayments.isEmpty()) {
                LedgerCard { Text(strings.noDataYet, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recentPayments.forEach { pay ->
                        val cName = customerMap[pay.customerId]?.customer?.fullName ?: "#${pay.customerId}"
                        LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(pay.customerId)) }) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text(cName, fontWeight = FontWeight.Bold)
                                    Text(Formatters.formatDate(pay.dateMillis, strings.isArabic), style = MaterialTheme.typography.bodySmall)
                                }
                                Text(Formatters.formatAmount(pay.amount, currency), color = semantic.success, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionTitleRow(strings.recentTransactions, if (strings.isArabic) "السجل" else "History") {
                onNavigate(TransactionsRoute)
            }
            if (transactions.isEmpty()) {
                LedgerCard { Text(strings.noDataYet, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    transactions.take(5).forEach { tx ->
                        val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
                        LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(tx.customerId)) }) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("$cName • ${tx.type}", fontWeight = FontWeight.SemiBold)
                                    Text(tx.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(Formatters.formatAmount(tx.amount, currency), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitleRow(title: String, actionText: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = actionText,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = onAction)
        )
    }
}

@Composable
fun OperationsHubScreen(onNavigate: (Any) -> Unit) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val icons = LocalAppIcons.current
    val items = listOf(
        ShortcutItem("d", strings.recordDebt, icons.debts, semantic.danger, "op_debt") { onNavigate(RecordDebtRoute()) },
        ShortcutItem("p", strings.recordPayment, icons.payments, semantic.success, "op_pay") { onNavigate(RecordPaymentRoute()) },
        ShortcutItem("tx", strings.transactionHistory, Icons.Default.History, MaterialTheme.colorScheme.primary, "op_tx") { onNavigate(TransactionsRoute) },
        ShortcutItem("bal", strings.customerBalances, icons.operations, semantic.warning, "op_bal") { onNavigate(CustomerBalancesRoute) },
        ShortcutItem("rem", strings.remindersCenter, Icons.Default.NotificationsActive, semantic.danger, "op_overdue") { onNavigate(RemindersCenterRoute) },
        ShortcutItem("grp", strings.customerGroups, Icons.Default.GroupWork, MaterialTheme.colorScheme.primary, "op_groups") { onNavigate(CustomerGroupsRoute) },
        ShortcutItem("tr", strings.incomingTransfers, icons.transfers, semantic.warning, "op_transfers") { onNavigate(TransfersRoute) },
        ShortcutItem("inv", strings.invoices, icons.invoices, semantic.gradientStart, "op_invoices") { onNavigate(InvoicesRoute()) },
        ShortcutItem("vou", strings.vouchers, icons.vouchers, semantic.success, "op_vouchers") { onNavigate(VouchersRoute()) },
        ShortcutItem("acc", strings.accounts, icons.accounts, MaterialTheme.colorScheme.primary, "op_accounts") { onNavigate(AccountsRoute) },
        ShortcutItem("sup", strings.suppliers, Icons.Default.LocalShipping, MaterialTheme.colorScheme.primary, "op_suppliers") { onNavigate(SuppliersRoute) },
        ShortcutItem("prd", strings.enterItems, Icons.Default.ShoppingBag, semantic.gradientMid, "op_products") { onNavigate(ProductsRoute()) },
        ShortcutItem("xls_itm", strings.itemsExcelImport, Icons.Default.TableChart, semantic.success, "op_items_excel") { onNavigate(ItemsExcelImportRoute) },
        ShortcutItem("stk", strings.inventory, Icons.Default.Inventory, semantic.warning, "op_inventory") { onNavigate(InventoryRoute) },
        ShortcutItem("cur", strings.currencies, Icons.Default.CurrencyExchange, MaterialTheme.colorScheme.primary, "op_currencies") { onNavigate(CurrenciesRoute) },
        ShortcutItem("exp", strings.expensesIncome, icons.trending, semantic.danger, "op_expenses") { onNavigate(ExpensesIncomeRoute) },
        ShortcutItem("fin", strings.accountingStatements, Icons.Default.AccountBalance, MaterialTheme.colorScheme.primary, "op_fin_statements") { onNavigate(AccountingStatementsRoute) },
        ShortcutItem("ocr", strings.ocrScanner, Icons.Default.DocumentScanner, semantic.gradientStart, "op_ocr") { onNavigate(OcrScannerRoute) }
    )
    HubGridScreen(title = strings.operations, items = items)
}

@Composable
fun MoreHubScreen(onNavigate: (Any) -> Unit) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val icons = LocalAppIcons.current
    val items = listOf(
        ShortcutItem("hub", strings.smsHub, icons.messaging, MaterialTheme.colorScheme.primary, "more_sms_hub") { onNavigate(SmsHubRoute) },
        ShortcutItem("sms", strings.sendSms, icons.messaging, MaterialTheme.colorScheme.primary, "more_sms") { onNavigate(SmsSingleRoute()) },
        ShortcutItem("bulk", strings.bulkSms, icons.send, semantic.gradientMid, "more_bulk_sms") { onNavigate(SmsBulkRoute) },
        ShortcutItem("tpl", strings.smsTemplates, Icons.Default.Description, semantic.gradientStart, "more_templates") { onNavigate(SmsTemplatesRoute) },
        ShortcutItem("notif", strings.notificationsCenter, icons.notifications, semantic.warning, "more_notifications") { onNavigate(NotificationsCenterRoute) },
        ShortcutItem("perm", strings.permissionsManager, icons.security, MaterialTheme.colorScheme.primary, "more_permissions") { onNavigate(PermissionsRoute) },
        ShortcutItem("theme", strings.appearanceCustomizer, Icons.Default.Palette, semantic.gradientMid, "more_appearance") { onNavigate(AppearanceCustomizerRoute) },
        ShortcutItem("rep", strings.reports, icons.reports, semantic.success, "more_reports") { onNavigate(ReportsRoute) },
        ShortcutItem("fin", strings.accountingStatements, Icons.Default.AccountBalance, semantic.gradientStart, "more_fin_statements") { onNavigate(AccountingStatementsRoute) },
        ShortcutItem("stmt", strings.accountStatements, icons.vouchers, MaterialTheme.colorScheme.primary, "more_statements") { onNavigate(AccountStatementRoute()) },
        ShortcutItem("ocr", strings.ocrScanner, Icons.Default.DocumentScanner, semantic.gradientStart, "more_ocr") { onNavigate(OcrScannerRoute) },
        ShortcutItem("db", strings.dbImport, Icons.Default.Storage, semantic.warning, "more_db_import") { onNavigate(DbImportRoute) },
        ShortcutItem("xl", strings.excelCsvImport, Icons.Default.TableChart, semantic.success, "more_excel_import") { onNavigate(ExcelCsvImportRoute) },
        ShortcutItem("itm_xl", strings.itemsExcelImport, Icons.Default.ShoppingBag, semantic.gradientMid, "more_items_excel") { onNavigate(ItemsExcelImportRoute) },
        ShortcutItem("sup", strings.suppliers, Icons.Default.LocalShipping, MaterialTheme.colorScheme.primary, "more_suppliers") { onNavigate(SuppliersRoute) },
        ShortcutItem("exp", strings.dataExport, Icons.Default.FileUpload, MaterialTheme.colorScheme.primary, "more_export") { onNavigate(DataExportRoute) },
        ShortcutItem("bak", strings.backupRestore, icons.backup, semantic.gradientMid, "more_backup") { onNavigate(BackupRestoreRoute) },
        ShortcutItem("cld", strings.cloudSync, Icons.Default.CloudSync, semantic.gradientStart, "more_cloud_sync") { onNavigate(CloudSyncRoute) },
        ShortcutItem("log", strings.importLogs, Icons.Default.History, semantic.danger, "more_logs") { onNavigate(ImportLogsRoute) },
        ShortcutItem("set", strings.settings, icons.settings, MaterialTheme.colorScheme.onSurfaceVariant, "more_settings") { onNavigate(SettingsRoute) }
    )
    HubGridScreen(title = strings.more, items = items)
}

@Composable
private fun HubGridScreen(title: String, items: List<ShortcutItem>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        items(items.chunked(2)) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.forEach { item ->
                    ModuleShortcutTile(item = item, modifier = Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}
