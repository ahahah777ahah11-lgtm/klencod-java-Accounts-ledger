package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.BalanceStatus
import com.example.models.CustomerStatus
import com.example.models.PaymentMethod
import com.example.models.ReminderPhase
import com.example.models.SmsMethod
import com.example.models.TransactionType
import com.example.reports.PdfTransactionRow
import com.example.sms.SmsTemplateEngine
import java.io.FileOutputStream
import com.example.ui.MainViewModel
import com.example.ui.components.CustomerSelectorField
import com.example.ui.components.DatePickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.CustomerDetailsRoute
import com.example.ui.navigation.RemindersCenterRoute
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings

@Composable
fun RecordDebtScreen(
    vm: MainViewModel,
    preselectedCustomerId: Long? = null,
    onDone: () -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val activeCustomers = remember(customers) { customers.filter { it.customer.status == CustomerStatus.ACTIVE.name } }

    var selectedCustomerId by remember(preselectedCustomerId) { mutableStateOf(preselectedCustomerId?.takeIf { it > 0 }) }
    var amountText by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dueDateMillis by remember { mutableStateOf<Long?>(null) }
    var description by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(accounts) {
        if (selectedAccountId == null || accounts.none { it.account.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.recordDebt, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CustomerSelectorField(
                        customers = activeCustomers,
                        selectedCustomerId = selectedCustomerId,
                        onSelected = { selectedCustomerId = it.customer.id },
                        label = if (strings.isArabic) "اختر العميل *" else "Select Customer *"
                    )
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("${strings.amount} *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("debt_amount_input")
                    )
                    DatePickerField(label = strings.date, selectedMillis = dateMillis, onDateSelected = { dateMillis = it })
                    DatePickerField(label = strings.dueDate, selectedMillis = dueDateMillis, onDateSelected = { dueDateMillis = it })
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text(strings.description) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("debt_description_input")
                    )
                    if (accounts.isNotEmpty()) {
                        Text(strings.accounts, style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            accounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.account.id,
                                    onClick = { selectedAccountId = acc.account.id },
                                    label = { Text(acc.account.name) }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.notes) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PrimaryActionButton(
                        text = strings.save,
                        icon = Icons.Default.PostAdd,
                        containerColor = semantic.danger,
                        onClick = {
                            val cid = selectedCustomerId
                            val amt = Formatters.parseAmount(amountText)
                            when {
                                cid == null -> vm.postMessage(if (strings.isArabic) "يرجى اختيار العميل" else "Please select a customer")
                                amt == null || amt <= 0.0 -> vm.postMessage(if (strings.isArabic) "المبلغ يجب أن يكون أكبر من صفر" else "Amount must be greater than zero")
                                else -> vm.recordDebt(cid, amt, dateMillis, dueDateMillis, description, notes, selectedAccountId, onDone)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_debt_button")
                    )
                }
            }
        }
    }
}

@Composable
fun RecordPaymentScreen(
    vm: MainViewModel,
    preselectedCustomerId: Long? = null,
    onDone: () -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val activeCustomers = remember(customers) { customers.filter { it.customer.status == CustomerStatus.ACTIVE.name } }

    var selectedCustomerId by remember(preselectedCustomerId) { mutableStateOf(preselectedCustomerId?.takeIf { it > 0 }) }
    var amountText by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var refNum by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var issueReceiptBond by remember { mutableStateOf(true) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    val selectedSummary = activeCustomers.firstOrNull { it.customer.id == selectedCustomerId }

    LaunchedEffect(accounts) {
        if (selectedAccountId == null || accounts.none { it.account.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.recordPayment, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CustomerSelectorField(
                        customers = activeCustomers,
                        selectedCustomerId = selectedCustomerId,
                        onSelected = { selectedCustomerId = it.customer.id },
                        label = if (strings.isArabic) "اختر العميل *" else "Select Customer *"
                    )
                    if (selectedSummary != null) {
                        Text(
                            text = "${strings.currentBalance}: ${Formatters.formatAmount(selectedSummary.currentBalance, currency)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("${strings.amount} *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("payment_amount_input")
                    )
                    DatePickerField(label = strings.date, selectedMillis = dateMillis, onDateSelected = { dateMillis = it })

                    Text(strings.paymentMethod, style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaymentMethod.entries.forEach { pm ->
                            FilterChip(
                                selected = method == pm,
                                onClick = { method = pm },
                                label = { Text(pm.name) }
                            )
                        }
                    }

                    if (accounts.isNotEmpty()) {
                        Text(strings.accounts, style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            accounts.forEach { acc ->
                                FilterChip(
                                    selected = selectedAccountId == acc.account.id,
                                    onClick = { selectedAccountId = acc.account.id },
                                    label = { Text(acc.account.name) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = refNum,
                        onValueChange = { refNum = it },
                        label = { Text(strings.referenceNumber) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.notes) },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (strings.isArabic) "إصدار سند قبض رسمي مع الدفعة" else "Issue Official Receipt Bond",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = issueReceiptBond,
                            onCheckedChange = { issueReceiptBond = it },
                            modifier = Modifier.testTag("payment_issue_receipt_bond_switch")
                        )
                    }
                    if (!settings.allowCreditBalances) {
                        Text(
                            text = if (strings.isArabic) "ملاحظة: الدفع الزائد ممنوع حسب الإعدادات الحالية" else "Note: Overpayment is blocked by current Settings",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    PrimaryActionButton(
                        text = strings.save,
                        icon = Icons.Default.Payments,
                        containerColor = semantic.success,
                        onClick = {
                            val cid = selectedCustomerId
                            val amt = Formatters.parseAmount(amountText)
                            when {
                                cid == null -> vm.postMessage(if (strings.isArabic) "يرجى اختيار العميل" else "Please select a customer")
                                amt == null || amt <= 0.0 -> vm.postMessage(if (strings.isArabic) "المبلغ يجب أن يكون أكبر من صفر" else "Amount must be greater than zero")
                                else -> vm.recordPayment(cid, amt, dateMillis, method.name, refNum, notes, selectedAccountId, issueReceiptBond, onDone)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_payment_button")
                    )
                }
            }
        }
    }
}

@Composable
fun TransactionHistoryScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val customerMap = customers.associateBy { it.customer.id }

    var search by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("ALL") }

    val filtered = remember(transactions, search, typeFilter) {
        transactions.filter { tx ->
            val cName = customerMap[tx.customerId]?.customer?.fullName.orEmpty()
            val q = search.trim()
            val matchQ = q.isBlank() || cName.contains(q, true) || tx.description.contains(q, true) || tx.referenceNumber.contains(q, true)
            val matchType = when (typeFilter) {
                "DEBT" -> tx.type == TransactionType.DEBT.name || tx.type == TransactionType.OPENING_BALANCE.name
                "PAYMENT" -> tx.type == TransactionType.PAYMENT.name || tx.type == TransactionType.TRANSFER_PAYMENT.name
                else -> true
            }
            matchQ && matchType
        }
    }

    fun writeTransactionsPdf(out: java.io.OutputStream) {
        val appSettings = vm.settings.value
        val syncPrefs = vm.syncPreferences.value
        val rows = filtered.map { tx ->
            val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
            val isPay = tx.type == TransactionType.PAYMENT.name ||
                tx.type == TransactionType.TRANSFER_PAYMENT.name ||
                tx.type == TransactionType.ADJUSTMENT_CREDIT.name
            PdfTransactionRow(
                date = Formatters.formatDate(tx.dateMillis, false),
                customerName = cName,
                typeLabel = tx.type,
                referenceNumber = tx.referenceNumber,
                amount = Formatters.formatAmount(tx.amount, currency),
                balanceAfter = Formatters.formatAmount(tx.balanceAfter, currency),
                isPayment = isPay,
                notes = tx.description
            )
        }
        vm.pdfGenerator.exportTransactionsReportPdf(
            output = out,
            reportTitle = strings.transactionHistory,
            storeName = appSettings.storeName.ifBlank { "Smart Ledger" },
            subtitle = "${filtered.size} ${if (strings.isArabic) "سجل معاملة" else "transaction record(s)"}",
            summaryPairs = listOf(
                strings.transactionHistory to "${filtered.size}",
                strings.date to Formatters.formatDate(System.currentTimeMillis(), false)
            ),
            rows = rows,
            isArabic = strings.isArabic,
            storeAddress = syncPrefs.merchantAddress,
            storeLogoPath = syncPrefs.merchantLogoPath
        )
    }

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out -> writeTransactionsPdf(out) }
            vm.postMessage(if (strings.isArabic) "تم حفظ سجل المعاملات بصيغة PDF" else "Transactions PDF saved")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.transactionHistory, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Row {
                    IconButton(
                        onClick = { savePdfLauncher.launch("Transactions_${System.currentTimeMillis()}.pdf") },
                        modifier = Modifier.testTag("save_transactions_pdf_button")
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = if (strings.isArabic) "حفظ PDF" else "Save PDF", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = {
                            val file = vm.pdfGenerator.createTempExportFile("Transactions_${System.currentTimeMillis()}.pdf")
                            FileOutputStream(file).use { out -> writeTransactionsPdf(out) }
                            vm.pdfGenerator.shareFile(file, "application/pdf", strings.transactionHistory)
                        },
                        modifier = Modifier.testTag("export_transactions_pdf_button")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = strings.exportPdf, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(strings.search) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = typeFilter == "ALL", onClick = { typeFilter = "ALL" }, label = { Text(if (strings.isArabic) "الكل" else "All") })
                FilterChip(selected = typeFilter == "DEBT", onClick = { typeFilter = "DEBT" }, label = { Text(if (strings.isArabic) "الديون" else "Debts") })
                FilterChip(selected = typeFilter == "PAYMENT", onClick = { typeFilter = "PAYMENT" }, label = { Text(if (strings.isArabic) "المدفوعات" else "Payments") })
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(filtered, key = { it.id }) { tx ->
                val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
                val isPay = tx.type == TransactionType.PAYMENT.name || tx.type == TransactionType.TRANSFER_PAYMENT.name || tx.type == TransactionType.ADJUSTMENT_CREDIT.name
                LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(tx.customerId)) }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(cName, fontWeight = FontWeight.Bold)
                            Text("${tx.description} • ${tx.type}", style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.formatDateTime(tx.dateMillis, strings.isArabic), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text((if (isPay) "-" else "+") + Formatters.formatAmount(tx.amount, currency), color = if (isPay) semantic.success else semantic.danger, fontWeight = FontWeight.Bold)
                            Text("${if (strings.isArabic) "الرصيد" else "Bal"}: ${Formatters.formatAmount(tx.balanceAfter, currency)}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CustomerBalancesScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    var tab by remember { mutableStateOf(BalanceStatus.OUTSTANDING) }

    val filtered = remember(customers, tab) {
        customers.filter { it.customer.status == CustomerStatus.ACTIVE.name && it.balanceStatus == tab }
            .sortedByDescending { kotlin.math.abs(it.currentBalance) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text(strings.customerBalances, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == BalanceStatus.OUTSTANDING, onClick = { tab = BalanceStatus.OUTSTANDING }, label = { Text(strings.outstandingBalances) })
                FilterChip(selected = tab == BalanceStatus.SETTLED, onClick = { tab = BalanceStatus.SETTLED }, label = { Text(strings.settledAccounts) })
                FilterChip(selected = tab == BalanceStatus.CREDIT, onClick = { tab = BalanceStatus.CREDIT }, label = { Text(strings.creditBalances) })
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(filtered, key = { it.customer.id }) { cs ->
                LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(cs.customer.id)) }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cs.customer.fullName, fontWeight = FontWeight.Bold)
                            Text(
                                "${strings.totalDebts}: ${Formatters.formatAmount(cs.totalDebts, currency)} | ${strings.totalPayments}: ${Formatters.formatAmount(cs.totalPayments, currency)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            Formatters.formatAmount(cs.currentBalance, currency),
                            fontWeight = FontWeight.Bold,
                            color = when (tab) {
                                BalanceStatus.OUTSTANDING -> semantic.danger
                                BalanceStatus.SETTLED -> semantic.success
                                BalanceStatus.CREDIT -> MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun OverdueDebtsScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    RemindersCenterScreen(vm = vm, onNavigate = onNavigate)
}

@Composable
fun RemindersCenterScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val evaluations by vm.reminderEvaluations.collectAsStateWithLifecycle()
    val remindersHistory by vm.reminders.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val templates by vm.smsTemplates.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val context = LocalContext.current

    var tab by remember { mutableStateOf("UPCOMING") } // UPCOMING, OVERDUE, HISTORY, CONFIG
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var daysBeforeText by remember { mutableStateOf(settings.reminderDaysBeforeDue.toString()) }
    var sendHourText by remember { mutableStateOf(settings.reminderHourOfDay.toString()) }
    var maxCountText by remember { mutableStateOf(settings.maxReminderCount.toString()) }
    var lastSyncedReminderSettings by remember { mutableStateOf<com.example.models.SettingsEntity?>(null) }

    LaunchedEffect(settings) {
        val prev = lastSyncedReminderSettings
        if (prev == null) {
            daysBeforeText = settings.reminderDaysBeforeDue.toString()
            sendHourText = settings.reminderHourOfDay.toString()
            maxCountText = settings.maxReminderCount.toString()
        } else {
            if (settings.reminderDaysBeforeDue != prev.reminderDaysBeforeDue) {
                daysBeforeText = settings.reminderDaysBeforeDue.toString()
            }
            if (settings.reminderHourOfDay != prev.reminderHourOfDay) {
                sendHourText = settings.reminderHourOfDay.toString()
            }
            if (settings.maxReminderCount != prev.maxReminderCount) {
                maxCountText = settings.maxReminderCount.toString()
            }
        }
        lastSyncedReminderSettings = settings
    }
    // Compliant reminder dispatch: always opens Messaging App (ACTION_SENDTO) or WhatsApp for user confirmation

    val customerMap = customers.associateBy { it.customer.id }
    val filteredEvaluations = remember(evaluations, tab) {
        when (tab) {
            "OVERDUE" -> evaluations.filter { it.phase == ReminderPhase.AFTER_DUE }
            "UPCOMING" -> evaluations.filter { it.phase == ReminderPhase.BEFORE_DUE || it.phase == ReminderPhase.ON_DUE }
            else -> evaluations
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.remindersCenter, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onNavigate(RemindersCenterRoute) }) { Text("${evaluations.size}") }
            }
            Text(
                text = if (strings.isArabic)
                    "يدعم التذكير قبل الاستحقاق (${settings.reminderDaysBeforeDue} يوم)، في يوم الاستحقاق، وبعد الاستحقاق، ويتوقف تلقائياً عند السداد الكامل."
                else
                    "Evaluates BEFORE_DUE (${settings.reminderDaysBeforeDue}d), ON_DUE, and AFTER_DUE reminders, and auto-stops once balance is paid.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == "UPCOMING", onClick = { tab = "UPCOMING" }, label = { Text(if (strings.isArabic) "قبل / يوم الاستحقاق" else "Due Soon / Today") })
                FilterChip(selected = tab == "OVERDUE", onClick = { tab = "OVERDUE" }, label = { Text(strings.overdueDebts) })
                FilterChip(selected = tab == "HISTORY", onClick = { tab = "HISTORY" }, label = { Text(if (strings.isArabic) "السابقة والمتوقفة" else "Previous & Stopped") })
                FilterChip(selected = tab == "CONFIG", onClick = { tab = "CONFIG" }, label = { Text(if (strings.isArabic) "ضبط التذكيرات" else "Schedule Config") })
            }
        }

        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryActionButton(
                    text = if (strings.isArabic) "فحص وإرسال تنبيه الآن" else "Evaluate & Notify Now",
                    icon = Icons.Default.NotificationsActive,
                    onClick = { vm.runOverdueWorkerNow() },
                    modifier = Modifier.weight(1f)
                )
                if (filteredEvaluations.isNotEmpty() && (tab == "UPCOMING" || tab == "OVERDUE")) {
                    val defaultTpl = templates.firstOrNull { it.isDefault }?.body ?: "مرحبًا {اسم_العميل}، رصيدك المستحق هو {الرصيد}."
                    PrimaryActionButton(
                        text = if (strings.isArabic) "تذكير (${selectedIds.size})" else "Remind (${selectedIds.size})",
                        icon = Icons.AutoMirrored.Filled.Send,
                        onClick = {
                            val targets = filteredEvaluations.filter { selectedIds.contains(it.summary.customer.id) && it.canSendNow }
                                .map { it.summary to SmsTemplateEngine.renderMessage(defaultTpl, it.summary, settings, currency) }
                            if (targets.isEmpty()) {
                                vm.postMessage(if (strings.isArabic) "اختر عملاء مؤهلين" else "Select eligible customers")
                            } else {
                                vm.sendBulkDirectSms(targets, markAsReminder = true)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        when (tab) {
            "CONFIG" -> {
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(if (strings.isArabic) "إعدادات التذكير التلقائي" else "Reminder Timing & Caps", fontWeight = FontWeight.Bold)
                            OutlinedTextField(daysBeforeText, { daysBeforeText = it }, label = { Text(if (strings.isArabic) "أيام التذكير قبل الاستحقاق" else "Days Before Due Date") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(sendHourText, { sendHourText = it }, label = { Text(if (strings.isArabic) "ساعة الإرسال المفضلة (0-23)" else "Preferred Send Hour (0-23)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(maxCountText, { maxCountText = it }, label = { Text(if (strings.isArabic) "الحد الأقصى لعدد التذكيرات" else "Max Reminders per Customer") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                            PrimaryActionButton(
                                text = strings.save,
                                onClick = {
                                    vm.updateSettings(
                                        settings.copy(
                                            reminderDaysBeforeDue = daysBeforeText.toIntOrNull()?.coerceIn(0, 30) ?: 2,
                                            reminderHourOfDay = sendHourText.toIntOrNull()?.coerceIn(0, 23) ?: 9,
                                            maxReminderCount = maxCountText.toIntOrNull()?.coerceIn(1, 20) ?: 3
                                        )
                                    )
                                    vm.postMessage(if (strings.isArabic) "تم حفظ إعدادات التذكير" else "Reminder settings saved")
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            "HISTORY" -> {
                if (remindersHistory.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
                else items(remindersHistory, key = { it.id }) { rem ->
                    val name = customerMap[rem.customerId]?.customer?.fullName ?: "#${rem.customerId}"
                    val pillColor = if (rem.status == "STOPPED_PAID") semantic.success else MaterialTheme.colorScheme.primary
                    LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(rem.customerId)) }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(name, fontWeight = FontWeight.Bold)
                                Text("${rem.timingPhase} • Count: ${rem.reminderCount} • ${Formatters.formatDateTime(rem.lastRemindedAtMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                            }
                            StatusPill(rem.status, pillColor, pillColor.copy(alpha = 0.14f))
                        }
                    }
                }
            }
            else -> {
                if (filteredEvaluations.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = if (strings.isArabic) "لا توجد تذكيرات مستحقة حالياً" else "No Pending Reminders",
                            subtitle = if (strings.isArabic) "الحسابات المسددة تتوقف تذكيراتها تلقائياً" else "Settled accounts stop reminders automatically"
                        )
                    }
                } else {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { selectedIds = filteredEvaluations.map { it.summary.customer.id }.toSet() }) { Text(strings.selectAll) }
                            TextButton(onClick = { selectedIds = emptySet() }) { Text(strings.clearSelection) }
                        }
                    }
                    items(filteredEvaluations, key = { it.summary.customer.id }) { ev ->
                        val cs = ev.summary
                        val isChecked = selectedIds.contains(cs.customer.id)
                        val phaseLabel = when (ev.phase) {
                            ReminderPhase.BEFORE_DUE -> if (strings.isArabic) "قبل الاستحقاق (${-ev.daysDelta} يوم)" else "Due in ${-ev.daysDelta}d"
                            ReminderPhase.ON_DUE -> if (strings.isArabic) "اليوم موعد الاستحقاق" else "Due Today"
                            ReminderPhase.AFTER_DUE -> if (strings.isArabic) "متأخر ${ev.daysDelta} يوم" else "${ev.daysDelta}d Overdue"
                        }
                        val phaseColor = when (ev.phase) {
                            ReminderPhase.AFTER_DUE -> semantic.danger
                            ReminderPhase.ON_DUE -> semantic.warning
                            ReminderPhase.BEFORE_DUE -> MaterialTheme.colorScheme.primary
                        }
                        val tplCategory = if (ev.phase == ReminderPhase.BEFORE_DUE) "BEFORE_DUE" else if (ev.phase == ReminderPhase.AFTER_DUE) "AFTER_DUE" else "REMINDER"
                        val phaseTemplate = templates.firstOrNull { it.category == tplCategory }
                            ?: templates.firstOrNull { it.isDefault }
                            ?: templates.firstOrNull()

                        LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(cs.customer.id)) }) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = {
                                        selectedIds = if (isChecked) selectedIds - cs.customer.id else selectedIds + cs.customer.id
                                    }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(cs.customer.fullName, fontWeight = FontWeight.Bold)
                                    Text("${strings.dueDate}: ${Formatters.formatDate(cs.customer.dueDateMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                                    Text(phaseLabel, style = MaterialTheme.typography.labelSmall, color = phaseColor)
                                    if (!ev.canSendNow) {
                                        Text(ev.blockedReason, style = MaterialTheme.typography.labelSmall, color = semantic.warning)
                                    }
                                }
                                StatusPill(Formatters.formatAmount(cs.currentBalance, currency), phaseColor, phaseColor.copy(alpha = 0.14f))
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Button(
                                    enabled = ev.canSendNow,
                                    onClick = {
                                        val tpl = phaseTemplate?.body ?: "مرحبًا {اسم_العميل}، رصيدك المستحق هو {الرصيد}."
                                        val msg = SmsTemplateEngine.renderMessage(tpl, cs, settings, currency)
                                        val method = runCatching { SmsMethod.valueOf(settings.defaultSmsMethod) }.getOrDefault(SmsMethod.INTENT_APP)
                                        val safeMethod = if (method == SmsMethod.WHATSAPP) SmsMethod.WHATSAPP else SmsMethod.INTENT_APP
                                        vm.sendSmsToCustomer(cs, msg, safeMethod, markAsReminder = true, reminderPhase = ev.phase, templateToRenderFresh = tpl)
                                    }
                                ) {
                                    Icon(Icons.Default.Sms, null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (strings.isArabic) "إرسال تذكير" else "Send Reminder")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
