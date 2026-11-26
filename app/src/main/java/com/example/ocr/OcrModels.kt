package com.example.ocr

import android.graphics.Bitmap
import com.example.models.InvoiceLineItem

enum class OcrDocumentKind(val labelAr: String, val labelEn: String) {
    INVOICE("فاتورة ورقية", "Paper Invoice"),
    RECEIPT_VOUCHER("سند قبض / إيصال", "Payment Receipt"),
    LEDGER_TABLE("جدول دفتر حسابات", "Ledger Table"),
    LEDGER_RECORD("قيد محاسبي فردي", "Single Ledger Record")
}

data class OcrStructuredLineItem(
    val name: String,
    val quantity: Double = 1.0,
    val unitPrice: Double = 0.0,
    val lineTotal: Double = 0.0
) {
    fun toInvoiceLineItem(): InvoiceLineItem = InvoiceLineItem(
        productId = null,
        name = name,
        quantity = quantity,
        unitPrice = if (unitPrice > 0.0) unitPrice else lineTotal
    )
}

data class OcrExtractedInvoice(
    val merchantName: String = "",
    val partyName: String = "",
    val phone: String = "",
    val invoiceNumber: String = "",
    val dateMillis: Long? = null,
    val dueDateMillis: Long? = null,
    val subtotal: Double = 0.0,
    val discount: Double = 0.0,
    val tax: Double = 0.0,
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val transactionTypeHint: String = "DEBT",
    val items: List<OcrStructuredLineItem> = emptyList(),
    val notes: String = ""
)

data class OcrStructuredResult(
    val sourceName: String,
    val documentKind: OcrDocumentKind,
    val rawText: String,
    val lineCount: Int,
    val confidenceNotes: String,
    val invoice: OcrExtractedInvoice,
    val columns: List<String>,
    val ledgerRows: List<Map<String, String>>,
    val previewBitmap: Bitmap? = null
)
