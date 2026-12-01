package com.example.reports

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.example.R
import com.example.models.InvoiceEntity
import com.example.models.InvoiceLineItem
import com.example.utils.Formatters
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.io.OutputStream

data class PdfTransactionRow(
    val date: String,
    val customerName: String,
    val typeLabel: String,
    val referenceNumber: String,
    val amount: String,
    val balanceAfter: String,
    val isPayment: Boolean = false,
    val notes: String = ""
)

/**
 * Production PDF generation service powered by Apache PDFBox-Android (PDDocument).
 * Exports multi-page financial transaction reports, customer statements, and itemized
 * invoices with vector styling, summary KPI cards, zebra-striped tables, and page numbers.
 */
class PdfBoxDocumentService(private val context: Context) {

    @Volatile
    private var pdfBoxInitialized = false

    private fun ensureInitialized() {
        if (!pdfBoxInitialized) {
            runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
            pdfBoxInitialized = true
        }
    }

    private data class FontPair(
        val regular: PDFont,
        val bold: PDFont,
        val isUnicodeTtf: Boolean
    )

    @SuppressLint("ResourceType")
    private fun loadFonts(document: PDDocument): FontPair {
        val loadedRegular = runCatching {
            context.resources.openRawResource(R.font.cairo).use { stream ->
                PDType0Font.load(document, stream, false)
            }
        }.getOrNull()

        val loadedBold = runCatching {
            context.resources.openRawResource(R.font.tajawal).use { stream ->
                PDType0Font.load(document, stream, false)
            }
        }.getOrNull()

        return if (loadedRegular != null) {
            FontPair(
                regular = loadedRegular,
                bold = loadedBold ?: loadedRegular,
                isUnicodeTtf = true
            )
        } else {
            FontPair(
                regular = PDType1Font.HELVETICA,
                bold = PDType1Font.HELVETICA_BOLD,
                isUnicodeTtf = false
            )
        }
    }

    /**
     * Generates a multi-page financial report / transaction record PDF using PDFBox.
     */
    fun generateTableReportPdf(
        output: OutputStream,
        title: String,
        subtitle: String,
        summaryPairs: List<Pair<String, String>>,
        headers: List<String>,
        rows: List<List<String>>,
        isArabic: Boolean,
        footerBrand: String = "Smart Ledger",
        storeLogoPath: String = ""
    ) {
        ensureInitialized()
        PDDocument().use { document ->
            val fonts = loadFonts(document)
            val pageSize = PDRectangle.A4
            val pageW = pageSize.width
            val pageH = pageSize.height
            val margin = 36f
            val contentW = pageW - margin * 2f

            val orderedHeaders = if (isArabic) headers.reversed() else headers
            val colCount = orderedHeaders.size.coerceAtLeast(1)
            val colWidth = contentW / colCount

            var pageNumber = 1
            var page = PDPage(pageSize).also { document.addPage(it) }
            var cs = PDPageContentStream(document, page)
            var y = pageH - margin

            fun setFillRgb(stream: PDPageContentStream, r: Int, g: Int, b: Int) {
                stream.setNonStrokingColor(r / 255f, g / 255f, b / 255f)
            }

            fun setStrokeRgb(stream: PDPageContentStream, r: Int, g: Int, b: Int) {
                stream.setStrokingColor(r / 255f, g / 255f, b / 255f)
            }

            fun drawPageFooter(stream: PDPageContentStream, pageIdx: Int) {
                setFillRgb(stream, 0, 213, 217) // Turquoise #00D5D9
                stream.addRect(margin, 26f, contentW, 2.5f)
                stream.fill()
                drawSafeText(
                    stream = stream,
                    font = fonts.regular,
                    size = 8.5f,
                    r = 115, g = 128, b = 150,
                    text = "$footerBrand • Page $pageIdx",
                    x = margin,
                    y = 14f,
                    maxWidth = contentW
                )
            }

            fun startNewPage() {
                drawPageFooter(cs, pageNumber)
                cs.close()
                pageNumber++
                page = PDPage(pageSize).also { document.addPage(it) }
                cs = PDPageContentStream(document, page)
                y = pageH - margin
            }

            // 1. Header Banner (#103B59 Dark Blue + #00D5D9 Turquoise stripe + optional Merchant Logo)
            val bannerH = 62f
            setFillRgb(cs, 16, 59, 89)
            cs.addRect(margin, y - bannerH, contentW, bannerH)
            cs.fill()
            setFillRgb(cs, 0, 213, 217)
            cs.addRect(margin, y - bannerH, contentW, 4f)
            cs.fill()

            val logoImg = loadPdfBoxLogo(document, storeLogoPath)
            val logoOffset = if (logoImg != null) {
                val logoBox = 44f
                val logoX = pageW - margin - logoBox - 10f
                val logoY = y - bannerH + 10f
                setFillRgb(cs, 255, 255, 255)
                cs.addRect(logoX, logoY, logoBox, logoBox)
                cs.fill()
                cs.drawImage(logoImg, logoX + 2f, logoY + 2f, logoBox - 4f, logoBox - 4f)
                logoBox + 18f
            } else {
                0f
            }

            drawSafeText(
                stream = cs,
                font = fonts.bold,
                size = 15f,
                r = 255, g = 255, b = 255,
                text = title,
                x = margin + 12f,
                y = y - 24f,
                maxWidth = contentW - 24f - logoOffset
            )
            drawSafeText(
                stream = cs,
                font = fonts.regular,
                size = 9.5f,
                r = 214, g = 244, b = 250,
                text = subtitle,
                x = margin + 12f,
                y = y - 44f,
                maxWidth = contentW - 24f - logoOffset
            )
            y -= (bannerH + 14f)

            // 2. Summary KPI Cards (2-column grid)
            if (summaryPairs.isNotEmpty()) {
                val gap = 10f
                val boxW = (contentW - gap) / 2f
                val boxH = 38f
                summaryPairs.chunked(2).forEach { pairRow ->
                    if (y - boxH < margin + 36f) startNewPage()
                    pairRow.forEachIndexed { idx, (label, value) ->
                        val bx = margin + idx * (boxW + gap)
                        setFillRgb(cs, 242, 245, 250) // #F2F5FA
                        cs.addRect(bx, y - boxH, boxW, boxH)
                        cs.fill()
                        setStrokeRgb(cs, 229, 231, 235) // #E5E7EB
                        cs.setLineWidth(0.8f)
                        cs.addRect(bx, y - boxH, boxW, boxH)
                        cs.stroke()
                        // Left/right accent bar
                        setFillRgb(cs, 8, 127, 168) // #087FA8
                        cs.addRect(bx, y - boxH, 3f, boxH)
                        cs.fill()

                        drawSafeText(
                            stream = cs,
                            font = fonts.regular,
                            size = 8.5f,
                            r = 115, g = 128, b = 150,
                            text = label,
                            x = bx + 8f,
                            y = y - 14f,
                            maxWidth = boxW - 16f
                        )
                        drawSafeText(
                            stream = cs,
                            font = fonts.bold,
                            size = 10.5f,
                            r = 16, g = 59, b = 89,
                            text = value,
                            x = bx + 8f,
                            y = y - 29f,
                            maxWidth = boxW - 16f
                        )
                    }
                    y -= (boxH + 8f)
                }
                y -= 6f
            }

            // 3. Table Header helper
            val headerH = 24f
            fun drawTableHeader() {
                setFillRgb(cs, 228, 244, 250) // #E4F4FA
                cs.addRect(margin, y - headerH, contentW, headerH)
                cs.fill()
                setStrokeRgb(cs, 8, 127, 168)
                cs.setLineWidth(0.8f)
                cs.addRect(margin, y - headerH, contentW, headerH)
                cs.stroke()

                orderedHeaders.forEachIndexed { idx, h ->
                    drawSafeText(
                        stream = cs,
                        font = fonts.bold,
                        size = 9f,
                        r = 16, g = 59, b = 89,
                        text = h,
                        x = margin + idx * colWidth + 5f,
                        y = y - 15f,
                        maxWidth = colWidth - 10f
                    )
                }
                y -= headerH
            }

            if (y - headerH - 22f < margin + 36f) startNewPage()
            drawTableHeader()

            // 4. Table Rows
            val rowH = 22f
            rows.forEachIndexed { rIdx, rawRow ->
                if (y - rowH < margin + 36f) {
                    startNewPage()
                    drawTableHeader()
                }
                if (rIdx % 2 == 1) {
                    setFillRgb(cs, 248, 250, 252)
                    cs.addRect(margin, y - rowH, contentW, rowH)
                    cs.fill()
                }
                setStrokeRgb(cs, 229, 231, 235)
                cs.setLineWidth(0.5f)
                cs.addRect(margin, y - rowH, contentW, rowH)
                cs.stroke()

                val orderedRow = if (isArabic) rawRow.reversed() else rawRow
                orderedRow.take(colCount).forEachIndexed { cIdx, cell ->
                    drawSafeText(
                        stream = cs,
                        font = fonts.regular,
                        size = 8.5f,
                        r = 37, g = 37, b = 37,
                        text = cell,
                        x = margin + cIdx * colWidth + 5f,
                        y = y - 14f,
                        maxWidth = colWidth - 10f
                    )
                }
                y -= rowH
            }

            drawPageFooter(cs, pageNumber)
            cs.close()

            document.save(output)
            output.flush()
        }
    }

    /**
     * Generates a professional multi-page Transaction Records PDF via PDFBox.
     */
    fun exportTransactionsReportPdf(
        output: OutputStream,
        reportTitle: String,
        storeName: String,
        subtitle: String,
        summaryPairs: List<Pair<String, String>>,
        rows: List<PdfTransactionRow>,
        isArabic: Boolean,
        storeLogoPath: String = ""
    ) {
        val headers = listOf(
            if (isArabic) "التاريخ" else "Date",
            if (isArabic) "العميل" else "Customer",
            if (isArabic) "النوع" else "Type",
            if (isArabic) "المرجع" else "Reference",
            if (isArabic) "المبلغ" else "Amount",
            if (isArabic) "الرصيد" else "Balance"
        )
        val tableRows = rows.map { r ->
            listOf(
                r.date,
                r.customerName,
                r.typeLabel,
                r.referenceNumber.ifBlank { "—" },
                r.amount,
                r.balanceAfter
            )
        }
        generateTableReportPdf(
            output = output,
            title = "$storeName • $reportTitle",
            subtitle = subtitle,
            summaryPairs = summaryPairs,
            headers = headers,
            rows = tableRows,
            isArabic = isArabic,
            footerBrand = storeName,
            storeLogoPath = storeLogoPath
        )
    }

    /**
     * Generates a branded Invoice PDF document with full line-item breakdown,
     * discount/tax summary, payment status, and balance due using PDFBox.
     */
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
        ensureInitialized()
        PDDocument().use { document ->
            val fonts = loadFonts(document)
            val pageSize = PDRectangle.A4
            val pageW = pageSize.width
            val pageH = pageSize.height
            val margin = 36f
            val contentW = pageW - margin * 2f

            var pageNum = 1
            var page = PDPage(pageSize).also { document.addPage(it) }
            var cs = PDPageContentStream(document, page)
            var y = pageH - margin

            fun drawInvoiceFooter(stream: PDPageContentStream, pageIdx: Int) {
                stream.setNonStrokingColor(0f, 213f / 255f, 217f / 255f)
                stream.addRect(margin, 26f, contentW, 2.5f)
                stream.fill()
                drawSafeText(
                    stream = stream,
                    font = fonts.regular,
                    size = 8.5f,
                    r = 115, g = 128, b = 150,
                    text = "$storeName • ${invoice.invoiceNumber} • Page $pageIdx",
                    x = margin,
                    y = 14f,
                    maxWidth = contentW
                )
            }

            // Header Banner
            val bannerH = 74f
            cs.setNonStrokingColor(16f / 255f, 59f / 255f, 89f / 255f)
            cs.addRect(margin, y - bannerH, contentW, bannerH)
            cs.fill()
            cs.setNonStrokingColor(0f, 213f / 255f, 217f / 255f)
            cs.addRect(margin, y - bannerH, contentW, 4f)
            cs.fill()

            val invLogo = loadPdfBoxLogo(document, storeLogoPath)
            val logoPad = if (invLogo != null) {
                val logoBox = 50f
                val logoX = margin + 12f
                val logoY = y - bannerH + 12f
                cs.setNonStrokingColor(1f, 1f, 1f)
                cs.addRect(logoX, logoY, logoBox, logoBox)
                cs.fill()
                cs.drawImage(invLogo, logoX + 2f, logoY + 2f, logoBox - 4f, logoBox - 4f)
                logoBox + 12f
            } else {
                0f
            }

            val headerTitle = if (isArabic) "فاتورة مبيعات #${invoice.invoiceNumber}" else "INVOICE #${invoice.invoiceNumber}"
            drawSafeText(cs, fonts.bold, 17f, 255, 255, 255, headerTitle, margin + 14f + logoPad, y - 26f, contentW - 150f - logoPad)
            drawSafeText(
                cs,
                fonts.regular,
                9.5f,
                214,
                244,
                250,
                buildString {
                    append(storeName)
                    if (storeAddress.isNotBlank()) append(" • $storeAddress")
                    if (storePhone.isNotBlank()) append(" • $storePhone")
                },
                margin + 14f + logoPad,
                y - 46f,
                contentW - 150f - logoPad
            )

            // Status Badge inside header
            val (sr, sg, sb) = when (invoice.status) {
                "PAID" -> Triple(24, 135, 84)
                "PARTIAL" -> Triple(229, 138, 22)
                else -> Triple(201, 54, 54)
            }
            cs.setNonStrokingColor(sr / 255f, sg / 255f, sb / 255f)
            cs.addRect(pageW - margin - 104f, y - 42f, 90f, 22f)
            cs.fill()
            drawSafeText(cs, fonts.bold, 10f, 255, 255, 255, invoice.status, pageW - margin - 96f, y - 34f, 76f)
            y -= (bannerH + 14f)

            // Bill-To + Dates Info Box
            val infoH = 58f
            cs.setNonStrokingColor(242f / 255f, 245f / 255f, 250f / 255f)
            cs.addRect(margin, y - infoH, contentW, infoH)
            cs.fill()
            cs.setStrokingColor(229f / 255f, 231f / 255f, 235f / 255f)
            cs.addRect(margin, y - infoH, contentW, infoH)
            cs.stroke()

            val billToLabel = if (isArabic) "العميل: ${invoice.customerName}" else "Bill To: ${invoice.customerName}"
            drawSafeText(cs, fonts.bold, 11f, 16, 59, 89, billToLabel, margin + 10f, y - 18f, contentW / 2f)
            if (customerPhone.isNotBlank()) {
                drawSafeText(cs, fonts.regular, 9f, 115, 128, 150, "Tel: $customerPhone", margin + 10f, y - 36f, contentW / 2f)
            }
            val issueStr = Formatters.formatDate(invoice.dateMillis, false)
            val dueStr = Formatters.formatDate(invoice.dueDateMillis, false)
            drawSafeText(cs, fonts.regular, 9.5f, 37, 37, 37, "Issue Date: $issueStr", margin + contentW * 0.56f, y - 18f, contentW * 0.4f)
            drawSafeText(cs, fonts.regular, 9.5f, 37, 37, 37, "Due Date: $dueStr", margin + contentW * 0.56f, y - 36f, contentW * 0.4f)
            y -= (infoH + 14f)

            // Line Items Table
            val colRatios = floatArrayOf(0.08f, 0.44f, 0.14f, 0.17f, 0.17f)
            val headers = listOf("#", "Item / Description", "Qty", "Unit Price", "Line Total")
            fun drawItemsHeader() {
                cs.setNonStrokingColor(8f / 255f, 127f / 255f, 168f / 255f)
                cs.addRect(margin, y - 24f, contentW, 24f)
                cs.fill()
                var cx = margin
                headers.forEachIndexed { i, h ->
                    val w = contentW * colRatios[i]
                    drawSafeText(cs, fonts.bold, 9f, 255, 255, 255, h, cx + 4f, y - 15f, w - 8f)
                    cx += w
                }
                y -= 24f
            }
            drawItemsHeader()

            val effectiveItems = if (items.isNotEmpty()) {
                items
            } else {
                listOf(InvoiceLineItem(name = "Invoice ${invoice.invoiceNumber}", quantity = 1.0, unitPrice = invoice.subtotal.takeIf { it > 0 } ?: invoice.totalAmount))
            }

            effectiveItems.forEachIndexed { idx, li ->
                val rowH = 22f
                if (y - rowH < margin + 130f) {
                    drawInvoiceFooter(cs, pageNum)
                    cs.close()
                    pageNum++
                    page = PDPage(pageSize).also { document.addPage(it) }
                    cs = PDPageContentStream(document, page)
                    y = pageH - margin
                    drawItemsHeader()
                }
                if (idx % 2 == 1) {
                    cs.setNonStrokingColor(248f / 255f, 250f / 255f, 252f / 255f)
                    cs.addRect(margin, y - rowH, contentW, rowH)
                    cs.fill()
                }
                cs.setStrokingColor(229f / 255f, 231f / 255f, 235f / 255f)
                cs.addRect(margin, y - rowH, contentW, rowH)
                cs.stroke()

                val cells = listOf(
                    "${idx + 1}",
                    li.name,
                    Formatters.formatAmount(li.quantity),
                    Formatters.formatAmount(li.unitPrice, currencySymbol),
                    Formatters.formatAmount(li.lineTotal, currencySymbol)
                )
                var cx = margin
                cells.forEachIndexed { cIdx, valStr ->
                    val w = contentW * colRatios[cIdx]
                    drawSafeText(cs, fonts.regular, 9f, 37, 37, 37, valStr, cx + 4f, y - 14f, w - 8f)
                    cx += w
                }
                y -= rowH
            }

            y -= 14f
            // Totals Summary Box (right aligned)
            val totalsW = 240f
            val totalsX = pageW - margin - totalsW
            val remainingDue = (invoice.totalAmount - invoice.paidAmount).coerceAtLeast(0.0)
            val totalLines = listOf(
                Triple("Subtotal", Formatters.formatAmount(invoice.subtotal, currencySymbol), false),
                Triple("Discount", Formatters.formatAmount(invoice.discount, currencySymbol), false),
                Triple("Tax", Formatters.formatAmount(invoice.tax, currencySymbol), false),
                Triple("Grand Total", Formatters.formatAmount(invoice.totalAmount, currencySymbol), true),
                Triple("Paid Amount", Formatters.formatAmount(invoice.paidAmount, currencySymbol), false),
                Triple("Balance Due", Formatters.formatAmount(remainingDue, currencySymbol), true)
            )
            val totalsH = totalLines.size * 20f + 12f
            cs.setNonStrokingColor(242f / 255f, 245f / 255f, 250f / 255f)
            cs.addRect(totalsX, y - totalsH, totalsW, totalsH)
            cs.fill()
            cs.setStrokingColor(8f / 255f, 127f / 255f, 168f / 255f)
            cs.addRect(totalsX, y - totalsH, totalsW, totalsH)
            cs.stroke()

            var ty = y - 18f
            totalLines.forEach { (label, amountStr, isStrong) ->
                drawSafeText(
                    cs,
                    if (isStrong) fonts.bold else fonts.regular,
                    if (isStrong) 10f else 9f,
                    16, 59, 89,
                    label,
                    totalsX + 10f,
                    ty,
                    110f
                )
                drawSafeText(
                    cs,
                    if (isStrong) fonts.bold else fonts.regular,
                    if (isStrong) 10f else 9f,
                    37, 37, 37,
                    amountStr,
                    totalsX + 124f,
                    ty,
                    108f
                )
                ty -= 20f
            }

            if (invoice.notes.isNotBlank()) {
                drawSafeText(cs, fonts.bold, 9.5f, 16, 59, 89, "Notes:", margin, y - 16f, totalsX - margin - 14f)
                drawSafeText(cs, fonts.regular, 9f, 115, 128, 150, invoice.notes, margin, y - 32f, totalsX - margin - 14f)
            }

            drawInvoiceFooter(cs, pageNum)
            cs.close()
            document.save(output)
            output.flush()
        }
    }

    private fun drawSafeText(
        stream: PDPageContentStream,
        font: PDFont,
        size: Float,
        r: Int,
        g: Int,
        b: Int,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float
    ) {
        val sanitized = sanitizeForFont(text, font)
        if (sanitized.isBlank()) return
        val clipped = fitTextToWidth(sanitized, font, size, maxWidth.coerceAtLeast(16f))
        stream.beginText()
        stream.setFont(font, size)
        stream.setNonStrokingColor(r / 255f, g / 255f, b / 255f)
        stream.newLineAtOffset(x, y)
        runCatching { stream.showText(clipped) }
            .onFailure { Log.w(TAG, "Skipped unencodable PDF text fragment: ${it.message}") }
        stream.endText()
    }

    private fun sanitizeForFont(raw: String, font: PDFont): String {
        val cleaned = raw
            .replace("\u2022", " - ")
            .replace("\r", " ")
            .replace("\n", " ")
            .replace("\t", " ")
            .trim()
        val sb = StringBuilder(cleaned.length)
        for (ch in cleaned) {
            val s = ch.toString()
            val ok = runCatching {
                font.getStringWidth(s)
                true
            }.getOrDefault(false)
            if (ok) sb.append(ch)
        }
        return sb.toString().trim()
    }

    private fun fitTextToWidth(text: String, font: PDFont, fontSize: Float, maxWidth: Float): String {
        var current = text
        while (current.length > 3) {
            val widthPt = runCatching { (font.getStringWidth(current) / 1000f) * fontSize }.getOrDefault(0f)
            if (widthPt <= maxWidth) return current
            current = current.dropLast(1)
        }
        return current
    }

    private fun loadPdfBoxLogo(document: PDDocument, path: String): PDImageXObject? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return runCatching {
            PDImageXObject.createFromFile(file.absolutePath, document)
        }.getOrNull()
    }

    companion object {
        private const val TAG = "PdfBoxDocumentService"
    }
}
