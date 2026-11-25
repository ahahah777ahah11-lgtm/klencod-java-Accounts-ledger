package com.example.sms

import com.example.models.CustomerStatus
import com.example.models.CustomerSummary
import com.example.models.InvoiceEntity
import com.example.models.SettingsEntity
import com.example.models.SmsBatchDivisionResult
import com.example.models.SmsRecipientValidation
import com.example.utils.Formatters

object SmsTemplateEngine {

    const val MAX_BATCH_SIZE = 20

    val supportedVariables = listOf(
        "{اسم_العميل}",
        "{الرصيد}",
        "{إجمالي_الديون}",
        "{إجمالي_المدفوعات}",
        "{تاريخ_الاستحقاق}",
        "{التاريخ}",
        "{اسم_المتجر}",
        "{رقم_التواصل}",
        "{رقم_الحساب}"
    )

    fun renderMessage(
        templateBody: String,
        summary: CustomerSummary,
        settings: SettingsEntity,
        currencySymbol: String,
        dateMillis: Long = System.currentTimeMillis()
    ): String {
        val isArabic = settings.languageCode != "en"
        val accountNum = summary.customer.accountNumber.ifBlank {
            "ACC-${summary.customer.id.toString().padStart(4, '0')}"
        }
        val formattedBalance = Formatters.formatAmount(summary.currentBalance, currencySymbol)
        val formattedDebts = Formatters.formatAmount(summary.totalDebts, currencySymbol)
        val formattedPayments = Formatters.formatAmount(summary.totalPayments, currencySymbol)
        val formattedDueDate = if (summary.customer.dueDateMillis != null) {
            Formatters.formatDate(summary.customer.dueDateMillis, isArabic)
        } else {
            if (isArabic) "غير محدد" else "Not set"
        }
        val formattedDate = Formatters.formatDate(dateMillis, isArabic)
        val storeName = settings.storeName
        val contactPhone = settings.contactPhone.ifBlank { "—" }

        return templateBody
            .replace("{اسم_العميل}", summary.customer.fullName)
            .replace("{Customer Name}", summary.customer.fullName)
            .replace("{الرصيد}", formattedBalance)
            .replace("{Balance}", formattedBalance)
            .replace("{إجمالي_الديون}", formattedDebts)
            .replace("{إجمالي_المدفوعات}", formattedPayments)
            .replace("{تاريخ_الاستحقاق}", formattedDueDate)
            .replace("{التاريخ}", formattedDate)
            .replace("{اسم_المتجر}", storeName)
            .replace("{رقم_التواصل}", contactPhone)
            .replace("{رقم_الحساب}", accountNum)
    }

    /**
     * Generates a complete invoice notification SMS containing both the entered/updated
     * invoice breakdown and the customer's fresh total balance due from Room.
     */
    fun renderInvoiceSms(
        invoice: InvoiceEntity,
        summary: CustomerSummary?,
        settings: SettingsEntity,
        currencySymbol: String,
        customTemplate: String? = null
    ): String {
        val isArabic = settings.languageCode != "en"
        val customerName = summary?.customer?.fullName ?: invoice.customerName.ifBlank { if (isArabic) "عميلنا العزيز" else "Customer" }
        val invTotal = Formatters.formatAmount(invoice.totalAmount, currencySymbol)
        val invPaid = Formatters.formatAmount(invoice.paidAmount, currencySymbol)
        val invRemaining = (invoice.totalAmount - invoice.paidAmount).coerceAtLeast(0.0)
        val invRemainingStr = Formatters.formatAmount(invRemaining, currencySymbol)
        val totalBalanceDue = summary?.currentBalance ?: invRemaining
        val totalBalanceStr = Formatters.formatAmount(totalBalanceDue, currencySymbol)
        val storeName = settings.storeName.ifBlank { if (isArabic) "دفتر الحسابات" else "Smart Ledger" }
        val contactPhone = settings.contactPhone.trim()
        val dateStr = Formatters.formatDate(invoice.dateMillis, isArabic)

        if (!customTemplate.isNullOrBlank()) {
            val baseRendered = if (summary != null) {
                renderMessage(customTemplate, summary, settings, currencySymbol, invoice.dateMillis)
            } else {
                customTemplate
                    .replace("{اسم_العميل}", customerName)
                    .replace("{Customer Name}", customerName)
                    .replace("{الرصيد}", totalBalanceStr)
                    .replace("{Balance}", totalBalanceStr)
                    .replace("{اسم_المتجر}", storeName)
                    .replace("{رقم_التواصل}", contactPhone.ifBlank { "—" })
            }
            return baseRendered
                .replace("{رقم_الفاتورة}", invoice.invoiceNumber)
                .replace("{مبلغ_الفاتورة}", invTotal)
                .replace("{المدفوع}", invPaid)
                .replace("{المتبقي}", invRemainingStr)
                .replace("{إجمالي_الرصيد_المستحق}", totalBalanceStr)
        }

        return if (isArabic) {
            buildString {
                append("مرحباً $customerName، تم تسجيل فاتورة #${invoice.invoiceNumber} بتاريخ $dateStr.\n")
                append("قيمة الفاتورة: $invTotal | المدفوع: $invPaid | المتبقي منها: $invRemainingStr\n")
                append("إجمالي الرصيد المستحق عليك: $totalBalanceStr\n")
                append("مع تحيات $storeName")
                if (contactPhone.isNotBlank()) append(" ($contactPhone)")
            }
        } else {
            buildString {
                append("Hello $customerName, Invoice #${invoice.invoiceNumber} ($dateStr) has been recorded.\n")
                append("Invoice Total: $invTotal | Paid: $invPaid | Invoice Due: $invRemainingStr\n")
                append("Total Balance Due: $totalBalanceStr\n")
                append("Thank you - $storeName")
                if (contactPhone.isNotBlank()) append(" ($contactPhone)")
            }
        }
    }

    fun validateRecipients(
        customers: List<CustomerSummary>,
        templateBody: String,
        settings: SettingsEntity,
        currencySymbol: String,
        dateMillis: Long = System.currentTimeMillis()
    ): List<SmsRecipientValidation> {
        val isArabic = settings.languageCode != "en"
        return customers.map { summary ->
            val c = summary.customer
            when {
                c.status == CustomerStatus.ARCHIVED.name -> SmsRecipientValidation(
                    customer = summary,
                    isEligible = false,
                    skipReason = if (isArabic) "عميل مؤرشف" else "Archived customer"
                )
                c.isOptedOutSms -> SmsRecipientValidation(
                    customer = summary,
                    isEligible = false,
                    skipReason = if (isArabic) "ألغى الاشتراك بالرسائل" else "Opted out of SMS"
                )
                !Formatters.isValidPhone(c.phone) -> SmsRecipientValidation(
                    customer = summary,
                    isEligible = false,
                    skipReason = if (isArabic) "رقم هاتف غير صالح" else "Invalid phone number"
                )
                else -> SmsRecipientValidation(
                    customer = summary,
                    isEligible = true,
                    renderedMessage = renderMessage(templateBody, summary, settings, currencySymbol, dateMillis)
                )
            }
        }
    }

    /**
     * Divides recipients into batches capped strictly at MAX_BATCH_SIZE (20).
     */
    fun divideIntoBatches(
        recipients: List<SmsRecipientValidation>,
        requestedBatchSize: Int = MAX_BATCH_SIZE
    ): SmsBatchDivisionResult {
        val effectiveSize = requestedBatchSize.coerceIn(1, MAX_BATCH_SIZE)
        val batches = if (recipients.isEmpty()) emptyList() else recipients.chunked(effectiveSize)
        return SmsBatchDivisionResult(
            totalSelected = recipients.size,
            batchSize = effectiveSize,
            batches = batches
        )
    }
}
