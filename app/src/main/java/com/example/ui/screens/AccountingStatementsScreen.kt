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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.ui.MainViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GradientHeroBanner
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.StatusPill
import com.example.ui.navigation.CustomerDetailsRoute
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import java.io.FileOutputStream
import java.util.Locale

private enum class StatementTab {
    INCOME_STATEMENT,
    BALANCE_SHEET,
    TRIAL_BALANCE,
    AR_AGING,
    CASH_FLOW,
    JOURNAL_LEDGER,
    CHART_OF_ACCOUNTS
}

@Composable
fun AccountingStatementsScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val state by vm.accountingStatementsState.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val syncPrefs by vm.syncPreferences.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    var activeTab by remember { mutableStateOf(StatementTab.INCOME_STATEMENT) }

    fun buildStatementPdfData(): Quad<String, List<String>, List<List<String>>, List<Pair<String, String>>> {
        return when (activeTab) {
            StatementTab.INCOME_STATEMENT -> {
                val pnl = state.incomeStatement
                Quad(
                    if (strings.isArabic) "قائمة الدخل (الأرباح والخسائر)" else "Income Statement (Profit & Loss)",
                    listOf(if (strings.isArabic) "البند" else "Line Item", if (strings.isArabic) "المبلغ" else "Amount"),
                    listOf(
                        listOf(if (strings.isArabic) "إجمالي مبيعات الفواتير" else "Gross Invoice Sales", Formatters.formatAmount(pnl.grossInvoiceSales, currency)),
                        listOf(if (strings.isArabic) "الخصومات" else "Sales Discounts", Formatters.formatAmount(-pnl.salesDiscounts, currency)),
                        listOf(if (strings.isArabic) "صافي مبيعات الفواتير" else "Net Invoice Sales", Formatters.formatAmount(pnl.netInvoiceSales, currency)),
                        listOf(if (strings.isArabic) "ديون ومبيعات آجلة مباشرة" else "Direct Credit Debts", Formatters.formatAmount(pnl.directCreditDebts, currency)),
                        listOf(if (strings.isArabic) "إيرادات أخرى" else "Other Income", Formatters.formatAmount(pnl.otherIncome, currency)),
                        listOf(if (strings.isArabic) "إجمالي الإيرادات" else "Total Revenue", Formatters.formatAmount(pnl.totalRevenue, currency)),
                        listOf(if (strings.isArabic) "تكلفة البضاعة المباعة" else "Cost of Goods Sold (COGS)", Formatters.formatAmount(pnl.costOfGoodsSold, currency)),
                        listOf(if (strings.isArabic) "مجمل الربح" else "Gross Profit", Formatters.formatAmount(pnl.grossProfit, currency)),
                        listOf(if (strings.isArabic) "المصروفات التشغيلية" else "Operating Expenses", Formatters.formatAmount(pnl.operatingExpenses, currency)),
                        listOf(if (strings.isArabic) "صافي الربح / الخسارة" else "Net Profit / Loss", Formatters.formatAmount(pnl.netProfit, currency))
                    ),
                    listOf(
                        (if (strings.isArabic) "إجمالي الإيرادات" else "Total Revenue") to Formatters.formatAmount(pnl.totalRevenue, currency),
                        (if (strings.isArabic) "صافي الربح" else "Net Profit") to Formatters.formatAmount(pnl.netProfit, currency)
                    )
                )
            }
            StatementTab.BALANCE_SHEET -> {
                val bs = state.balanceSheet
                Quad(
                    if (strings.isArabic) "الميزانية العمومية" else "Balance Sheet (Financial Position)",
                    listOf(if (strings.isArabic) "البند" else "Account", if (strings.isArabic) "الرصيد" else "Balance"),
                    listOf(
                        listOf(if (strings.isArabic) "النقدية والبنوك (أصول)" else "Cash & Bank Accounts (Asset)", Formatters.formatAmount(bs.cashAndBankAssets, currency)),
                        listOf(if (strings.isArabic) "الذمم المدينة / العملاء (أصول)" else "Accounts Receivable (Asset)", Formatters.formatAmount(bs.accountsReceivable, currency)),
                        listOf(if (strings.isArabic) "قيمة المخزون (أصول)" else "Inventory Valuation (Asset)", Formatters.formatAmount(bs.inventoryValuation, currency)),
                        listOf(if (strings.isArabic) "إجمالي الأصول" else "Total Assets", Formatters.formatAmount(bs.totalAssets, currency)),
                        listOf(if (strings.isArabic) "أرصدة دائنة للعملاء (التزام)" else "Customer Credit Advances (Liability)", Formatters.formatAmount(bs.customerCreditLiabilities, currency)),
                        listOf(if (strings.isArabic) "ضرائب مستحقة (التزام)" else "Tax Payable (Liability)", Formatters.formatAmount(bs.taxPayable, currency)),
                        listOf(if (strings.isArabic) "رأس المال الافتتاحي" else "Initial Capital", Formatters.formatAmount(bs.initialCapital, currency)),
                        listOf(if (strings.isArabic) "الأرباح المحتجزة والتسويات" else "Retained Earnings & Adjustments", Formatters.formatAmount(bs.retainedEquity, currency)),
                        listOf(if (strings.isArabic) "إجمالي الالتزامات وحقوق الملكية" else "Total Liabilities & Equity", Formatters.formatAmount(bs.totalLiabilitiesAndEquity, currency))
                    ),
                    listOf(
                        (if (strings.isArabic) "إجمالي الأصول" else "Total Assets") to Formatters.formatAmount(bs.totalAssets, currency),
                        (if (strings.isArabic) "الالتزامات وحقوق الملكية" else "Liab. & Equity") to Formatters.formatAmount(bs.totalLiabilitiesAndEquity, currency)
                    )
                )
            }
            StatementTab.TRIAL_BALANCE -> {
                Quad(
                    if (strings.isArabic) "ميزان المراجعة" else "Trial Balance",
                    listOf(
                        if (strings.isArabic) "الرمز" else "Code",
                        if (strings.isArabic) "الحساب" else "Account",
                        if (strings.isArabic) "مدين" else "Debit",
                        if (strings.isArabic) "دائن" else "Credit"
                    ),
                    state.trialBalance.map {
                        listOf(
                            it.code,
                            if (strings.isArabic) it.accountNameAr else it.accountNameEn,
                            Formatters.formatAmount(it.debit, currency),
                            Formatters.formatAmount(it.credit, currency)
                        )
                    },
                    listOf(
                        (if (strings.isArabic) "إجمالي المدين" else "Total Debit") to Formatters.formatAmount(state.trialTotalDebit, currency),
                        (if (strings.isArabic) "إجمالي الدائن" else "Total Credit") to Formatters.formatAmount(state.trialTotalCredit, currency)
                    )
                )
            }
            StatementTab.AR_AGING -> {
                Quad(
                    if (strings.isArabic) "تقرير أعمار الديون" else "Accounts Receivable Aging",
                    listOf(
                        if (strings.isArabic) "العميل" else "Customer",
                        if (strings.isArabic) "الهاتف" else "Phone",
                        if (strings.isArabic) "أيام التأخير" else "Days Overdue",
                        if (strings.isArabic) "الرصيد" else "Balance"
                    ),
                    state.agingCustomers.map {
                        listOf(it.customerName, it.phone, "${it.daysOverdue}", Formatters.formatAmount(it.balance, currency))
                    },
                    state.agingBuckets.take(2).map {
                        (if (strings.isArabic) it.labelAr else it.labelEn) to Formatters.formatAmount(it.totalAmount, currency)
                    }
                )
            }
            StatementTab.CASH_FLOW -> {
                val cf = state.cashFlow
                Quad(
                    if (strings.isArabic) "قائمة التدفقات النقدية" else "Cash Flow Statement",
                    listOf(if (strings.isArabic) "البند" else "Item", if (strings.isArabic) "المبلغ" else "Amount"),
                    listOf(
                        listOf(if (strings.isArabic) "تحصيلات العملاء النقدية والبنكية" else "Customer Collections Inflow", Formatters.formatAmount(cf.collectionsInflow, currency)),
                        listOf(if (strings.isArabic) "إيرادات أخرى ومقبوضات" else "Other Operating Receipts", Formatters.formatAmount(cf.otherIncomeInflow, currency)),
                        listOf(if (strings.isArabic) "المصروفات التشغيلية المدفوعة" else "Operating Expenses Outflow", "-${Formatters.formatAmount(cf.operatingExpensesOutflow, currency)}"),
                        listOf(if (strings.isArabic) "صافي التدفق النقدي التشغيلي" else "Net Operating Cash Flow", Formatters.formatAmount(cf.netOperatingCashFlow, currency)),
                        listOf(if (strings.isArabic) "الرصيد النقدي الافتتاحي" else "Opening Cash & Bank Capital", Formatters.formatAmount(cf.openingCashCapital, currency)),
                        listOf(if (strings.isArabic) "رصيد النقدية والبنوك الختامي" else "Ending Cash & Bank Position", Formatters.formatAmount(cf.endingCashAndBank, currency))
                    ),
                    listOf(
                        (if (strings.isArabic) "صافي التدفق" else "Net Cash Flow") to Formatters.formatAmount(cf.netOperatingCashFlow, currency),
                        (if (strings.isArabic) "الرصيد الختامي" else "Ending Cash") to Formatters.formatAmount(cf.endingCashAndBank, currency)
                    )
                )
            }
            StatementTab.JOURNAL_LEDGER -> {
                Quad(
                    if (strings.isArabic) "دفتر اليومية العام (القيد المزدوج)" else "General Ledger Journal",
                    listOf(
                        if (strings.isArabic) "المرجع" else "Ref",
                        if (strings.isArabic) "المدين" else "Debit Account",
                        if (strings.isArabic) "الدائن" else "Credit Account",
                        if (strings.isArabic) "المبلغ" else "Amount"
                    ),
                    state.journalEntries.take(80).map { j ->
                        listOf(
                            j.referenceNumber,
                            if (strings.isArabic) j.debitAccountAr else j.debitAccountEn,
                            if (strings.isArabic) j.creditAccountAr else j.creditAccountEn,
                            Formatters.formatAmount(j.amount, currency)
                        )
                    },
                    listOf(
                        (if (strings.isArabic) "عدد القيود" else "Journal Entries") to "${state.journalEntries.size}",
                        (if (strings.isArabic) "ضرائب مستحقة" else "VAT Tax") to Formatters.formatAmount(state.taxSummary.taxCollected, currency)
                    )
                )
            }
            StatementTab.CHART_OF_ACCOUNTS -> {
                Quad(
                    if (strings.isArabic) "دليل الحسابات والضرائب" else "Chart of Accounts & Tax Summary",
                    listOf(
                        if (strings.isArabic) "الرمز" else "Code",
                        if (strings.isArabic) "الحساب" else "Account",
                        if (strings.isArabic) "التصنيف" else "Category",
                        if (strings.isArabic) "الرصيد" else "Balance"
                    ),
                    state.chartOfAccounts.map { row ->
                        listOf(
                            row.code,
                            if (strings.isArabic) row.nameAr else row.nameEn,
                            if (strings.isArabic) row.categoryAr else row.categoryEn,
                            Formatters.formatAmount(row.balance, currency)
                        )
                    },
                    listOf(
                        (if (strings.isArabic) "عدد الحسابات" else "Accounts") to "${state.chartOfAccounts.size}",
                        (if (strings.isArabic) "إجمالي الضريبة" else "VAT Collected") to Formatters.formatAmount(state.taxSummary.taxCollected, currency)
                    )
                )
            }
        }
    }

    fun writeStatementPdf(out: java.io.OutputStream) {
        val store = settings.storeName.ifBlank { "Smart Ledger" }
        val (title, headers, rows, summaries) = buildStatementPdfData()
        vm.pdfGenerator.generateReportPdf(
            output = out,
            title = title,
            subtitle = "$store • ${Formatters.formatDate(System.currentTimeMillis(), strings.isArabic)}",
            summaryPairs = summaries,
            headers = headers,
            rows = rows,
            isArabic = strings.isArabic,
            storeName = store,
            storeAddress = syncPrefs.merchantAddress,
            storeLogoPath = syncPrefs.merchantLogoPath
        )
    }

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        if (uri != null) {
            context.contentResolver.openOutputStream(uri)?.use { out -> writeStatementPdf(out) }
            vm.postMessage(if (strings.isArabic) "تم حفظ القائمة المالية بصيغة PDF" else "Financial statement PDF saved")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.accountingStatements, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Row {
                    IconButton(
                        onClick = { savePdfLauncher.launch("Statement_${activeTab.name}_${System.currentTimeMillis()}.pdf") },
                        modifier = Modifier.testTag("save_statement_pdf_btn")
                    ) {
                        Icon(Icons.Default.SaveAlt, contentDescription = if (strings.isArabic) "حفظ PDF" else "Save PDF", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = {
                            val title = buildStatementPdfData().first
                            val file = vm.pdfGenerator.createTempExportFile("Statement_${activeTab.name}_${System.currentTimeMillis()}.pdf")
                            FileOutputStream(file).use { out -> writeStatementPdf(out) }
                            vm.pdfGenerator.shareFile(file, "application/pdf", title)
                        },
                        modifier = Modifier.testTag("export_statement_pdf_btn")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = strings.exportPdf, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeTab == StatementTab.INCOME_STATEMENT,
                    onClick = { activeTab = StatementTab.INCOME_STATEMENT },
                    label = { Text(if (strings.isArabic) "قائمة الدخل" else "Income Statement") },
                    modifier = Modifier.testTag("tab_income_statement")
                )
                FilterChip(
                    selected = activeTab == StatementTab.BALANCE_SHEET,
                    onClick = { activeTab = StatementTab.BALANCE_SHEET },
                    label = { Text(if (strings.isArabic) "الميزانية العمومية" else "Balance Sheet") },
                    modifier = Modifier.testTag("tab_balance_sheet")
                )
                FilterChip(
                    selected = activeTab == StatementTab.TRIAL_BALANCE,
                    onClick = { activeTab = StatementTab.TRIAL_BALANCE },
                    label = { Text(if (strings.isArabic) "ميزان المراجعة" else "Trial Balance") },
                    modifier = Modifier.testTag("tab_trial_balance")
                )
                FilterChip(
                    selected = activeTab == StatementTab.AR_AGING,
                    onClick = { activeTab = StatementTab.AR_AGING },
                    label = { Text(if (strings.isArabic) "أعمار الديون" else "AR Aging") },
                    modifier = Modifier.testTag("tab_ar_aging")
                )
                FilterChip(
                    selected = activeTab == StatementTab.CASH_FLOW,
                    onClick = { activeTab = StatementTab.CASH_FLOW },
                    label = { Text(if (strings.isArabic) "التدفقات النقدية" else "Cash Flow") },
                    modifier = Modifier.testTag("tab_cash_flow")
                )
                FilterChip(
                    selected = activeTab == StatementTab.JOURNAL_LEDGER,
                    onClick = { activeTab = StatementTab.JOURNAL_LEDGER },
                    label = { Text(if (strings.isArabic) "دفتر اليومية" else "General Ledger") },
                    modifier = Modifier.testTag("tab_journal_ledger")
                )
                FilterChip(
                    selected = activeTab == StatementTab.CHART_OF_ACCOUNTS,
                    onClick = { activeTab = StatementTab.CHART_OF_ACCOUNTS },
                    label = { Text(if (strings.isArabic) "دليل الحسابات والضريبة" else "Chart & Tax") },
                    modifier = Modifier.testTag("tab_chart_accounts")
                )
            }
        }

        when (activeTab) {
            StatementTab.INCOME_STATEMENT -> {
                val pnl = state.incomeStatement
                item {
                    GradientHeroBanner(
                        title = if (strings.isArabic) "صافي الربح / الخسارة" else "Net Profit / Loss",
                        subtitle = if (strings.isArabic) "هامش الربح: ${String.format(Locale.US, "%.1f%%", pnl.netMarginPct)}" else "Net Margin: ${String.format(Locale.US, "%.1f%%", pnl.netMarginPct)}",
                        primaryLabel = if (strings.isArabic) "إجمالي الإيرادات" else "Total Revenue",
                        primaryValue = Formatters.formatAmount(pnl.netProfit, currency)
                    ) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${if (strings.isArabic) "الإيرادات" else "Revenue"}: ${Formatters.formatAmount(pnl.totalRevenue, currency)} • ${if (strings.isArabic) "مجمل الربح" else "Gross Profit"}: ${Formatters.formatAmount(pnl.grossProfit, currency)}",
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatementRow(if (strings.isArabic) "إجمالي مبيعات الفواتير" else "Gross Invoice Sales", Formatters.formatAmount(pnl.grossInvoiceSales, currency))
                            StatementRow(if (strings.isArabic) "الخصومات المسموح بها" else "Sales Discounts", "-${Formatters.formatAmount(pnl.salesDiscounts, currency)}", semantic.warning)
                            StatementRow(if (strings.isArabic) "صافي مبيعات الفواتير" else "Net Invoice Sales", Formatters.formatAmount(pnl.netInvoiceSales, currency), bold = true)
                            StatementRow(if (strings.isArabic) "مبيعات وديون آجلة مباشرة" else "Direct Credit Debts", Formatters.formatAmount(pnl.directCreditDebts, currency))
                            StatementRow(if (strings.isArabic) "إيرادات إضافية وسندات" else "Other Income & Receipts", Formatters.formatAmount(pnl.otherIncome, currency))
                            HorizontalDivider()
                            StatementRow(if (strings.isArabic) "إجمالي الإيرادات" else "Total Revenue", Formatters.formatAmount(pnl.totalRevenue, currency), semantic.success, bold = true)
                            StatementRow(if (strings.isArabic) "تكلفة البضاعة المباعة (COGS)" else "Cost of Goods Sold (COGS)", "-${Formatters.formatAmount(pnl.costOfGoodsSold, currency)}", semantic.danger)
                            StatementRow(if (strings.isArabic) "مجمل الربح" else "Gross Profit", Formatters.formatAmount(pnl.grossProfit, currency), MaterialTheme.colorScheme.primary, bold = true)
                            StatementRow(if (strings.isArabic) "المصروفات التشغيلية" else "Operating Expenses", "-${Formatters.formatAmount(pnl.operatingExpenses, currency)}", semantic.danger)
                            HorizontalDivider()
                            StatementRow(
                                if (strings.isArabic) "صافي الربح / الخسارة" else "Net Profit / Loss",
                                Formatters.formatAmount(pnl.netProfit, currency),
                                if (pnl.netProfit >= 0) semantic.success else semantic.danger,
                                bold = true
                            )
                            if (pnl.taxCollected > 0.005) {
                                StatementRow(if (strings.isArabic) "ضرائب محصلة (معلوماتي)" else "Tax Collected (Memo)", Formatters.formatAmount(pnl.taxCollected, currency))
                            }
                        }
                    }
                }
            }

            StatementTab.BALANCE_SHEET -> {
                val bs = state.balanceSheet
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricCard(
                            title = if (strings.isArabic) "إجمالي الأصول" else "Total Assets",
                            value = Formatters.formatAmount(bs.totalAssets, currency),
                            icon = Icons.Default.AccountBalance,
                            accentColor = semantic.success,
                            containerColor = semantic.successContainer,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = if (strings.isArabic) "الالتزامات وحقوق الملكية" else "Liabilities & Equity",
                            value = Formatters.formatAmount(bs.totalLiabilitiesAndEquity, currency),
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            accentColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (strings.isArabic) "الأصول (Assets)" else "Assets", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            StatementRow(if (strings.isArabic) "النقدية والبنوك" else "Cash & Bank Accounts", Formatters.formatAmount(bs.cashAndBankAssets, currency))
                            StatementRow(if (strings.isArabic) "الذمم المدينة (ديون العملاء)" else "Accounts Receivable", Formatters.formatAmount(bs.accountsReceivable, currency))
                            StatementRow(if (strings.isArabic) "قيمة المخزون السلعي" else "Inventory Valuation", Formatters.formatAmount(bs.inventoryValuation, currency))
                            HorizontalDivider()
                            StatementRow(if (strings.isArabic) "إجمالي الأصول" else "Total Assets", Formatters.formatAmount(bs.totalAssets, currency), semantic.success, bold = true)
                        }
                    }
                }
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (strings.isArabic) "الالتزامات وحقوق الملكية" else "Liabilities & Owner Equity", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            StatementRow(if (strings.isArabic) "أرصدة دائنة للعملاء" else "Customer Credit Advances", Formatters.formatAmount(bs.customerCreditLiabilities, currency))
                            StatementRow(if (strings.isArabic) "الضرائب المستحقة" else "Taxes Payable", Formatters.formatAmount(bs.taxPayable, currency))
                            StatementRow(if (strings.isArabic) "رأس المال والأرصدة الافتتاحية" else "Initial Capital & Opening", Formatters.formatAmount(bs.initialCapital, currency))
                            StatementRow(if (strings.isArabic) "الأرباح المحتجزة والتسويات" else "Retained Earnings & Adjustments", Formatters.formatAmount(bs.retainedEquity, currency))
                            HorizontalDivider()
                            StatementRow(if (strings.isArabic) "إجمالي الالتزامات وحقوق الملكية" else "Total Liabilities & Equity", Formatters.formatAmount(bs.totalLiabilitiesAndEquity, currency), MaterialTheme.colorScheme.primary, bold = true)
                        }
                    }
                }
            }

            StatementTab.TRIAL_BALANCE -> {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMetricCard(
                            title = if (strings.isArabic) "إجمالي المدين" else "Total Debit",
                            value = Formatters.formatAmount(state.trialTotalDebit, currency),
                            icon = Icons.Default.AccountBalance,
                            accentColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = if (strings.isArabic) "إجمالي الدائن" else "Total Credit",
                            value = Formatters.formatAmount(state.trialTotalCredit, currency),
                            icon = Icons.AutoMirrored.Filled.TrendingUp,
                            accentColor = semantic.success,
                            containerColor = semantic.successContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                items(state.trialBalance, key = { it.code }) { line ->
                    LedgerCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${line.code} • ${if (strings.isArabic) line.accountNameAr else line.accountNameEn}", fontWeight = FontWeight.Bold)
                                Text(
                                    "${if (strings.isArabic) "مدين" else "Dr"}: ${Formatters.formatAmount(line.debit, currency)} | ${if (strings.isArabic) "دائن" else "Cr"}: ${Formatters.formatAmount(line.credit, currency)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = Formatters.formatAmount(line.netBalance, currency),
                                textColor = if (line.netBalance >= 0) MaterialTheme.colorScheme.primary else semantic.success,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }
                }
            }

            StatementTab.AR_AGING -> {
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (strings.isArabic) "توزيع أعمار الذمم المدينة" else "Receivables Aging Summary", fontWeight = FontWeight.Bold)
                            state.agingBuckets.forEach { bucket ->
                                val tint = when (bucket.bucketKey) {
                                    "CURRENT" -> semantic.success
                                    "DAYS_1_30" -> semantic.warning
                                    else -> semantic.danger
                                }
                                StatementRow(
                                    "${if (strings.isArabic) bucket.labelAr else bucket.labelEn} (${bucket.customerCount})",
                                    Formatters.formatAmount(bucket.totalAmount, currency),
                                    tint
                                )
                            }
                        }
                    }
                }
                if (state.agingCustomers.isEmpty()) {
                    item { EmptyStateCard(strings.noDataYet, if (strings.isArabic) "لا توجد ذمم مدينة مستحقة" else "No open receivables") }
                } else {
                    items(state.agingCustomers, key = { it.customerId }) { row ->
                        val color = if (row.daysOverdue == 0) semantic.success else if (row.daysOverdue <= 30) semantic.warning else semantic.danger
                        LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(row.customerId)) }) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.customerName, fontWeight = FontWeight.Bold)
                                    Text(
                                        if (row.daysOverdue == 0) (if (strings.isArabic) "غير متأخر" else "Current")
                                        else (if (strings.isArabic) "متأخر ${row.daysOverdue} يوم" else "${row.daysOverdue}d overdue"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = color
                                    )
                                }
                                StatusPill(Formatters.formatAmount(row.balance, currency), color, color.copy(alpha = 0.14f))
                            }
                        }
                    }
                }
            }

            StatementTab.CASH_FLOW -> {
                val cf = state.cashFlow
                item {
                    GradientHeroBanner(
                        title = if (strings.isArabic) "صافي التدفق النقدي التشغيلي" else "Net Operating Cash Flow",
                        subtitle = if (strings.isArabic) "حركة النقدية والبنوك الفعلية" else "Actual Cash & Bank Position",
                        primaryLabel = if (strings.isArabic) "رصيد النقدية الختامي" else "Ending Cash & Bank",
                        primaryValue = Formatters.formatAmount(cf.endingCashAndBank, currency)
                    ) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${if (strings.isArabic) "التدفق التشغيلي" else "Net Operating"}: ${Formatters.formatAmount(cf.netOperatingCashFlow, currency)}",
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.9f)
                        )
                    }
                }
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatementRow(if (strings.isArabic) "تحصيلات العملاء والحوالات" else "Customer Collections & Transfers", Formatters.formatAmount(cf.collectionsInflow, currency), semantic.success)
                            StatementRow(if (strings.isArabic) "إيرادات وسندات قبض أخرى" else "Other Operating Receipts", Formatters.formatAmount(cf.otherIncomeInflow, currency), semantic.success)
                            StatementRow(if (strings.isArabic) "إجمالي التدفقات الداخلة" else "Total Operating Inflows", Formatters.formatAmount(cf.totalOperatingInflows, currency), bold = true)
                            StatementRow(if (strings.isArabic) "المصروفات وسندات الصرف" else "Operating Expenses & Disbursements", "-${Formatters.formatAmount(cf.operatingExpensesOutflow, currency)}", semantic.danger)
                            HorizontalDivider()
                            StatementRow(
                                if (strings.isArabic) "صافي التدفق النقدي" else "Net Operating Cash Flow",
                                Formatters.formatAmount(cf.netOperatingCashFlow, currency),
                                if (cf.netOperatingCashFlow >= 0) semantic.success else semantic.danger,
                                bold = true
                            )
                            StatementRow(if (strings.isArabic) "الأرصدة الافتتاحية للخزينة والبنوك" else "Opening Cash & Bank Capital", Formatters.formatAmount(cf.openingCashCapital, currency))
                            StatementRow(if (strings.isArabic) "الرصيد النقدي والبنكي الختامي" else "Ending Cash & Bank Position", Formatters.formatAmount(cf.endingCashAndBank, currency), MaterialTheme.colorScheme.primary, bold = true)
                        }
                    }
                }
            }

            StatementTab.JOURNAL_LEDGER -> {
                if (state.journalEntries.isEmpty()) {
                    item { EmptyStateCard(strings.noDataYet, if (strings.isArabic) "لا توجد قيود يومية بعد" else "No journal entries recorded yet") }
                } else {
                    items(state.journalEntries, key = { it.entryKey }) { entry ->
                        LedgerCard {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${entry.referenceNumber} • ${Formatters.formatDate(entry.dateMillis, strings.isArabic)}", fontWeight = FontWeight.Bold)
                                    StatusPill(Formatters.formatAmount(entry.amount, currency), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                                }
                                Text(
                                    "${if (strings.isArabic) "من ح/ (مدين):" else "Dr:"} ${if (strings.isArabic) entry.debitAccountAr else entry.debitAccountEn}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.danger
                                )
                                Text(
                                    "${if (strings.isArabic) "إلى ح/ (دائن):" else "Cr:"} ${if (strings.isArabic) entry.creditAccountAr else entry.creditAccountEn}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.success
                                )
                                if (entry.description.isNotBlank()) {
                                    Text(entry.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            StatementTab.CHART_OF_ACCOUNTS -> {
                val tax = state.taxSummary
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (strings.isArabic) "ملخص ضريبة القيمة المضافة (VAT)" else "Tax / VAT Summary", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            StatementRow(if (strings.isArabic) "صافي المبيعات الخاضعة للضريبة (${tax.invoiceCountWithTax})" else "Taxable Net Sales (${tax.invoiceCountWithTax})", Formatters.formatAmount(tax.grossTaxableSales, currency))
                            StatementRow(if (strings.isArabic) "الضريبة المحصلة المستحقة" else "Tax Collected Payable", Formatters.formatAmount(tax.taxCollected, currency), semantic.warning, bold = true)
                            StatementRow(if (strings.isArabic) "معدل الضريبة الفعلي" else "Effective Tax Rate", String.format(Locale.US, "%.2f%%", tax.effectiveTaxRatePct))
                        }
                    }
                }
                items(state.chartOfAccounts, key = { it.code + it.nameEn }) { acc ->
                    LedgerCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${acc.code} • ${if (strings.isArabic) acc.nameAr else acc.nameEn}", fontWeight = FontWeight.Bold)
                                Text(
                                    "${if (strings.isArabic) acc.categoryAr else acc.categoryEn} (${acc.normalSide})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = Formatters.formatAmount(acc.balance, currency),
                                textColor = MaterialTheme.colorScheme.primary,
                                backgroundColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatementRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
