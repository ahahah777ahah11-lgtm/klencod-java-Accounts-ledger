package com.example.reports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.utils.Formatters
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream

/**
 * Native Android PdfDocument renderer for Arabic Customer Account Statements.
 * Uses StaticLayout + Cairo/Tajawal Typefaces so Arabic text renders properly shaped,
 * connected, and RTL-aligned alongside the merchant logo, name, address,
 * customer details, ledger statement, invoices, receipts, and balance summary.
 */
class ArabicStatementPdfRenderer(private val context: Context) {

    private val pageWidth = 595
    private val pageHeight = 842
    private val margin = 28f
    private val contentWidth = pageWidth - margin * 2f

    private val colorNavy = Color.rgb(16, 59, 89)
    private val colorTeal = Color.rgb(0, 213, 217)
    private val colorPrimary = Color.rgb(8, 127, 168)
    private val colorBgSoft = Color.rgb(242, 245, 250)
    private val colorHeaderRow = Color.rgb(228, 244, 250)
    private val colorZebra = Color.rgb(248, 250, 252)
    private val colorBorder = Color.rgb(220, 226, 234)
    private val colorTextDark = Color.rgb(32, 38, 46)
    private val colorTextMuted = Color.rgb(100, 112, 128)
    private val colorDanger = Color.rgb(190, 45, 45)
    private val colorSuccess = Color.rgb(24, 135, 84)

    fun render(output: OutputStream, data: ArabicCustomerStatementData) {
        val regularFont = runCatching {
            ResourcesCompat.getFont(context, R.font.cairo)
        }.getOrNull() ?: Typeface.DEFAULT
        val boldFont = runCatching {
            ResourcesCompat.getFont(context, R.font.tajawal)
        }.getOrNull() ?: Typeface.create(regularFont, Typeface.BOLD)

        val logoBitmap = loadLogoBitmap(data.merchant.logoPath)

        val pdf = PdfDocument()
        try {
            var pageNum = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            var y = margin

            fun drawFooter(c: Canvas, pIdx: Int) {
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorTeal }
                c.drawRect(margin, pageHeight - 32f, margin + contentWidth, pageHeight - 30f, barPaint)
                val footerLeft = buildString {
                    append(data.merchant.storeName)
                    if (data.merchant.address.isNotBlank()) append(" - ${data.merchant.address}")
                    if (data.merchant.phone.isNotBlank()) append(" - ${data.merchant.phone}")
                }
                drawRtlText(
                    canvas = c,
                    text = "$footerLeft   |   صفحة $pIdx",
                    x = margin,
                    y = pageHeight - 24f,
                    width = contentWidth,
                    font = regularFont,
                    sizeSp = 8.5f,
                    color = colorTextMuted,
                    alignment = Layout.Alignment.ALIGN_CENTER
                )
            }

            fun newPage() {
                drawFooter(canvas, pageNum)
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = margin
            }

            fun ensureSpace(neededHeight: Float, onNewPage: (() -> Unit)? = null) {
                if (y + neededHeight > pageHeight - 44f) {
                    newPage()
                    onNewPage?.invoke()
                }
            }

            // 1. Merchant Branded Header (Logo on right in RTL, Store Name, Address, Phone, Title)
            val bannerH = 92f
            val navyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorNavy }
            canvas.drawRoundRect(
                RectF(margin, y, margin + contentWidth, y + bannerH),
                10f, 10f, navyPaint
            )
            val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorTeal }
            canvas.drawRect(margin, y + bannerH - 4f, margin + contentWidth, y + bannerH, stripePaint)

            val logoSize = 64f
            val hasLogo = logoBitmap != null
            if (logoBitmap != null) {
                val logoLeft = margin + contentWidth - logoSize - 14f
                val logoTop = y + (bannerH - logoSize - 4f) / 2f
                val logoRect = RectF(logoLeft, logoTop, logoLeft + logoSize, logoTop + logoSize)
                val whiteBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                canvas.drawRoundRect(logoRect, 8f, 8f, whiteBg)
                val insetRect = RectF(logoLeft + 4f, logoTop + 4f, logoLeft + logoSize - 4f, logoTop + logoSize - 4f)
                canvas.drawBitmap(logoBitmap, null, insetRect, Paint(Paint.FILTER_BITMAP_FLAG))
            }

            val textAreaW = if (hasLogo) contentWidth - logoSize - 38f else contentWidth - 28f
            val textLeft = margin + 14f

            drawRtlText(
                canvas = canvas,
                text = data.merchant.storeName,
                x = textLeft,
                y = y + 10f,
                width = textAreaW,
                font = boldFont,
                sizeSp = 15.5f,
                color = Color.WHITE
            )
            val addressLine = buildString {
                if (data.merchant.address.isNotBlank()) {
                    append("العنوان: ${data.merchant.address}")
                }
                if (data.merchant.phone.isNotBlank()) {
                    if (isNotEmpty()) append("   |   ")
                    append("هاتف: ${data.merchant.phone}")
                }
            }.ifBlank { "دفتر الحسابات الذكي" }

            drawRtlText(
                canvas = canvas,
                text = addressLine,
                x = textLeft,
                y = y + 34f,
                width = textAreaW,
                font = regularFont,
                sizeSp = 9.5f,
                color = Color.rgb(214, 244, 250)
            )
            drawRtlText(
                canvas = canvas,
                text = "كشف حساب عميل تفصيلي   •   تاريخ الإصدار: ${Formatters.formatDate(data.generatedAtMillis, true)}",
                x = textLeft,
                y = y + 56f,
                width = textAreaW,
                font = boldFont,
                sizeSp = 10f,
                color = colorTeal
            )
            y += bannerH + 12f

            // 2. Customer Profile Box
            val custBoxH = 66f
            drawCardRect(canvas, margin, y, contentWidth, custBoxH, colorBgSoft, colorBorder)
            val c = data.customer.customer
            val periodText = when {
                data.fromDateMillis != null || data.toDateMillis != null ->
                    "من ${Formatters.formatDate(data.fromDateMillis, true)} إلى ${Formatters.formatDate(data.toDateMillis, true)}"
                else -> "كامل الفترة المسجلة"
            }
            drawRtlText(
                canvas = canvas,
                text = "بيانات العميل: ${c.fullName}    |    رقم الحساب: ${c.accountNumber.ifBlank { "ACC-${c.id}" }}",
                x = margin + 12f,
                y = y + 8f,
                width = contentWidth - 24f,
                font = boldFont,
                sizeSp = 11f,
                color = colorNavy
            )
            val custContact = buildString {
                append("الهاتف: ${c.phone.ifBlank { "—" }}")
                if (c.address.isNotBlank()) append("   |   العنوان: ${c.address}")
                append("   |   الفترة: $periodText")
            }
            drawRtlText(
                canvas = canvas,
                text = custContact,
                x = margin + 12f,
                y = y + 32f,
                width = contentWidth - 24f,
                font = regularFont,
                sizeSp = 9f,
                color = colorTextMuted
            )
            y += custBoxH + 10f

            // 3. 4 Summary KPI Cards (RTL 2x2 grid)
            val kpiGap = 8f
            val kpiW = (contentWidth - kpiGap) / 2f
            val kpiH = 42f
            val cur = data.currencySymbol
            val kpiCards = listOf(
                Triple("إجمالي الفواتير", Formatters.formatAmount(data.totalInvoicesAmount, cur), colorPrimary),
                Triple("إجمالي الديون", Formatters.formatAmount(data.customer.totalDebts, cur), colorDanger),
                Triple("سندات القبض والمدفوعات", Formatters.formatAmount(data.customer.totalPayments, cur), colorSuccess),
                Triple("الرصيد النهائي (${data.balanceStatusAr})", Formatters.formatAmount(data.customer.currentBalance, cur), colorNavy)
            )
            kpiCards.chunked(2).forEach { pair ->
                ensureSpace(kpiH + 8f)
                pair.forEachIndexed { idx, (label, value, accent) ->
                    // In RTL display order: idx 0 on right, idx 1 on left
                    val boxX = if (idx == 0) margin + kpiW + kpiGap else margin
                    drawCardRect(canvas, boxX, y, kpiW, kpiH, Color.WHITE, colorBorder)
                    val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
                    canvas.drawRect(boxX + kpiW - 4f, y, boxX + kpiW, y + kpiH, accentPaint)
                    drawRtlText(canvas, label, boxX + 8f, y + 6f, kpiW - 18f, regularFont, 8.5f, colorTextMuted)
                    drawRtlText(canvas, value, boxX + 8f, y + 21f, kpiW - 18f, boldFont, 11f, accent)
                }
                y += kpiH + 8f
            }
            y += 6f

            // Helper for RTL table drawing (first column visually on the right)
            fun drawSectionHeading(heading: String) {
                ensureSpace(32f)
                drawCardRect(canvas, margin, y, contentWidth, 24f, colorNavy, colorNavy)
                drawRtlText(canvas, heading, margin + 10f, y + 4f, contentWidth - 20f, boldFont, 10.5f, Color.WHITE)
                y += 28f
            }

            fun drawTable(
                colTitles: List<String>,
                colWeights: FloatArray,
                rows: List<List<String>>,
                emptyText: String
            ) {
                val hdrH = 24f
                fun drawHeader() {
                    drawCardRect(canvas, margin, y, contentWidth, hdrH, colorHeaderRow, colorPrimary)
                    var rightCursor = margin + contentWidth
                    colTitles.forEachIndexed { i, title ->
                        val w = contentWidth * colWeights[i]
                        val left = rightCursor - w
                        drawRtlText(canvas, title, left + 4f, y + 5f, w - 8f, boldFont, 8.5f, colorNavy)
                        rightCursor = left
                    }
                    y += hdrH
                }

                if (rows.isEmpty()) {
                    ensureSpace(28f)
                    drawCardRect(canvas, margin, y, contentWidth, 24f, colorZebra, colorBorder)
                    drawRtlText(canvas, emptyText, margin + 8f, y + 5f, contentWidth - 16f, regularFont, 9f, colorTextMuted, Layout.Alignment.ALIGN_CENTER)
                    y += 30f
                    return
                }

                ensureSpace(hdrH + 24f)
                drawHeader()

                val rowH = 24f
                rows.forEachIndexed { rIdx, row ->
                    ensureSpace(rowH) { drawHeader() }
                    val bg = if (rIdx % 2 == 1) colorZebra else Color.WHITE
                    drawCardRect(canvas, margin, y, contentWidth, rowH, bg, colorBorder)
                    var rightCursor = margin + contentWidth
                    row.forEachIndexed { cIdx, cell ->
                        val w = contentWidth * colWeights[cIdx]
                        val left = rightCursor - w
                        drawRtlText(canvas, cell, left + 4f, y + 5f, w - 8f, regularFont, 8.2f, colorTextDark, maxLines = 1)
                        rightCursor = left
                    }
                    y += rowH
                }
                y += 10f
            }

            // 4. Statement Transactions Table
            drawSectionHeading("أولاً: تفاصيل كشف الحساب والرصيد التراكمي (${data.transactions.size})")
            val txHeaders = listOf("التاريخ", "نوع الحركة", "المرجع والبيان", "مدين (+)", "دائن (-)", "الرصيد")
            val txWeights = floatArrayOf(0.14f, 0.17f, 0.27f, 0.14f, 0.14f, 0.14f)
            val txRows = data.transactions.map { tx ->
                val isCredit = ArabicStatementBuilder.isCreditTransaction(tx.type)
                val desc = listOf(tx.referenceNumber, tx.description, tx.notes)
                    .filter { it.isNotBlank() }
                    .joinToString(" - ")
                    .ifBlank { "—" }
                listOf(
                    Formatters.formatDate(tx.dateMillis, true),
                    ArabicStatementBuilder.arabicTransactionType(tx.type),
                    desc,
                    if (!isCredit) Formatters.formatAmount(tx.amount, cur) else "—",
                    if (isCredit) Formatters.formatAmount(tx.amount, cur) else "—",
                    Formatters.formatAmount(tx.balanceAfter, cur)
                )
            }
            drawTable(txHeaders, txWeights, txRows, "لا توجد حركات مالية في الفترة المحددة")

            // 5. Invoices Table
            drawSectionHeading("ثانياً: تفاصيل الفواتير (${data.invoices.size})")
            val invHeaders = listOf("رقم الفاتورة", "التاريخ", "الأصناف / البيان", "الإجمالي", "المدفوع", "المتبقي", "الحالة")
            val invWeights = floatArrayOf(0.14f, 0.13f, 0.25f, 0.12f, 0.12f, 0.12f, 0.12f)
            val invRows = data.invoices.map { inv ->
                listOf(
                    inv.invoiceNumber,
                    Formatters.formatDate(inv.dateMillis, true),
                    inv.itemsSummary,
                    Formatters.formatAmount(inv.totalAmount, cur),
                    Formatters.formatAmount(inv.paidAmount, cur),
                    Formatters.formatAmount(inv.remainingAmount, cur),
                    inv.statusAr
                )
            }
            drawTable(invHeaders, invWeights, invRows, "لا توجد فواتير مسجلة لهذا العميل في الفترة المحددة")

            // 6. Receipts & Vouchers Table
            drawSectionHeading("ثالثاً: سندات القبض والمقبوضات (${data.receipts.size})")
            val recHeaders = listOf("رقم السند", "التاريخ", "النوع", "طريقة الدفع", "المبلغ", "البيان")
            val recWeights = floatArrayOf(0.16f, 0.14f, 0.16f, 0.15f, 0.15f, 0.24f)
            val recRows = data.receipts.map { r ->
                listOf(
                    r.number,
                    Formatters.formatDate(r.dateMillis, true),
                    r.typeLabelAr,
                    r.paymentMethodAr,
                    Formatters.formatAmount(r.amount, cur),
                    r.notes
                )
            }
            drawTable(recHeaders, recWeights, recRows, "لا توجد سندات قبض أو مدفوعات مسجلة")

            // 7. Final Balance Box
            ensureSpace(88f)
            val summaryBoxH = 82f
            drawCardRect(canvas, margin, y, contentWidth, summaryBoxH, colorHeaderRow, colorPrimary)
            drawRtlText(
                canvas = canvas,
                text = "رابعاً: خلاصة الحساب والرصيد النهائي",
                x = margin + 12f,
                y = y + 8f,
                width = contentWidth - 24f,
                font = boldFont,
                sizeSp = 11f,
                color = colorNavy
            )
            drawRtlText(
                canvas = canvas,
                text = "إجمالي الفواتير: ${Formatters.formatAmount(data.totalInvoicesAmount, cur)}   |   إجمالي الديون: ${Formatters.formatAmount(data.customer.totalDebts, cur)}   |   إجمالي المقبوضات: ${Formatters.formatAmount(data.customer.totalPayments, cur)}",
                x = margin + 12f,
                y = y + 32f,
                width = contentWidth - 24f,
                font = regularFont,
                sizeSp = 9.2f,
                color = colorTextDark
            )
            drawRtlText(
                canvas = canvas,
                text = "الرصيد النهائي: ${Formatters.formatAmount(data.customer.currentBalance, cur)}  (${data.balanceStatusAr})",
                x = margin + 12f,
                y = y + 54f,
                width = contentWidth - 24f,
                font = boldFont,
                sizeSp = 12f,
                color = if (data.customer.currentBalance > 0.005) colorDanger else colorSuccess
            )

            drawFooter(canvas, pageNum)
            pdf.finishPage(page)
            pdf.writeTo(output)
            output.flush()
        } finally {
            pdf.close()
            logoBitmap?.recycle()
        }
    }

    private fun loadLogoBitmap(path: String): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun drawCardRect(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        fillColor: Int,
        borderColor: Int
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val rect = RectF(x, y, x + w, y + h)
        canvas.drawRect(rect, fill)
        canvas.drawRect(rect, stroke)
    }

    private fun drawRtlText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        width: Float,
        font: Typeface,
        sizeSp: Float,
        color: Int,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        maxLines: Int = 2
    ) {
        if (text.isBlank()) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = font
            this.textSize = sizeSp
            this.color = color
        }
        val safeWidth = width.toInt().coerceAtLeast(16)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, safeWidth)
            .setAlignment(alignment)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setMaxLines(maxLines)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    companion object {
        fun printPdfFile(context: Context, pdfFile: File, jobName: String) {
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onLayoutCancelled()
                        return
                    }
                    val info = PrintDocumentInfo.Builder(pdfFile.name)
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build()
                    callback.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback
                ) {
                    runCatching {
                        FileInputStream(pdfFile).use { input ->
                            FileOutputStream(destination.fileDescriptor).use { output ->
                                input.copyTo(output)
                            }
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }.onFailure { err ->
                        callback.onWriteFailed(err.message)
                    }
                }
            }
            printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        }
    }
}
