package com.example.reports

import com.example.models.AccountWithBalance
import com.example.models.CustomerStatus
import com.example.models.CustomerSummary
import com.example.models.ExpenseIncomeEntity
import com.example.models.InventoryMovementEntity
import com.example.models.InvoiceEntity
import com.example.models.ProductEntity
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.models.VoucherEntity
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class TrialBalanceLine(
    val code: String,
    val accountNameAr: String,
    val accountNameEn: String,
    val debit: Double,
    val credit: Double
) {
    val netBalance: Double get() = debit - credit
}

data class IncomeStatementSummary(
    val grossInvoiceSales: Double = 0.0,
    val salesDiscounts: Double = 0.0,
    val netInvoiceSales: Double = 0.0,
    val directCreditDebts: Double = 0.0,
    val otherIncome: Double = 0.0,
    val totalRevenue: Double = 0.0,
    val costOfGoodsSold: Double = 0.0,
    val grossProfit: Double = 0.0,
    val operatingExpenses: Double = 0.0,
    val taxCollected: Double = 0.0,
    val netProfit: Double = 0.0,
    val netMarginPct: Double = 0.0
)

data class BalanceSheetSummary(
    val cashAndBankAssets: Double = 0.0,
    val accountsReceivable: Double = 0.0,
    val inventoryValuation: Double = 0.0,
    val totalAssets: Double = 0.0,
    val customerCreditLiabilities: Double = 0.0,
    val taxPayable: Double = 0.0,
    val totalLiabilities: Double = 0.0,
    val initialCapital: Double = 0.0,
    val retainedEquity: Double = 0.0,
    val totalEquity: Double = 0.0,
    val totalLiabilitiesAndEquity: Double = 0.0
)

data class AgingBucketSummary(
    val bucketKey: String,
    val labelAr: String,
    val labelEn: String,
    val customerCount: Int,
    val totalAmount: Double
)

data class CustomerAgingRow(
    val customerId: Long,
    val customerName: String,
    val phone: String,
    val balance: Double,
    val daysOverdue: Int,
    val bucketKey: String
)

data class CashFlowSummary(
    val collectionsInflow: Double = 0.0,
    val otherIncomeInflow: Double = 0.0,
    val totalOperatingInflows: Double = 0.0,
    val operatingExpensesOutflow: Double = 0.0,
    val netOperatingCashFlow: Double = 0.0,
    val openingCashCapital: Double = 0.0,
    val endingCashAndBank: Double = 0.0
)

data class JournalEntryRecord(
    val entryKey: String,
    val dateMillis: Long,
    val referenceNumber: String,
    val description: String,
    val debitAccountAr: String,
    val debitAccountEn: String,
    val creditAccountAr: String,
    val creditAccountEn: String,
    val amount: Double,
    val sourceType: String
)

data class ChartAccountRow(
    val code: String,
    val nameAr: String,
    val nameEn: String,
    val categoryAr: String,
    val categoryEn: String,
    val normalSide: String,
    val balance: Double
)

data class TaxSummary(
    val grossTaxableSales: Double = 0.0,
    val taxCollected: Double = 0.0,
    val effectiveTaxRatePct: Double = 0.0,
    val invoiceCountWithTax: Int = 0
)

data class AccountingStatementsState(
    val incomeStatement: IncomeStatementSummary = IncomeStatementSummary(),
    val balanceSheet: BalanceSheetSummary = BalanceSheetSummary(),
    val trialBalance: List<TrialBalanceLine> = emptyList(),
    val trialTotalDebit: Double = 0.0,
    val trialTotalCredit: Double = 0.0,
    val agingBuckets: List<AgingBucketSummary> = emptyList(),
    val agingCustomers: List<CustomerAgingRow> = emptyList(),
    val cashFlow: CashFlowSummary = CashFlowSummary(),
    val journalEntries: List<JournalEntryRecord> = emptyList(),
    val chartOfAccounts: List<ChartAccountRow> = emptyList(),
    val taxSummary: TaxSummary = TaxSummary()
)

/**
 * Pure accounting statements engine backed by Room entities:
 * - Profit & Loss (Income Statement) with COGS & Expenses
 * - Balance Sheet (Statement of Financial Position)
 * - Trial Balance (Debit vs Credit breakdown)
 * - Accounts Receivable Aging Report (Current, 1-30d, 31-60d, 61-90d, 90+d)
 */
object AccountingStatementsEngine {

    fun compute(
        customers: List<CustomerSummary>,
        accounts: List<AccountWithBalance>,
        transactions: List<TransactionEntity>,
        invoices: List<InvoiceEntity>,
        vouchers: List<VoucherEntity>,
        expensesIncome: List<ExpenseIncomeEntity>,
        products: List<ProductEntity>,
        inventoryMovements: List<InventoryMovementEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): AccountingStatementsState {
        // 1. Income Statement (P&L)
        val grossSales = invoices.sumOf { it.subtotal }
        val discounts = invoices.sumOf { it.discount }
        val netSales = (grossSales - discounts).coerceAtLeast(0.0)
        val taxCollected = invoices.sumOf { it.tax }

        // Direct debts that were NOT auto-created by an invoice (manual credit sales / services)
        val invoiceRefSet = invoices.map { it.invoiceNumber }.toSet()
        val directDebts = transactions.filter {
            it.type == TransactionType.DEBT.name && it.referenceNumber !in invoiceRefSet
        }.sumOf { it.amount }

        val nonCustomerReceiptVouchers = vouchers.filter {
            it.type == "RECEIPT" && it.customerId == null && !it.voucherNumber.startsWith("TRF-")
        }.sumOf { it.amount }
        val extraIncome = expensesIncome.filter { it.type == "INCOME" }.sumOf { it.amount } + nonCustomerReceiptVouchers
        val totalRevenue = netSales + directDebts + extraIncome

        val productCostMap = products.associate { it.id to it.costPrice }
        val cogs = inventoryMovements
            .filter { it.type == "OUT" }
            .sumOf { mv ->
                val unitCost = if (mv.unitCost > 0.0) mv.unitCost else (productCostMap[mv.productId] ?: 0.0)
                mv.quantity * unitCost
            }
        val grossProfit = totalRevenue - cogs

        val disbursementExpenses = vouchers.filter {
            it.type == "DISBURSEMENT" && it.customerId == null && !it.voucherNumber.startsWith("TRF-")
        }.sumOf { it.amount }
        val operatingExpenses = expensesIncome.filter { it.type == "EXPENSE" }.sumOf { it.amount } + disbursementExpenses
        val netProfit = grossProfit - operatingExpenses
        val netMarginPct = if (totalRevenue > 0.005) (netProfit / totalRevenue) * 100.0 else 0.0

        val incomeStatement = IncomeStatementSummary(
            grossInvoiceSales = grossSales,
            salesDiscounts = discounts,
            netInvoiceSales = netSales,
            directCreditDebts = directDebts,
            otherIncome = extraIncome,
            totalRevenue = totalRevenue,
            costOfGoodsSold = cogs,
            grossProfit = grossProfit,
            operatingExpenses = operatingExpenses,
            taxCollected = taxCollected,
            netProfit = netProfit,
            netMarginPct = netMarginPct
        )

        // 2. Balance Sheet
        val cashAndBank = accounts.sumOf { it.currentBalance }
        val activeCustomers = customers.filter { it.customer.status != CustomerStatus.ARCHIVED.name }
        val accountsReceivable = activeCustomers.filter { it.currentBalance > 0.005 }.sumOf { it.currentBalance }
        val customerCreditLiab = activeCustomers.filter { it.currentBalance < -0.005 }.sumOf { -it.currentBalance }
        val inventoryVal = products.sumOf { (it.stockQuantity * it.costPrice).coerceAtLeast(0.0) }
        val totalAssets = cashAndBank + accountsReceivable + inventoryVal

        val totalLiabilities = customerCreditLiab + taxCollected
        val initialCapital = accounts.sumOf { it.account.initialBalance } +
            transactions.filter { it.type == TransactionType.OPENING_BALANCE.name }.sumOf { it.amount }
        val totalEquity = totalAssets - totalLiabilities
        val retainedEquity = totalEquity - initialCapital

        val balanceSheet = BalanceSheetSummary(
            cashAndBankAssets = cashAndBank,
            accountsReceivable = accountsReceivable,
            inventoryValuation = inventoryVal,
            totalAssets = totalAssets,
            customerCreditLiabilities = customerCreditLiab,
            taxPayable = taxCollected,
            totalLiabilities = totalLiabilities,
            initialCapital = initialCapital,
            retainedEquity = retainedEquity,
            totalEquity = totalEquity,
            totalLiabilitiesAndEquity = totalLiabilities + totalEquity
        )

        // 3. Trial Balance (Double-Entry Ledger Summary)
        val totalCollections = transactions.filter {
            it.type == TransactionType.PAYMENT.name || it.type == TransactionType.TRANSFER_PAYMENT.name
        }.sumOf { it.amount }
        val totalDebitAdjustments = transactions.filter { it.type == TransactionType.ADJUSTMENT_DEBIT.name }.sumOf { it.amount }
        val totalCreditAdjustments = transactions.filter { it.type == TransactionType.ADJUSTMENT_CREDIT.name }.sumOf { it.amount }

        val trialLines = buildList {
            add(
                TrialBalanceLine(
                    code = "1010",
                    accountNameAr = "النقدية والبنوك",
                    accountNameEn = "Cash & Bank Accounts",
                    debit = if (cashAndBank >= 0) cashAndBank else 0.0,
                    credit = if (cashAndBank < 0) abs(cashAndBank) else 0.0
                )
            )
            add(
                TrialBalanceLine(
                    code = "1100",
                    accountNameAr = "الذمم المدينة (العملاء)",
                    accountNameEn = "Accounts Receivable",
                    debit = accountsReceivable,
                    credit = customerCreditLiab
                )
            )
            add(
                TrialBalanceLine(
                    code = "1200",
                    accountNameAr = "المخزون السلعي",
                    accountNameEn = "Merchandise Inventory",
                    debit = inventoryVal,
                    credit = 0.0
                )
            )
            add(
                TrialBalanceLine(
                    code = "2100",
                    accountNameAr = "ضرائب مستحقة",
                    accountNameEn = "Taxes Payable",
                    debit = 0.0,
                    credit = taxCollected
                )
            )
            add(
                TrialBalanceLine(
                    code = "3000",
                    accountNameAr = "رأس المال والأرصدة الافتتاحية",
                    accountNameEn = "Owner Capital & Opening Balances",
                    debit = 0.0,
                    credit = initialCapital.coerceAtLeast(0.0)
                )
            )
            add(
                TrialBalanceLine(
                    code = "4000",
                    accountNameAr = "إيرادات المبيعات والعمليات",
                    accountNameEn = "Sales & Operating Revenue",
                    debit = 0.0,
                    credit = totalRevenue
                )
            )
            if (discounts > 0.005) {
                add(
                    TrialBalanceLine(
                        code = "4050",
                        accountNameAr = "خصومات مسموح بها",
                        accountNameEn = "Sales Discounts",
                        debit = discounts,
                        credit = 0.0
                    )
                )
            }
            add(
                TrialBalanceLine(
                    code = "5000",
                    accountNameAr = "تكلفة البضاعة المباعة",
                    accountNameEn = "Cost of Goods Sold (COGS)",
                    debit = cogs,
                    credit = 0.0
                )
            )
            add(
                TrialBalanceLine(
                    code = "5100",
                    accountNameAr = "المصروفات التشغيلية",
                    accountNameEn = "Operating Expenses",
                    debit = operatingExpenses,
                    credit = 0.0
                )
            )
            if (totalDebitAdjustments > 0.005 || totalCreditAdjustments > 0.005) {
                add(
                    TrialBalanceLine(
                        code = "5200",
                        accountNameAr = "تسويات الأرصدة",
                        accountNameEn = "Ledger Balance Adjustments",
                        debit = totalCreditAdjustments,
                        credit = totalDebitAdjustments
                    )
                )
            }
            if (totalCollections > 0.005) {
                add(
                    TrialBalanceLine(
                        code = "1190",
                        accountNameAr = "إجمالي تحصيلات العملاء (معلوماتي)",
                        accountNameEn = "Customer Collections (Memo)",
                        debit = 0.0,
                        credit = 0.0
                    )
                )
            }
        }
        val trialDebit = trialLines.sumOf { it.debit }
        val trialCredit = trialLines.sumOf { it.credit }

        // 4. Accounts Receivable Aging
        val agingRows = activeCustomers
            .filter { it.currentBalance > 0.005 }
            .map { cs ->
                val due = cs.customer.dueDateMillis
                val overdueDays = if (due != null && nowMillis > due) {
                    TimeUnit.MILLISECONDS.toDays(nowMillis - due).toInt().coerceAtLeast(1)
                } else {
                    0
                }
                val bucket = when {
                    overdueDays == 0 -> "CURRENT"
                    overdueDays <= 30 -> "DAYS_1_30"
                    overdueDays <= 60 -> "DAYS_31_60"
                    overdueDays <= 90 -> "DAYS_61_90"
                    else -> "DAYS_90_PLUS"
                }
                CustomerAgingRow(
                    customerId = cs.customer.id,
                    customerName = cs.customer.fullName,
                    phone = cs.customer.phone,
                    balance = cs.currentBalance,
                    daysOverdue = overdueDays,
                    bucketKey = bucket
                )
            }
            .sortedByDescending { it.daysOverdue }

        val bucketDefs = listOf(
            Triple("CURRENT", "غير مستحق / حالي", "Current (Not Due)"),
            Triple("DAYS_1_30", "متأخر 1 - 30 يوم", "1 - 30 Days Overdue"),
            Triple("DAYS_31_60", "متأخر 31 - 60 يوم", "31 - 60 Days Overdue"),
            Triple("DAYS_61_90", "متأخر 61 - 90 يوم", "61 - 90 Days Overdue"),
            Triple("DAYS_90_PLUS", "متأخر +90 يوم", "90+ Days Overdue")
        )
        val agingBuckets = bucketDefs.map { (key, ar, en) ->
            val matching = agingRows.filter { it.bucketKey == key }
            AgingBucketSummary(
                bucketKey = key,
                labelAr = ar,
                labelEn = en,
                customerCount = matching.size,
                totalAmount = matching.sumOf { it.balance }
            )
        }

        // 5. Cash Flow Statement
        val cashInvoiceSales = invoices.filter { it.paidAmount > 0.005 }.sumOf { it.paidAmount }
        val operatingInflows = totalCollections + extraIncome
        val netOperatingCash = operatingInflows - operatingExpenses
        val openingAccountsCapital = accounts.sumOf { it.account.initialBalance }
        val cashFlow = CashFlowSummary(
            collectionsInflow = totalCollections.coerceAtLeast(cashInvoiceSales),
            otherIncomeInflow = extraIncome,
            totalOperatingInflows = operatingInflows,
            operatingExpensesOutflow = operatingExpenses,
            netOperatingCashFlow = netOperatingCash,
            openingCashCapital = openingAccountsCapital,
            endingCashAndBank = cashAndBank
        )

        // 6. Double-Entry General Ledger Journal
        val customerNameLookup = customers.associate { it.customer.id to it.customer.fullName }
        val txJournals = transactions.map { tx ->
            val cName = customerNameLookup[tx.customerId] ?: "#${tx.customerId}"
            when (tx.type) {
                TransactionType.DEBT.name, TransactionType.OPENING_BALANCE.name -> JournalEntryRecord(
                    entryKey = "TX-${tx.id}",
                    dateMillis = tx.dateMillis,
                    referenceNumber = tx.referenceNumber.ifBlank { "TX-${tx.id}" },
                    description = tx.description.ifBlank { cName },
                    debitAccountAr = "1100 الذمم المدينة ($cName)",
                    debitAccountEn = "1100 Accounts Receivable ($cName)",
                    creditAccountAr = if (tx.type == TransactionType.OPENING_BALANCE.name) "3000 الأرصدة الافتتاحية" else "4000 إيرادات المبيعات",
                    creditAccountEn = if (tx.type == TransactionType.OPENING_BALANCE.name) "3000 Opening Equity" else "4000 Sales Revenue",
                    amount = tx.amount,
                    sourceType = tx.type
                )
                TransactionType.PAYMENT.name, TransactionType.TRANSFER_PAYMENT.name -> JournalEntryRecord(
                    entryKey = "TX-${tx.id}",
                    dateMillis = tx.dateMillis,
                    referenceNumber = tx.referenceNumber.ifBlank { "PAY-${tx.id}" },
                    description = tx.description.ifBlank { cName },
                    debitAccountAr = "1010 النقدية والبنوك",
                    debitAccountEn = "1010 Cash & Bank",
                    creditAccountAr = "1100 الذمم المدينة ($cName)",
                    creditAccountEn = "1100 Accounts Receivable ($cName)",
                    amount = tx.amount,
                    sourceType = tx.type
                )
                TransactionType.ADJUSTMENT_DEBIT.name -> JournalEntryRecord(
                    entryKey = "TX-${tx.id}",
                    dateMillis = tx.dateMillis,
                    referenceNumber = tx.referenceNumber.ifBlank { "ADJ-${tx.id}" },
                    description = tx.description.ifBlank { cName },
                    debitAccountAr = "1100 الذمم المدينة ($cName)",
                    debitAccountEn = "1100 Accounts Receivable ($cName)",
                    creditAccountAr = "5200 تسويات مدينة",
                    creditAccountEn = "5200 Debit Adjustments",
                    amount = tx.amount,
                    sourceType = tx.type
                )
                else -> JournalEntryRecord(
                    entryKey = "TX-${tx.id}",
                    dateMillis = tx.dateMillis,
                    referenceNumber = tx.referenceNumber.ifBlank { "ADJ-${tx.id}" },
                    description = tx.description.ifBlank { cName },
                    debitAccountAr = "5200 تسويات دائنة / خصم",
                    debitAccountEn = "5200 Credit Adjustments",
                    creditAccountAr = "1100 الذمم المدينة ($cName)",
                    creditAccountEn = "1100 Accounts Receivable ($cName)",
                    amount = tx.amount,
                    sourceType = tx.type
                )
            }
        }
        val expenseJournals = expensesIncome.map { ei ->
            val isExpense = ei.type == "EXPENSE"
            JournalEntryRecord(
                entryKey = "EI-${ei.id}",
                dateMillis = ei.dateMillis,
                referenceNumber = "EI-${ei.id}",
                description = "${ei.category}: ${ei.title}".trimEnd(':', ' '),
                debitAccountAr = if (isExpense) "5100 المصروفات (${ei.category})" else "1010 النقدية والبنوك",
                debitAccountEn = if (isExpense) "5100 Expense (${ei.category})" else "1010 Cash & Bank",
                creditAccountAr = if (isExpense) "1010 النقدية والبنوك" else "4100 إيرادات أخرى (${ei.category})",
                creditAccountEn = if (isExpense) "1010 Cash & Bank" else "4100 Other Income (${ei.category})",
                amount = ei.amount,
                sourceType = ei.type
            )
        }
        val voucherJournals = vouchers
            .filter { it.customerId == null && !it.voucherNumber.startsWith("TRF-") }
            .map { v ->
                val isReceipt = v.type == "RECEIPT"
                JournalEntryRecord(
                    entryKey = "VCH-${v.id}",
                    dateMillis = v.dateMillis,
                    referenceNumber = v.voucherNumber,
                    description = v.description.ifBlank { v.partyName },
                    debitAccountAr = if (isReceipt) "1010 النقدية والبنوك" else "5100 مصروفات وسندات صرف",
                    debitAccountEn = if (isReceipt) "1010 Cash & Bank" else "5100 Disbursement Voucher",
                    creditAccountAr = if (isReceipt) "4100 مقبوضات متنوعة" else "1010 النقدية والبنوك",
                    creditAccountEn = if (isReceipt) "4100 Receipt Voucher" else "1010 Cash & Bank",
                    amount = v.amount,
                    sourceType = v.type
                )
            }
        val journalEntries = (txJournals + expenseJournals + voucherJournals)
            .sortedByDescending { it.dateMillis }
            .take(150)

        // 7. Chart of Accounts
        val chartOfAccounts = buildList {
            accounts.forEachIndexed { index, acc ->
                add(
                    ChartAccountRow(
                        code = "${1010 + index}",
                        nameAr = acc.account.name,
                        nameEn = acc.account.name,
                        categoryAr = "الأصول - النقدية والبنوك",
                        categoryEn = "Asset - Cash & Bank",
                        normalSide = "DR",
                        balance = acc.currentBalance
                    )
                )
            }
            add(ChartAccountRow("1100", "الذمم المدينة (العملاء)", "Accounts Receivable", "الأصول المتداولة", "Current Asset", "DR", accountsReceivable))
            add(ChartAccountRow("1200", "المخزون السلعي", "Merchandise Inventory", "الأصول المتداولة", "Current Asset", "DR", inventoryVal))
            add(ChartAccountRow("2100", "الضرائب المستحقة (VAT)", "Taxes Payable (VAT)", "الالتزامات المتداولة", "Current Liability", "CR", taxCollected))
            add(ChartAccountRow("2200", "دفعات العملاء المقدمة", "Customer Credit Advances", "الالتزامات المتداولة", "Current Liability", "CR", customerCreditLiab))
            add(ChartAccountRow("3000", "رأس المال والأرصدة الافتتاحية", "Owner Capital", "حقوق الملكية", "Equity", "CR", initialCapital))
            add(ChartAccountRow("3100", "الأرباح المحتجزة والتسويات", "Retained Earnings", "حقوق الملكية", "Equity", "CR", retainedEquity))
            add(ChartAccountRow("4000", "إيرادات المبيعات والعمليات", "Sales Revenue", "الإيرادات", "Revenue", "CR", totalRevenue))
            add(ChartAccountRow("5000", "تكلفة البضاعة المباعة (COGS)", "Cost of Goods Sold", "التكاليف والمصروفات", "Cost / Expense", "DR", cogs))
            add(ChartAccountRow("5100", "المصروفات التشغيلية", "Operating Expenses", "المصروفات", "Expense", "DR", operatingExpenses))
        }

        // 8. Tax / VAT Summary
        val taxableInvoices = invoices.filter { it.tax > 0.005 }
        val grossTaxable = taxableInvoices.sumOf { (it.subtotal - it.discount).coerceAtLeast(0.0) }
        val effectiveRate = if (grossTaxable > 0.005) (taxCollected / grossTaxable) * 100.0 else 0.0
        val taxSummary = TaxSummary(
            grossTaxableSales = grossTaxable,
            taxCollected = taxCollected,
            effectiveTaxRatePct = effectiveRate,
            invoiceCountWithTax = taxableInvoices.size
        )

        return AccountingStatementsState(
            incomeStatement = incomeStatement,
            balanceSheet = balanceSheet,
            trialBalance = trialLines,
            trialTotalDebit = trialDebit,
            trialTotalCredit = trialCredit,
            agingBuckets = agingBuckets,
            agingCustomers = agingRows,
            cashFlow = cashFlow,
            journalEntries = journalEntries,
            chartOfAccounts = chartOfAccounts,
            taxSummary = taxSummary
        )
    }
}
