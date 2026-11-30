package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.TransactionType
import com.example.reports.PdfTransactionRow
import com.example.reports.ReportingChartMode
import com.example.ui.MainViewModel
import com.example.ui.components.CategoryBreakdownCard
import com.example.ui.components.CustomerSelectorField
import com.example.ui.components.DatePickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.MonthlyTrendsChartCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun ReportsScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val metrics by vm.dashboardMetrics.collectAsStateWithLifecycle()
    val reportingState by vm.reportingDashboardState.collectAsStateWithLifecycle()
    val monthsWindow by vm.reportingMonthsWindow.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val customerMap = customers.associateBy { it.customer.id }

    var chartMode by remember { mutableStateOf(ReportingChartMode.AREA_TREND) }
    var startDateMillis by remember { mutableStateOf<Long?>(null) }
    var endDateMillis by remember { mutableStateOf<Long?>(null) }
    var selectedCustomerId by remember { mutableStateOf<Long?>(null) }
    var typeFilter by remember { mutableStateOf("ALL") }

    val filteredTx = remember(transactions, startDateMillis, endDateMillis, selectedCustomerId, typeFilter) {
        transactions.filter { tx ->
            val matchCust = selectedCustomerId == null || tx.customerId == selectedCustomerId
            val matchStart = startDateMillis == null || tx.dateMillis >= startDateMillis!!
            val matchEnd = endDateMillis == null || tx.dateMillis <= endDateMillis!! + 86_399_999L
            val matchType = when (typeFilter) {
                "DEBT" -> tx.type == TransactionType.DEBT.name || tx.type == TransactionType.OPENING_BALANCE.name
                "PAYMENT" -> tx.type == TransactionType.PAYMENT.name || tx.type == TransactionType.TRANSFER_PAYMENT.name
                else -> true
            }
            matchCust && matchStart && matchEnd && matchType
        }
    }

    val periodDebts = filteredTx.filter {
        it.type == TransactionType.DEBT.name || it.type == TransactionType.OPENING_BALANCE.name || it.type == TransactionType.ADJUSTMENT_DEBIT.name
    }.sumOf { it.amount }
    val periodPayments = filteredTx.filter {
        it.type == TransactionType.PAYMENT.name || it.type == TransactionType.TRANSFER_PAYMENT.name || it.type == TransactionType.ADJUSTMENT_CREDIT.name
    }.sumOf { it.amount }

    fun buildReportRows(): Pair<List<String>, List<List<String>>> {
        val headers = listOf("Date", "Customer", "Type", "Amount", "Balance After", "Description")
        val rows = filteredTx.map { tx ->
            val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
            listOf(
                Formatters.formatDate(tx.dateMillis, strings.isArabic),
                cName,
                tx.type,
                Formatters.formatAmount(tx.amount),
                Formatters.formatAmount(tx.balanceAfter),
                tx.description
            )
        }
        return headers to rows
    }

    fun writeReportsPdf(out: java.io.OutputStream) {
        val pdfRows = filteredTx.map { tx ->
            val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
            val isPay = tx.type == TransactionType.PAYMENT.name || tx.type == TransactionType.TRANSFER_PAYMENT.name || tx.type == TransactionType.ADJUSTMENT_CREDIT.name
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
            reportTitle = strings.reports,
            storeName = settings.storeName.ifBlank { "Smart Ledger" },
            subtitle = "${strings.totalCustomers}: ${metrics.totalCustomers} | ${strings.overdueCustomers}: ${metrics.overdueCustomersCount}",
            summaryPairs = listOf(
                (if (strings.isArabic) "دخل الفترة" else "Period Income") to Formatters.formatAmount(reportingState.totalPeriodIncome, currency),
                (if (strings.isArabic) "إنفاق الفترة" else "Period Spending") to Formatters.formatAmount(reportingState.totalPeriodSpending, currency),
                strings.totalDebts to Formatters.formatAmount(periodDebts, currency),
                strings.totalPayments to Formatters.formatAmount(periodPayments, currency)
            ),
            rows = pdfRows,
            isArabic = strings.isArabic
        )
    }

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out -> writeReportsPdf(out) }
            vm.postMessage(if (strings.isArabic) "تم حفظ التقرير بصيغة PDF" else "PDF report saved to device")
        }
    }
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) {
            val (h, r) = buildReportRows()
            context.contentResolver.openOutputStream(uri)?.use { out -> vm.tabularCodec.writeCsv(out, h, r) }
            vm.postMessage(if (strings.isArabic) "تم تصدير تقرير CSV" else "CSV report exported")
        }
    }
    val saveXlsxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri: Uri? ->
        if (uri != null) {
            val (h, r) = buildReportRows()
            context.contentResolver.openOutputStream(uri)?.use { out -> vm.tabularCodec.writeXlsx(out, "FinancialReport", h, r) }
            vm.postMessage(if (strings.isArabic) "تم تصدير تقرير Excel" else "Excel report exported")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(strings.reports, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = monthsWindow == 6,
                        onClick = { vm.setReportingMonthsWindow(6) },
                        label = { Text(if (strings.isArabic) "6 أشهر" else "6M") },
                        modifier = Modifier.testTag("period_6m_chip")
                    )
                    FilterChip(
                        selected = monthsWindow == 12,
                        onClick = { vm.setReportingMonthsWindow(12) },
                        label = { Text(if (strings.isArabic) "12 شهراً" else "12M") },
                        modifier = Modifier.testTag("period_12m_chip")
                    )
                }
            }
        }

        // Period Income & Spending Analytics KPIs
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = if (strings.isArabic) "دخل الفترة ($monthsWindow ش)" else "Period Income (${monthsWindow}M)",
                        value = Formatters.formatAmount(reportingState.totalPeriodIncome, currency),
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        accentColor = semantic.success,
                        containerColor = semantic.successContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = if (strings.isArabic) "إنفاق الفترة ($monthsWindow ش)" else "Period Spending (${monthsWindow}M)",
                        value = Formatters.formatAmount(reportingState.totalPeriodSpending, currency),
                        icon = Icons.AutoMirrored.Filled.TrendingDown,
                        accentColor = semantic.danger,
                        containerColor = semantic.dangerContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = if (strings.isArabic) "صافي التدفق النقدي" else "Net Cashflow",
                        value = Formatters.formatAmount(reportingState.netPeriodCashflow, currency),
                        icon = Icons.Default.AccountBalanceWallet,
                        accentColor = MaterialTheme.colorScheme.primary,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = if (strings.isArabic) "نسبة التحصيل" else "Collection Rate",
                        value = String.format(Locale.US, "%.1f%%", reportingState.collectionRatioPct),
                        icon = Icons.Default.Assessment,
                        accentColor = semantic.warning,
                        containerColor = semantic.warningContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Interactive Monthly Spending Trends & Income Patterns Chart
        item {
            MonthlyTrendsChartCard(
                series = reportingState.monthlySeries,
                chartMode = chartMode,
                onChartModeChange = { chartMode = it },
                currencySymbol = currency,
                isArabic = strings.isArabic
            )
        }

        // Monthly Pattern Insights + MoM Deltas
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (strings.isArabic) "مؤشرات الأنماط الشهرية" else "Monthly Pattern Insights",
                        fontWeight = FontWeight.Bold
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${if (strings.isArabic) "متوسط الدخل الشهري" else "Avg Monthly Income"}: ${Formatters.formatAmount(reportingState.avgMonthlyIncome, currency)}",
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
                            text = "${if (strings.isArabic) "متوسط الإنفاق الشهري" else "Avg Monthly Spending"}: ${Formatters.formatAmount(reportingState.avgMonthlySpending, currency)}",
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
                    Text(
                        text = "${if (strings.isArabic) "ذروة الدخل" else "Peak Income"}: ${reportingState.peakIncomeMonthLabel}  •  ${if (strings.isArabic) "ذروة الإنفاق" else "Peak Spending"}: ${reportingState.peakSpendingMonthLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Income & Spending Category Breakdown
        item {
            CategoryBreakdownCard(
                items = reportingState.categoryBreakdown,
                currencySymbol = currency,
                isArabic = strings.isArabic
            )
        }

        // Filters
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.filter, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DatePickerField(if (strings.isArabic) "من تاريخ" else "From", startDateMillis, { startDateMillis = it }, Modifier.weight(1f))
                        DatePickerField(if (strings.isArabic) "إلى تاريخ" else "To", endDateMillis, { endDateMillis = it }, Modifier.weight(1f))
                    }
                    CustomerSelectorField(customers, selectedCustomerId, { selectedCustomerId = it.customer.id }, if (strings.isArabic) "تصفية بالعميل (اختياري)" else "Filter by Customer")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = typeFilter == "ALL", onClick = { typeFilter = "ALL" }, label = { Text(if (strings.isArabic) "الكل" else "All") })
                        FilterChip(selected = typeFilter == "DEBT", onClick = { typeFilter = "DEBT" }, label = { Text(if (strings.isArabic) "الديون" else "Debts") })
                        FilterChip(selected = typeFilter == "PAYMENT", onClick = { typeFilter = "PAYMENT" }, label = { Text(if (strings.isArabic) "المدفوعات" else "Payments") })
                        FilterChip(selected = false, onClick = {
                            startDateMillis = null; endDateMillis = null; selectedCustomerId = null; typeFilter = "ALL"
                        }, label = { Text(strings.clearSelection) })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${if (strings.isArabic) "ديون الفترة" else "Filtered Debts"}: ${Formatters.formatAmount(periodDebts, currency)}", color = semantic.danger, fontWeight = FontWeight.Bold)
                        Text("${if (strings.isArabic) "تحصيل الفترة" else "Filtered Paid"}: ${Formatters.formatAmount(periodPayments, currency)}", color = semantic.success, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // PDFBox + CSV + Excel Export Buttons
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryActionButton(
                        text = if (strings.isArabic) "حفظ PDF" else "Save PDF",
                        icon = Icons.Default.SaveAlt,
                        onClick = { savePdfLauncher.launch("FinancialReport_${System.currentTimeMillis()}.pdf") },
                        modifier = Modifier.weight(1f).testTag("save_reports_pdf_button")
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "مشاركة PDF" else "Share PDF",
                        icon = Icons.Default.PictureAsPdf,
                        onClick = {
                            val file = vm.pdfGenerator.createTempExportFile("FinancialReport_${System.currentTimeMillis()}.pdf")
                            FileOutputStream(file).use { out -> writeReportsPdf(out) }
                            vm.pdfGenerator.shareFile(file, "application/pdf", strings.reports)
                        },
                        modifier = Modifier.weight(1f).testTag("export_reports_pdf_button")
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(
                        text = "CSV",
                        icon = Icons.Default.TableChart,
                        onClick = { saveCsvLauncher.launch("financial_report.csv") },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryActionButton(
                        text = "Excel",
                        icon = Icons.Default.TableChart,
                        onClick = { saveXlsxLauncher.launch("financial_report.xlsx") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (filteredTx.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(filteredTx.take(40), key = { it.id }) { tx ->
                val cName = customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}"
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("$cName • ${tx.type}", fontWeight = FontWeight.Bold)
                            Text("${tx.description} • ${Formatters.formatDate(tx.dateMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(Formatters.formatAmount(tx.amount, currency), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun AccountStatementScreen(
    vm: MainViewModel,
    preselectedCustomerId: Long? = null
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val allTx by vm.allTransactions.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var selectedCustomerId by remember(preselectedCustomerId) {
        mutableStateOf(preselectedCustomerId?.takeIf { it > 0 })
    }
    LaunchedEffect(preselectedCustomerId, customers) {
        val explicitId = preselectedCustomerId?.takeIf { it > 0 }
        if (explicitId != null) {
            if (selectedCustomerId == null) selectedCustomerId = explicitId
        } else if (selectedCustomerId == null || customers.none { it.customer.id == selectedCustomerId }) {
            selectedCustomerId = customers.firstOrNull()?.customer?.id
        }
    }
    var fromMillis by remember { mutableStateOf<Long?>(null) }
    var toMillis by remember { mutableStateOf<Long?>(null) }

    val selectedSummary = customers.firstOrNull { it.customer.id == selectedCustomerId }
    val statementTx = remember(allTx, selectedCustomerId, fromMillis, toMillis) {
        allTx.filter { tx ->
            tx.customerId == selectedCustomerId &&
                (fromMillis == null || tx.dateMillis >= fromMillis!!) &&
                (toMillis == null || tx.dateMillis <= toMillis!! + 86_399_999L)
        }.sortedWith(compareBy({ it.dateMillis }, { it.id }))
    }

    fun buildRows(): Pair<List<String>, List<List<String>>> {
        val headers = listOf("Date", "Type", "Description", "Amount", "Balance After")
        val rows = statementTx.map { tx ->
            listOf(
                Formatters.formatDate(tx.dateMillis, strings.isArabic),
                tx.type,
                tx.description,
                Formatters.formatAmount(tx.amount),
                Formatters.formatAmount(tx.balanceAfter)
            )
        }
        return headers to rows
    }

    val saveStatementPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val cs = selectedSummary ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            val (h, r) = buildRows()
            context.contentResolver.openOutputStream(uri)?.use { out ->
                vm.pdfGenerator.generateReportPdf(
                    output = out,
                    title = "${strings.accountStatements} - ${cs.customer.fullName}",
                    subtitle = "${cs.customer.phone} • ${cs.customer.accountNumber}",
                    summaryPairs = listOf(
                        strings.totalDebts to Formatters.formatAmount(cs.totalDebts, currency),
                        strings.totalPayments to Formatters.formatAmount(cs.totalPayments, currency),
                        strings.currentBalance to Formatters.formatAmount(cs.currentBalance, currency)
                    ),
                    headers = h,
                    rows = r,
                    isArabic = strings.isArabic
                )
            }
            vm.postMessage(if (strings.isArabic) "تم حفظ كشف الحساب PDF" else "Account statement PDF saved")
        }
    }
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) {
            val (h, r) = buildRows()
            context.contentResolver.openOutputStream(uri)?.use { out -> vm.tabularCodec.writeCsv(out, h, r) }
            vm.postMessage(if (strings.isArabic) "تم تصدير كشف الحساب CSV" else "Statement CSV exported")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.accountStatements, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CustomerSelectorField(customers, selectedCustomerId, { selectedCustomerId = it.customer.id }, if (strings.isArabic) "اختر العميل" else "Select Customer")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DatePickerField(if (strings.isArabic) "من" else "From", fromMillis, { fromMillis = it }, Modifier.weight(1f))
                        DatePickerField(if (strings.isArabic) "إلى" else "To", toMillis, { toMillis = it }, Modifier.weight(1f))
                    }
                    selectedSummary?.let { cs ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${strings.totalDebts}: ${Formatters.formatAmount(cs.totalDebts, currency)}", color = semantic.danger, fontWeight = FontWeight.Bold)
                            Text("${strings.totalPayments}: ${Formatters.formatAmount(cs.totalPayments, currency)}", color = semantic.success, fontWeight = FontWeight.Bold)
                        }
                        Text("${strings.currentBalance}: ${Formatters.formatAmount(cs.currentBalance, currency)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrimaryActionButton(
                                    text = if (strings.isArabic) "حفظ PDF" else "Save PDF",
                                    icon = Icons.Default.SaveAlt,
                                    onClick = { saveStatementPdfLauncher.launch("Statement_${cs.customer.id}.pdf") },
                                    modifier = Modifier.weight(1f).testTag("save_account_statement_pdf_button")
                                )
                                SecondaryActionButton(
                                    text = if (strings.isArabic) "مشاركة PDF" else "Share PDF",
                                    icon = Icons.Default.PictureAsPdf,
                                    onClick = {
                                        val file = vm.pdfGenerator.createTempExportFile("Statement_${cs.customer.id}.pdf")
                                        val (h, r) = buildRows()
                                        FileOutputStream(file).use { out ->
                                            vm.pdfGenerator.generateReportPdf(
                                                output = out,
                                                title = "${strings.accountStatements} - ${cs.customer.fullName}",
                                                subtitle = "${cs.customer.phone} • ${cs.customer.accountNumber}",
                                                summaryPairs = listOf(
                                                    strings.totalDebts to Formatters.formatAmount(cs.totalDebts, currency),
                                                    strings.totalPayments to Formatters.formatAmount(cs.totalPayments, currency),
                                                    strings.currentBalance to Formatters.formatAmount(cs.currentBalance, currency)
                                                ),
                                                headers = h,
                                                rows = r,
                                                isArabic = strings.isArabic
                                            )
                                        }
                                        vm.pdfGenerator.shareFile(file, "application/pdf", cs.customer.fullName)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryActionButton(
                                    text = "CSV",
                                    icon = Icons.Default.TableChart,
                                    onClick = { saveCsvLauncher.launch("statement_${cs.customer.id}.csv") },
                                    modifier = Modifier.weight(1f)
                                )
                                SecondaryActionButton(
                                    text = strings.share,
                                    icon = Icons.Default.Share,
                                    onClick = {
                                        val text = buildString {
                                            appendLine("${strings.accountStatements}: ${cs.customer.fullName}")
                                            appendLine("${strings.totalDebts}: ${Formatters.formatAmount(cs.totalDebts, currency)}")
                                            appendLine("${strings.totalPayments}: ${Formatters.formatAmount(cs.totalPayments, currency)}")
                                            appendLine("${strings.currentBalance}: ${Formatters.formatAmount(cs.currentBalance, currency)}")
                                            statementTx.forEach { tx ->
                                                appendLine("${Formatters.formatDate(tx.dateMillis, strings.isArabic)} | ${tx.type} | ${tx.amount} | Bal: ${tx.balanceAfter}")
                                            }
                                        }
                                        vm.pdfGenerator.shareText(text, cs.customer.fullName)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
        if (statementTx.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(statementTx, key = { it.id }) { tx ->
                val isPay = tx.type == TransactionType.PAYMENT.name || tx.type == TransactionType.TRANSFER_PAYMENT.name || tx.type == TransactionType.ADJUSTMENT_CREDIT.name
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(tx.description.ifBlank { tx.type }, fontWeight = FontWeight.Bold)
                            Text("${Formatters.formatDate(tx.dateMillis, strings.isArabic)} • ${tx.type}", style = MaterialTheme.typography.bodySmall)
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
