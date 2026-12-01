package com.example.reports

import com.example.models.CustomerSummary
import com.example.models.InvoiceEntity
import com.example.models.InvoiceLineItem
import com.example.models.PaymentMethod
import com.example.models.SettingsEntity
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.models.VoucherEntity
import com.example.utils.Formatters
import kotlinx.serialization.json.Json
import kotlin.math.abs

data class MerchantProfileInfo(
    val storeName: String,
    val address: String,
    val phone: String,
    val logoPath: String
) {
    companion object {
        fun fromSettings(
            settings: SettingsEntity,
            merchantAddress: String,
            merchantLogoPath: String
        ): MerchantProfileInfo = MerchantProfileInfo(
            storeName = settings.storeName.trim().ifBlank { "Smart Ledger" },
            address = merchantAddress.trim(),
            phone = settings.contactPhone.trim(),
            logoPath = merchantLogoPath.trim()
        )
    }
}

data class StatementReceiptRow(
    val number: String,
    val dateMillis: Long,
    val typeLabelAr: String,
    val paymentMethodAr: String,
    val amount: Double,
    val notes: String,
    val isReceiptInflow: Boolean
)

data class StatementInvoiceRow(
    val invoiceNumber: String,
    val dateMillis: Long,
    val dueDateMillis: Long?,
    val itemsSummary: String,
    val subtotal: Double,
    val discount: Double,
    val tax: Double,
    val totalAmount: Double,
    val paidAmount: Double,
    val remainingAmount: Double,
    val statusAr: String
)

data class ArabicCustomerStatementData(
    val merchant: MerchantProfileInfo,
    val customer: CustomerSummary,
    val currencySymbol: String,
    val fromDateMillis: Long?,
    val toDateMillis: Long?,
    val generatedAtMillis: Long,
    val transactions: List<TransactionEntity>,
    val invoices: List<StatementInvoiceRow>,
    val receipts: List<StatementReceiptRow>,
    val totalInvoicesAmount: Double,
    val totalInvoicesPaid: Double,
    val totalInvoicesRemaining: Double,
    val periodDebtsTotal: Double,
    val periodReceiptsTotal: Double
) {
    val balanceStatusAr: String
        get() = when {
            customer.currentBalance > 0.005 -> "رصيد مستحق على العميل (مدين)"
            customer.currentBalance < -0.005 -> "رصيد دائن لصالح العميل"
            else -> "الحساب مسدد بالكامل"
        }

    val formattedFinalBalance: String
        get() = Formatters.formatAmount(abs(customer.currentBalance), currencySymbol)
}

object ArabicStatementBuilder {

    fun build(
        merchant: MerchantProfileInfo,
        customer: CustomerSummary,
        currencySymbol: String,
        allTransactions: List<TransactionEntity>,
        allInvoices: List<InvoiceEntity>,
        allVouchers: List<VoucherEntity>,
        fromMillis: Long?,
        toMillis: Long?,
        nowMillis: Long = System.currentTimeMillis()
    ): ArabicCustomerStatementData {
        val custId = customer.customer.id
        val maxEnd = toMillis?.plus(86_399_999L)

        fun inWindow(ts: Long): Boolean {
            val afterFrom = fromMillis == null || ts >= fromMillis
            val beforeTo = maxEnd == null || ts <= maxEnd
            return afterFrom && beforeTo
        }

        val filteredTx = allTransactions
            .filter { it.customerId == custId && inWindow(it.dateMillis) }
            .sortedWith(compareBy({ it.dateMillis }, { it.id }))

        val filteredInvoices = allInvoices
            .filter { it.customerId == custId && inWindow(it.dateMillis) }
            .sortedWith(compareBy({ it.dateMillis }, { it.id }))
            .map { inv ->
                val items = runCatching {
                    Json.decodeFromString<List<InvoiceLineItem>>(inv.itemsJson)
                }.getOrDefault(emptyList())
                val itemsText = if (items.isNotEmpty()) {
                    items.joinToString("، ") { "${it.name} (${Formatters.formatAmount(it.quantity)})" }
                } else {
                    inv.notes.ifBlank { "—" }
                }
                StatementInvoiceRow(
                    invoiceNumber = inv.invoiceNumber,
                    dateMillis = inv.dateMillis,
                    dueDateMillis = inv.dueDateMillis,
                    itemsSummary = itemsText,
                    subtotal = inv.subtotal,
                    discount = inv.discount,
                    tax = inv.tax,
                    totalAmount = inv.totalAmount,
                    paidAmount = inv.paidAmount,
                    remainingAmount = (inv.totalAmount - inv.paidAmount).coerceAtLeast(0.0),
                    statusAr = arabicInvoiceStatus(inv.status)
                )
            }

        val customerVouchers = allVouchers
            .filter { it.customerId == custId && inWindow(it.dateMillis) }
            .sortedWith(compareBy({ it.dateMillis }, { it.id }))

        val voucherRows = customerVouchers.map { v ->
            val isReceipt = v.type == "RECEIPT"
            StatementReceiptRow(
                number = v.voucherNumber,
                dateMillis = v.dateMillis,
                typeLabelAr = if (isReceipt) "سند قبض" else "سند صرف",
                paymentMethodAr = arabicPaymentMethod(v.paymentMethod),
                amount = v.amount,
                notes = listOf(v.description, v.notes).filter { it.isNotBlank() }.joinToString(" - ").ifBlank { "—" },
                isReceiptInflow = isReceipt
            )
        }

        val voucherRefs = customerVouchers.map { it.voucherNumber.trim().uppercase() }.toSet()
        val paymentTxRows = filteredTx
            .filter {
                it.type == TransactionType.PAYMENT.name ||
                    it.type == TransactionType.TRANSFER_PAYMENT.name ||
                    it.type == TransactionType.ADJUSTMENT_CREDIT.name
            }
            .filter { tx ->
                val ref = tx.referenceNumber.trim().uppercase()
                ref.isBlank() || ref !in voucherRefs
            }
            .map { tx ->
                StatementReceiptRow(
                    number = tx.referenceNumber.ifBlank { "PAY-${tx.id}" },
                    dateMillis = tx.dateMillis,
                    typeLabelAr = arabicTransactionType(tx.type),
                    paymentMethodAr = if (tx.type == TransactionType.TRANSFER_PAYMENT.name) "تحويل" else "دفعة",
                    amount = tx.amount,
                    notes = listOf(tx.description, tx.notes).filter { it.isNotBlank() }.joinToString(" - ").ifBlank { "—" },
                    isReceiptInflow = true
                )
            }

        val combinedReceipts = (voucherRows + paymentTxRows)
            .sortedBy { it.dateMillis }

        val periodDebts = filteredTx.filter { !isCreditTransaction(it.type) }.sumOf { it.amount }
        val periodPayments = filteredTx.filter { isCreditTransaction(it.type) }.sumOf { it.amount }

        return ArabicCustomerStatementData(
            merchant = merchant,
            customer = customer,
            currencySymbol = currencySymbol,
            fromDateMillis = fromMillis,
            toDateMillis = toMillis,
            generatedAtMillis = nowMillis,
            transactions = filteredTx,
            invoices = filteredInvoices,
            receipts = combinedReceipts,
            totalInvoicesAmount = filteredInvoices.sumOf { it.totalAmount },
            totalInvoicesPaid = filteredInvoices.sumOf { it.paidAmount },
            totalInvoicesRemaining = filteredInvoices.sumOf { it.remainingAmount },
            periodDebtsTotal = periodDebts,
            periodReceiptsTotal = periodPayments
        )
    }

    fun isCreditTransaction(type: String): Boolean =
        type == TransactionType.PAYMENT.name ||
            type == TransactionType.TRANSFER_PAYMENT.name ||
            type == TransactionType.ADJUSTMENT_CREDIT.name

    fun arabicTransactionType(type: String): String = when (type) {
        TransactionType.OPENING_BALANCE.name -> "رصيد افتتاحي"
        TransactionType.DEBT.name -> "دين / فاتورة آجلة"
        TransactionType.PAYMENT.name -> "دفعة سداد"
        TransactionType.TRANSFER_PAYMENT.name -> "سداد عبر حوالة"
        TransactionType.ADJUSTMENT_DEBIT.name -> "تسوية مدينة (+)"
        TransactionType.ADJUSTMENT_CREDIT.name -> "تسوية دائنة (-)"
        else -> type
    }

    fun arabicInvoiceStatus(status: String): String = when (status.uppercase()) {
        "PAID" -> "مدفوعة بالكامل"
        "PARTIAL" -> "مدفوعة جزئياً"
        "UNPAID" -> "غير مدفوعة"
        else -> status
    }

    fun arabicPaymentMethod(method: String): String = when (method.uppercase()) {
        PaymentMethod.CASH.name -> "نقداً"
        PaymentMethod.BANK_TRANSFER.name -> "تحويل بنكي"
        PaymentMethod.TRANSFER_COMPANY.name -> "شركة حوالات"
        PaymentMethod.CARD.name -> "بطاقة"
        PaymentMethod.CHECK.name, "CHEQUE" -> "شيك"
        "MOBILE_WALLET" -> "محفظة إلكترونية"
        else -> method
    }
}
