package com.example.reports

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.utils.Formatters
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a consistent multi-sheet Arabic RTL Excel (.xlsx) workbook
 * containing the Merchant Logo, Store Name, Address, Phone,
 * Statement Ledger, Invoices, Receipts & Vouchers, and Final Balance Summary.
 */
object StatementExcelExporter {

    private data class ExcelCell(
        val value: String,
        val styleIndex: Int = 4,
        val numericValue: Double? = null
    )

    private data class SheetSpec(
        val name: String,
        val colWidths: List<Int>,
        val rows: List<List<ExcelCell>>,
        val includeLogoDrawing: Boolean = false
    )

    fun exportArabicStatementXlsx(
        output: OutputStream,
        data: ArabicCustomerStatementData
    ) {
        val logoPngBytes = loadLogoPngBytes(data.merchant.logoPath)
        val sheets = listOf(
            buildStatementSheet(data, hasLogo = logoPngBytes != null),
            buildInvoicesSheet(data),
            buildReceiptsSheet(data),
            buildBalanceSummarySheet(data)
        )

        ZipOutputStream(output).use { zos ->
            fun addEntry(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }

            fun addXml(name: String, xml: String) {
                addEntry(name, xml.toByteArray(Charsets.UTF_8))
            }

            addXml("[Content_Types].xml", buildContentTypesXml(sheets.size, logoPngBytes != null))
            addXml(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            addXml("xl/workbook.xml", buildWorkbookXml(sheets))
            addXml("xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
            addXml("xl/styles.xml", buildStylesXml())

            if (logoPngBytes != null) {
                addEntry("xl/media/logo.png", logoPngBytes)
                addXml("xl/drawings/drawing1.xml", buildDrawingXml())
                addXml(
                    "xl/drawings/_rels/drawing1.xml.rels",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/logo.png"/>
</Relationships>"""
                )
            }

            sheets.forEachIndexed { idx, spec ->
                val sheetIdx = idx + 1
                addXml("xl/worksheets/sheet$sheetIdx.xml", buildWorksheetXml(spec))
                if (spec.includeLogoDrawing && logoPngBytes != null) {
                    addXml(
                        "xl/worksheets/_rels/sheet$sheetIdx.xml.rels",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>
</Relationships>"""
                    )
                }
            }
        }
        output.flush()
    }

    private fun merchantBannerRows(data: ArabicCustomerStatementData, titleAr: String, padLogoCols: Boolean): List<List<ExcelCell>> {
        val m = data.merchant
        val c = data.customer.customer
        val cur = data.currencySymbol
        val prefix = if (padLogoCols) listOf(ExcelCell("", styleIndex = 2)) else emptyList()
        return listOf(
            prefix + listOf(
                ExcelCell(m.storeName, styleIndex = 1),
                ExcelCell(titleAr, styleIndex = 1),
                ExcelCell("تاريخ الطباعة: ${Formatters.formatDate(data.generatedAtMillis, true)}", styleIndex = 1)
            ),
            prefix + listOf(
                ExcelCell("عنوان التاجر: ${m.address.ifBlank { "—" }}", styleIndex = 2),
                ExcelCell("هاتف المتجر: ${m.phone.ifBlank { "—" }}", styleIndex = 2),
                ExcelCell("العملة: $cur", styleIndex = 2)
            ),
            prefix + listOf(
                ExcelCell("العميل: ${c.fullName}", styleIndex = 2),
                ExcelCell("هاتف العميل: ${c.phone.ifBlank { "—" }}", styleIndex = 2),
                ExcelCell("رقم الحساب: ${c.accountNumber.ifBlank { "ACC-${c.id}" }}", styleIndex = 2)
            ),
            emptyList()
        )
    }

    private fun buildStatementSheet(data: ArabicCustomerStatementData, hasLogo: Boolean): SheetSpec {
        val cur = data.currencySymbol
        val rows = mutableListOf<List<ExcelCell>>()
        rows += merchantBannerRows(data, "كشف حساب عميل تفصيلي", padLogoCols = hasLogo)

        // Summary KPI row
        rows += listOf(
            ExcelCell("إجمالي الفواتير ($cur)", styleIndex = 3),
            ExcelCell("إجمالي الديون ($cur)", styleIndex = 3),
            ExcelCell("سندات القبض والمدفوعات ($cur)", styleIndex = 3),
            ExcelCell("الرصيد النهائي ($cur)", styleIndex = 3),
            ExcelCell("حالة الرصيد", styleIndex = 3)
        )
        rows += listOf(
            ExcelCell("", styleIndex = 5, numericValue = data.totalInvoicesAmount),
            ExcelCell("", styleIndex = 5, numericValue = data.customer.totalDebts),
            ExcelCell("", styleIndex = 5, numericValue = data.customer.totalPayments),
            ExcelCell("", styleIndex = 5, numericValue = data.customer.currentBalance),
            ExcelCell(data.balanceStatusAr, styleIndex = 5)
        )
        rows.add(emptyList())

        // Statement ledger header
        rows += listOf(
            ExcelCell("التاريخ", styleIndex = 3),
            ExcelCell("نوع الحركة", styleIndex = 3),
            ExcelCell("المرجع", styleIndex = 3),
            ExcelCell("البيان والملاحظات", styleIndex = 3),
            ExcelCell("مدين (+)", styleIndex = 3),
            ExcelCell("دائن (-)", styleIndex = 3),
            ExcelCell("الرصيد بعد الحركة", styleIndex = 3)
        )

        if (data.transactions.isEmpty()) {
            rows += listOf(ExcelCell("لا توجد حركات مالية في الفترة المحددة", styleIndex = 4))
        } else {
            data.transactions.forEach { tx ->
                val isCredit = ArabicStatementBuilder.isCreditTransaction(tx.type)
                val notes = listOf(tx.description, tx.notes).filter { it.isNotBlank() }.joinToString(" - ").ifBlank { "—" }
                rows += listOf(
                    ExcelCell(Formatters.formatDate(tx.dateMillis, true), styleIndex = 4),
                    ExcelCell(ArabicStatementBuilder.arabicTransactionType(tx.type), styleIndex = 4),
                    ExcelCell(tx.referenceNumber.ifBlank { "—" }, styleIndex = 4),
                    ExcelCell(notes, styleIndex = 4),
                    if (!isCredit) ExcelCell("", styleIndex = 4, numericValue = tx.amount) else ExcelCell("0", styleIndex = 4, numericValue = 0.0),
                    if (isCredit) ExcelCell("", styleIndex = 4, numericValue = tx.amount) else ExcelCell("0", styleIndex = 4, numericValue = 0.0),
                    ExcelCell("", styleIndex = 4, numericValue = tx.balanceAfter)
                )
            }
        }

        rows += listOf(
            ExcelCell("الإجمالي / الرصيد النهائي", styleIndex = 5),
            ExcelCell("${data.transactions.size} حركة", styleIndex = 5),
            ExcelCell("", styleIndex = 5),
            ExcelCell(data.balanceStatusAr, styleIndex = 5),
            ExcelCell("", styleIndex = 5, numericValue = data.periodDebtsTotal),
            ExcelCell("", styleIndex = 5, numericValue = data.periodReceiptsTotal),
            ExcelCell("", styleIndex = 5, numericValue = data.customer.currentBalance)
        )

        return SheetSpec(
            name = "كشف الحساب",
            colWidths = listOf(18, 22, 18, 34, 16, 16, 20),
            rows = rows,
            includeLogoDrawing = hasLogo
        )
    }

    private fun buildInvoicesSheet(data: ArabicCustomerStatementData): SheetSpec {
        val rows = mutableListOf<List<ExcelCell>>()
        rows += merchantBannerRows(data, "تفاصيل الفواتير", padLogoCols = false)
        rows += listOf(
            ExcelCell("رقم الفاتورة", styleIndex = 3),
            ExcelCell("تاريخ الفاتورة", styleIndex = 3),
            ExcelCell("تاريخ الاستحقاق", styleIndex = 3),
            ExcelCell("الأصناف والتفاصيل", styleIndex = 3),
            ExcelCell("المجموع الفرعي", styleIndex = 3),
            ExcelCell("الخصم", styleIndex = 3),
            ExcelCell("الضريبة", styleIndex = 3),
            ExcelCell("الإجمالي", styleIndex = 3),
            ExcelCell("المدفوع", styleIndex = 3),
            ExcelCell("المتبقي", styleIndex = 3),
            ExcelCell("الحالة", styleIndex = 3)
        )

        if (data.invoices.isEmpty()) {
            rows += listOf(ExcelCell("لا توجد فواتير مسجلة لهذا العميل", styleIndex = 4))
        } else {
            data.invoices.forEach { inv ->
                rows += listOf(
                    ExcelCell(inv.invoiceNumber, styleIndex = 4),
                    ExcelCell(Formatters.formatDate(inv.dateMillis, true), styleIndex = 4),
                    ExcelCell(Formatters.formatDate(inv.dueDateMillis, true), styleIndex = 4),
                    ExcelCell(inv.itemsSummary, styleIndex = 4),
                    ExcelCell("", styleIndex = 4, numericValue = inv.subtotal),
                    ExcelCell("", styleIndex = 4, numericValue = inv.discount),
                    ExcelCell("", styleIndex = 4, numericValue = inv.tax),
                    ExcelCell("", styleIndex = 4, numericValue = inv.totalAmount),
                    ExcelCell("", styleIndex = 4, numericValue = inv.paidAmount),
                    ExcelCell("", styleIndex = 4, numericValue = inv.remainingAmount),
                    ExcelCell(inv.statusAr, styleIndex = 4)
                )
            }
        }

        rows += listOf(
            ExcelCell("إجمالي الفواتير", styleIndex = 5),
            ExcelCell("${data.invoices.size} فاتورة", styleIndex = 5),
            ExcelCell("", styleIndex = 5),
            ExcelCell("", styleIndex = 5),
            ExcelCell("", styleIndex = 5, numericValue = data.invoices.sumOf { it.subtotal }),
            ExcelCell("", styleIndex = 5, numericValue = data.invoices.sumOf { it.discount }),
            ExcelCell("", styleIndex = 5, numericValue = data.invoices.sumOf { it.tax }),
            ExcelCell("", styleIndex = 5, numericValue = data.totalInvoicesAmount),
            ExcelCell("", styleIndex = 5, numericValue = data.totalInvoicesPaid),
            ExcelCell("", styleIndex = 5, numericValue = data.totalInvoicesRemaining),
            ExcelCell("", styleIndex = 5)
        )

        return SheetSpec(
            name = "الفواتير",
            colWidths = listOf(18, 16, 16, 36, 15, 14, 14, 16, 16, 16, 18),
            rows = rows
        )
    }

    private fun buildReceiptsSheet(data: ArabicCustomerStatementData): SheetSpec {
        val rows = mutableListOf<List<ExcelCell>>()
        rows += merchantBannerRows(data, "سندات القبض والمقبوضات", padLogoCols = false)
        rows += listOf(
            ExcelCell("رقم السند / المرجع", styleIndex = 3),
            ExcelCell("التاريخ", styleIndex = 3),
            ExcelCell("النوع", styleIndex = 3),
            ExcelCell("طريقة الدفع", styleIndex = 3),
            ExcelCell("المبلغ", styleIndex = 3),
            ExcelCell("البيان والملاحظات", styleIndex = 3)
        )

        if (data.receipts.isEmpty()) {
            rows += listOf(ExcelCell("لا توجد سندات قبض أو مدفوعات مسجلة", styleIndex = 4))
        } else {
            data.receipts.forEach { rec ->
                rows += listOf(
                    ExcelCell(rec.number, styleIndex = 4),
                    ExcelCell(Formatters.formatDate(rec.dateMillis, true), styleIndex = 4),
                    ExcelCell(rec.typeLabelAr, styleIndex = 4),
                    ExcelCell(rec.paymentMethodAr, styleIndex = 4),
                    ExcelCell("", styleIndex = 4, numericValue = rec.amount),
                    ExcelCell(rec.notes, styleIndex = 4)
                )
            }
        }

        val totalReceipts = data.receipts.filter { it.isReceiptInflow }.sumOf { it.amount }
        rows += listOf(
            ExcelCell("إجمالي سندات القبض والمقبوضات", styleIndex = 5),
            ExcelCell("${data.receipts.size} سند/دفعة", styleIndex = 5),
            ExcelCell("", styleIndex = 5),
            ExcelCell("", styleIndex = 5),
            ExcelCell("", styleIndex = 5, numericValue = totalReceipts),
            ExcelCell("", styleIndex = 5)
        )

        return SheetSpec(
            name = "سندات القبض والمدفوعات",
            colWidths = listOf(20, 16, 20, 18, 18, 36),
            rows = rows
        )
    }

    private fun buildBalanceSummarySheet(data: ArabicCustomerStatementData): SheetSpec {
        val cur = data.currencySymbol
        val rows = mutableListOf<List<ExcelCell>>()
        rows += merchantBannerRows(data, "ملخص الرصيد والمطابقة", padLogoCols = false)
        rows += listOf(
            ExcelCell("البند", styleIndex = 3),
            ExcelCell("القيمة ($cur)", styleIndex = 3),
            ExcelCell("ملاحظات", styleIndex = 3)
        )
        rows += listOf(
            ExcelCell("إجمالي الفواتير الصادرة", styleIndex = 4),
            ExcelCell("", styleIndex = 4, numericValue = data.totalInvoicesAmount),
            ExcelCell("عدد الفواتير: ${data.invoices.size}", styleIndex = 4)
        )
        rows += listOf(
            ExcelCell("إجمالي المبالغ المدفوعة على الفواتير", styleIndex = 4),
            ExcelCell("", styleIndex = 4, numericValue = data.totalInvoicesPaid),
            ExcelCell("المتبقي من الفواتير: ${Formatters.formatAmount(data.totalInvoicesRemaining, cur)}", styleIndex = 4)
        )
        rows += listOf(
            ExcelCell("إجمالي الديون والحسابات المدينة", styleIndex = 4),
            ExcelCell("", styleIndex = 4, numericValue = data.customer.totalDebts),
            ExcelCell("تشمل الرصيد الافتتاحي والفواتير والديون المباشرة", styleIndex = 4)
        )
        rows += listOf(
            ExcelCell("إجمالي سندات القبض والمدفوعات", styleIndex = 4),
            ExcelCell("", styleIndex = 4, numericValue = data.customer.totalPayments),
            ExcelCell("عدد السندات والدفعات: ${data.receipts.size}", styleIndex = 4)
        )
        rows += listOf(
            ExcelCell("الرصيد النهائي المستحق", styleIndex = 5),
            ExcelCell("", styleIndex = 5, numericValue = data.customer.currentBalance),
            ExcelCell(data.balanceStatusAr, styleIndex = 5)
        )

        return SheetSpec(
            name = "ملخص الرصيد",
            colWidths = listOf(34, 20, 42),
            rows = rows
        )
    }

    private fun loadLogoPngBytes(path: String): ByteArray? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists() || !file.isFile) return null
        val raw = runCatching { file.readBytes() }.getOrNull() ?: return null
        // Check PNG magic header: 89 50 4E 47 0D 0A 1A 0A
        if (raw.size >= 8 &&
            raw[0] == 0x89.toByte() &&
            raw[1] == 0x50.toByte() &&
            raw[2] == 0x4E.toByte() &&
            raw[3] == 0x47.toByte()
        ) {
            return raw
        }
        return runCatching {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            bmp.recycle()
            baos.toByteArray()
        }.getOrNull()
    }

    private fun buildContentTypesXml(sheetCount: Int, hasLogo: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (hasLogo) {
            append("""<Default Extension="png" ContentType="image/png"/>""")
            append("""<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""")
        }
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun buildWorkbookXml(sheets: List<SheetSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheets>""")
        sheets.forEachIndexed { idx, s ->
            val id = idx + 1
            val safeName = escapeXml(s.name.take(31))
            append("""<sheet name="$safeName" sheetId="$id" r:id="rId$id"/>""")
        }
        append("""</sheets></workbook>""")
    }

    private fun buildWorkbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="4">
    <font><sz val="10"/><color rgb="FF20262E"/><name val="Arial"/></font>
    <font><b/><sz val="12"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><sz val="10"/><color rgb="FF103B59"/><name val="Arial"/></font>
    <font><b/><sz val="11"/><color rgb="FF103B59"/><name val="Arial"/></font>
  </fonts>
  <fills count="5">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF103B59"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF2F5FA"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE4F4FA"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFD0D7E2"/></left>
      <right style="thin"><color rgb="FFD0D7E2"/></right>
      <top style="thin"><color rgb="FFD0D7E2"/></top>
      <bottom style="thin"><color rgb="FFD0D7E2"/></bottom>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="6">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"><alignment readingOrder="2" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment readingOrder="2" horizontal="right" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment readingOrder="2" horizontal="right" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment readingOrder="2" horizontal="center" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment readingOrder="2" horizontal="right" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment readingOrder="2" horizontal="right" vertical="center" wrapText="1"/></xf>
  </cellXfs>
</styleSheet>"""

    private fun buildDrawingXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing"
          xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
          xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <xdr:twoCellAnchor editAs="oneCell">
    <xdr:from><xdr:col>0</xdr:col><xdr:colOff>38100</xdr:colOff><xdr:row>0</xdr:row><xdr:rowOff>38100</xdr:rowOff></xdr:from>
    <xdr:to><xdr:col>1</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>3</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>
    <xdr:pic>
      <xdr:nvPicPr>
        <xdr:cNvPr id="2" name="MerchantLogo"/>
        <xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr>
      </xdr:nvPicPr>
      <xdr:blipFill>
        <a:blip r:embed="rId1"/>
        <a:stretch><a:fillRect/></a:stretch>
      </xdr:blipFill>
      <xdr:spPr>
        <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
      </xdr:spPr>
    </xdr:pic>
    <xdr:clientData/>
  </xdr:twoCellAnchor>
</xdr:wsDr>"""

    private fun buildWorksheetXml(spec: SheetSpec): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheetViews><sheetView workbookViewId="0" rightToLeft="1"/></sheetViews>""")
        if (spec.colWidths.isNotEmpty()) {
            append("""<cols>""")
            spec.colWidths.forEachIndexed { idx, w ->
                val colNum = idx + 1
                append("""<col min="$colNum" max="$colNum" width="$w" customWidth="1"/>""")
            }
            append("""</cols>""")
        }
        append("""<sheetData>""")
        spec.rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            val htAttr = if (rIdx in 0..2) """ ht="22" customHeight="1"""" else ""
            append("""<row r="$rowNum"$htAttr>""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${colIndexToLetters(cIdx)}$rowNum"
                val num = cell.numericValue
                if (num != null && num.isFinite()) {
                    append("""<c r="$ref" s="${cell.styleIndex}"><v>$num</v></c>""")
                } else {
                    append("""<c r="$ref" s="${cell.styleIndex}" t="inlineStr"><is><t>${escapeXml(cell.value)}</t></is></c>""")
                }
            }
            append("</row>")
        }
        append("""</sheetData>""")
        if (spec.includeLogoDrawing) {
            append("""<drawing r:id="rId1"/>""")
        }
        append("""</worksheet>""")
    }

    private fun colIndexToLetters(index: Int): String {
        var n = index + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
