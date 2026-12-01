package com.example.reports

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.models.InvoiceEntity
import com.example.models.InvoiceLineItem
import java.io.File
import java.io.OutputStream

/**
 * Facade for PDF export and system FileProvider sharing across the app.
 * Uses Apache PDFBox (PdfBoxDocumentService) for multi-page financial reports,
 * transaction record exports, customer account statements, and itemized invoices.
 */
class PdfReportGenerator(private val context: Context) {

    val pdfBoxService = PdfBoxDocumentService(context)
    private val arabicStatementRenderer = ArabicStatementPdfRenderer(context)

    fun generateArabicCustomerStatementPdf(
        output: OutputStream,
        statement: ArabicCustomerStatementData
    ) {
        arabicStatementRenderer.render(output, statement)
    }

    fun printPdfFile(file: File, jobName: String) {
        ArabicStatementPdfRenderer.printPdfFile(context, file, jobName)
    }

    fun generateReportPdf(
        output: OutputStream,
        title: String,
        subtitle: String,
        summaryPairs: List<Pair<String, String>>,
        headers: List<String>,
        rows: List<List<String>>,
        isArabic: Boolean,
        storeName: String = "Smart Ledger",
        storeAddress: String = "",
        storeLogoPath: String = ""
    ) {
        val fullSubtitle = if (storeAddress.isNotBlank()) "$storeAddress • $subtitle" else subtitle
        pdfBoxService.generateTableReportPdf(
            output = output,
            title = title,
            subtitle = fullSubtitle,
            summaryPairs = summaryPairs,
            headers = headers,
            rows = rows,
            isArabic = isArabic,
            footerBrand = storeName,
            storeLogoPath = storeLogoPath
        )
    }

    fun exportTransactionsReportPdf(
        output: OutputStream,
        reportTitle: String,
        storeName: String,
        subtitle: String,
        summaryPairs: List<Pair<String, String>>,
        rows: List<PdfTransactionRow>,
        isArabic: Boolean,
        storeAddress: String = "",
        storeLogoPath: String = ""
    ) {
        val fullSubtitle = if (storeAddress.isNotBlank()) "$storeAddress • $subtitle" else subtitle
        pdfBoxService.exportTransactionsReportPdf(
            output = output,
            reportTitle = reportTitle,
            storeName = storeName,
            subtitle = fullSubtitle,
            summaryPairs = summaryPairs,
            rows = rows,
            isArabic = isArabic,
            storeLogoPath = storeLogoPath
        )
    }

    fun exportInvoiceDocumentPdf(
        output: OutputStream,
        invoice: InvoiceEntity,
        items: List<InvoiceLineItem>,
        customerPhone: String,
        storeName: String,
        storePhone: String,
        currencySymbol: String,
        isArabic: Boolean,
        storeAddress: String = "",
        storeLogoPath: String = ""
    ) {
        pdfBoxService.exportInvoiceDocumentPdf(
            output = output,
            invoice = invoice,
            items = items,
            customerPhone = customerPhone,
            storeName = storeName,
            storePhone = storePhone,
            currencySymbol = currencySymbol,
            isArabic = isArabic,
            storeAddress = storeAddress,
            storeLogoPath = storeLogoPath
        )
    }

    fun createTempExportFile(fileName: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(dir, fileName)
    }

    fun shareFile(file: File, mimeType: String, chooserTitle: String) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareText(text: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
