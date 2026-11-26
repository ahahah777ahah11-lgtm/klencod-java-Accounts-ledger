package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.importexport.DocumentImportExtractor
import com.example.utils.Formatters
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Dedicated OCR module built on Google ML Kit Text Recognition.
 * Supports capturing paper invoices/records via FileProvider camera URIs or Photo Picker URIs,
 * recognizing spatial text lines, and structuring content into Invoice & Ledger record formats.
 */
class PaperInvoiceOcrModule(
    private val context: Context,
    private val documentExtractor: DocumentImportExtractor
) {

    fun createCameraCaptureUri(): Pair<Uri, File> {
        val dir = File(context.cacheDir, "ocr_captures").apply { mkdirs() }
        val file = File(dir, "ocr_capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return uri to file
    }

    suspend fun processImageUri(uri: Uri, sourceName: String = "captured_document.jpg"): Result<OcrStructuredResult> {
        return withContext(Dispatchers.IO) {
            try {
                val bitmap = decodeScaledBitmap(uri, maxDimension = 1800)
                    ?: return@withContext Result.failure(IllegalStateException("Unable to decode captured image"))

                val rawText = recognizeTextFromBitmap(bitmap)
                val result = structureRecognizedText(
                    rawText = rawText,
                    sourceName = sourceName,
                    previewBitmap = bitmap
                )
                Result.success(result)
            } catch (e: Exception) {
                Log.e(TAG, "ML Kit OCR failed for $sourceName", e)
                Result.failure(e)
            }
        }
    }

    suspend fun recognizeTextFromBitmap(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val visionText = recognizer.process(inputImage).awaitResult()
        if (visionText.textBlocks.isEmpty()) return visionText.text.orEmpty()

        // Sort spatially into horizontal bands (top -> left) to preserve invoice/ledger columns
        val linesWithBoxes = visionText.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val box = line.boundingBox
                val t = line.text.trim()
                if (t.isBlank()) null else Triple(box?.top ?: 0, box?.left ?: 0, t)
            }
            .sortedWith(compareBy({ it.first / 22 }, { it.second }))

        val assembled = mutableListOf<String>()
        var bandTop = Int.MIN_VALUE
        val bandTokens = mutableListOf<Pair<Int, String>>()

        fun flushBand() {
            if (bandTokens.isNotEmpty()) {
                assembled.add(bandTokens.sortedBy { it.first }.joinToString("  ") { it.second })
                bandTokens.clear()
            }
        }

        for ((top, left, text) in linesWithBoxes) {
            if (bandTop == Int.MIN_VALUE || kotlin.math.abs(top - bandTop) <= 18) {
                if (bandTop == Int.MIN_VALUE) bandTop = top
                bandTokens.add(left to text)
            } else {
                flushBand()
                bandTop = top
                bandTokens.add(left to text)
            }
        }
        flushBand()
        return assembled.joinToString("\n").ifBlank { visionText.text.orEmpty() }
    }

    /**
     * Deterministic offline parser that transforms recognized OCR text from paper invoices,
     * payment receipts, or ledger sheets into both an OcrExtractedInvoice and Ledger table rows.
     */
    fun structureRecognizedText(
        rawText: String,
        sourceName: String = "ocr_scan",
        previewBitmap: Bitmap? = null
    ): OcrStructuredResult {
        val cleanLines = rawText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val joinedLower = rawText.lowercase()
        val isReceipt = joinedLower.contains("receipt") || joinedLower.contains("payment") ||
            joinedLower.contains("سند قبض") || joinedLower.contains("ايصال") || joinedLower.contains("إيصال") ||
            joinedLower.contains("مدفوع")
        val isInvoiceKeyword = joinedLower.contains("invoice") || joinedLower.contains("inv") ||
            joinedLower.contains("qty") || joinedLower.contains("subtotal") ||
            joinedLower.contains("tax") || joinedLower.contains("vat") ||
            joinedLower.contains("فاتورة") || joinedLower.contains("ضريبة") || joinedLower.contains("الكمية")

        // Check if multi-row ledger table is detected (CSV/pipe/tab/multi-space customer records)
        val (tabCols, tabRows) = documentExtractor.parseTabularFromText(rawText)
        val hasMultiCustomerRows = tabRows.size >= 2 && tabCols.size >= 2 && !isInvoiceKeyword

        val extractedInvoice = extractInvoiceFields(cleanLines, isReceipt)
        val docKind = when {
            hasMultiCustomerRows -> OcrDocumentKind.LEDGER_TABLE
            isReceipt && extractedInvoice.items.isEmpty() -> OcrDocumentKind.RECEIPT_VOUCHER
            isInvoiceKeyword || extractedInvoice.items.isNotEmpty() -> OcrDocumentKind.INVOICE
            else -> OcrDocumentKind.LEDGER_RECORD
        }

        val finalColumns: List<String>
        val finalRows: List<Map<String, String>>
        if (hasMultiCustomerRows) {
            finalColumns = tabCols
            finalRows = tabRows
        } else {
            val formattedDate = extractedInvoice.dateMillis?.let {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it))
            }.orEmpty()
            val formattedDueDate = extractedInvoice.dueDateMillis?.let {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it))
            }.orEmpty()

            finalColumns = listOf(
                "customer_name", "phone", "amount", "transaction_type",
                "date", "due_date", "description", "reference_number", "notes"
            )
            val effectiveAmt = when {
                isReceipt && extractedInvoice.paidAmount > 0.0 -> extractedInvoice.paidAmount
                extractedInvoice.totalAmount > 0.0 -> extractedInvoice.totalAmount
                extractedInvoice.paidAmount > 0.0 -> extractedInvoice.paidAmount
                else -> extractedInvoice.items.sumOf { it.lineTotal }
            }
            val singleRow = linkedMapOf(
                "customer_name" to extractedInvoice.partyName.ifBlank { "OCR Customer" },
                "phone" to extractedInvoice.phone,
                "amount" to if (effectiveAmt > 0.0) effectiveAmt.toString() else "",
                "transaction_type" to if (isReceipt) "PAYMENT" else "DEBT",
                "date" to formattedDate,
                "due_date" to formattedDueDate,
                "description" to buildString {
                    if (extractedInvoice.invoiceNumber.isNotBlank()) {
                        append("OCR #${extractedInvoice.invoiceNumber}")
                    } else {
                        append(if (isReceipt) "OCR Receipt" else "OCR Paper Invoice")
                    }
                    if (extractedInvoice.items.isNotEmpty()) {
                        append(" (${extractedInvoice.items.size} items)")
                    }
                },
                "reference_number" to extractedInvoice.invoiceNumber,
                "notes" to extractedInvoice.notes.take(240)
            )
            finalRows = if (rawText.isNotBlank()) listOf(singleRow) else emptyList()
        }

        val confidenceNotes = buildString {
            append("${cleanLines.size} line(s) recognized")
            if (extractedInvoice.merchantName.isNotBlank()) append(" • ${extractedInvoice.merchantName}")
            if (extractedInvoice.dateMillis != null) {
                append(" • ${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(extractedInvoice.dateMillis))}")
            }
            if (extractedInvoice.items.isNotEmpty()) append(" • ${extractedInvoice.items.size} item(s)")
            if (extractedInvoice.totalAmount > 0.0) append(" • Total: ${extractedInvoice.totalAmount}")
        }

        return OcrStructuredResult(
            sourceName = sourceName,
            documentKind = docKind,
            rawText = rawText,
            lineCount = cleanLines.size,
            confidenceNotes = confidenceNotes,
            invoice = extractedInvoice,
            columns = finalColumns,
            ledgerRows = finalRows,
            previewBitmap = previewBitmap
        )
    }

    private fun extractInvoiceFields(lines: List<String>, isReceipt: Boolean): OcrExtractedInvoice {
        val phoneRegex = Regex("""(\+?\d[\d\-\s]{6,14}\d)""")
        val invNoRegex = Regex("""(?i)(?:invoice|inv|bill|receipt|order|فاتورة|سند|إيصال)\s*(?:no\.?|number|#|id|رقم)?\s*[:#\-]?\s*([A-Z0-9\-/]{2,20})""")
        val monthNames = "(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*"
        val dateRegex = Regex(
            """(?i)(\d{4}[-/.]\d{1,2}[-/.]\d{1,2}(?:\s+\d{1,2}:\d{2}(?::\d{2})?)?|\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4}(?:\s+\d{1,2}:\d{2}(?::\d{2})?)?|\d{1,2}\s+$monthNames,?\s+\d{2,4}(?:\s+\d{1,2}:\d{2}(?::\d{2})?)?|$monthNames\s+\d{1,2},?\s+\d{2,4}(?:\s+\d{1,2}:\d{2}(?::\d{2})?)?)"""
        )

        var merchantName = ""
        var partyName = ""
        var phone = ""
        var invoiceNumber = ""
        var dateMillis: Long? = null
        var hasExplicitDateLabel = false
        var dueDateMillis: Long? = null
        var subtotal = 0.0
        var discount = 0.0
        var tax = 0.0
        var grandTotalAmount = 0.0
        var genericTotalAmount = 0.0
        var paidAmount = 0.0
        val lineItems = mutableListOf<OcrStructuredLineItem>()

        for (line in lines) {
            val normalized = Formatters.normalizeArabicDigits(line)
            val lower = normalized.lowercase()

            // Invoice / receipt number
            if (invoiceNumber.isBlank()) {
                invNoRegex.find(normalized)?.groupValues?.getOrNull(1)?.let {
                    if (it.any { ch -> ch.isDigit() }) invoiceNumber = it.trim()
                }
            }

            // Dates (including timestamps & month names)
            val dateMatch = dateRegex.find(normalized)?.value
            if (dateMatch != null) {
                val parsed = Formatters.parseFlexibleDate(dateMatch)
                if (parsed != null) {
                    val isExplicitDate = lower.contains("date") || lower.contains("تاريخ") || lower.contains("التاريخ")
                    if (lower.contains("due") || lower.contains("استحقاق")) {
                        if (dueDateMillis == null) dueDateMillis = parsed
                    } else if (dateMillis == null || (isExplicitDate && !hasExplicitDateLabel)) {
                        dateMillis = parsed
                        if (isExplicitDate) hasExplicitDateLabel = true
                    }
                }
            }

            // Phone (strip matched invoice number and dates so INV-2026-441 / YYYY-MM-DD aren't misread as phones)
            val isExplicitPhoneLine = lower.contains("phone") || lower.contains("tel") ||
                lower.contains("mobile") || lower.contains("هاتف") ||
                lower.contains("جوال") || lower.contains("موبايل")
            val phoneCandidateLine = normalized
                .let { s -> if (invoiceNumber.isNotBlank()) s.replace(invoiceNumber, " ") else s }
                .replace(dateRegex, " ")
            if (phone.isBlank() || isExplicitPhoneLine) {
                phoneRegex.find(phoneCandidateLine)?.value?.let { match ->
                    val cleaned = Formatters.normalizePhone(match)
                    if (Formatters.isValidPhone(cleaned) && (isExplicitPhoneLine || cleaned.length >= 8)) {
                        phone = cleaned
                    }
                }
            }

            // Merchant / Store explicit labels or "Welcome to ..."
            val merchantLabelMatch = Regex(
                """(?i)(?:merchant|store|vendor|shop|seller|company|branch|business|المتجر|المحل|التاجر|البائع|الشركة|مؤسسة|فرع)\s*[:\-]\s*(.+)"""
            ).find(normalized)
            if (merchantLabelMatch != null && merchantName.isBlank()) {
                merchantName = merchantLabelMatch.groupValues[1]
                    .replace(phoneRegex, "")
                    .trim()
            } else if (merchantName.isBlank()) {
                Regex("""(?i)welcome\s+to\s+(.+)""").find(normalized)?.groupValues?.getOrNull(1)?.let {
                    val candidate = it.replace(phoneRegex, "").trim(' ', '-', '*', '!')
                    if (candidate.length >= 2) merchantName = candidate
                }
            }

            // Customer / Client name label
            val partyMatch = Regex("""(?i)(?:customer|client|bill to|to|العميل|السيد|اسم العميل)\s*[:\-]\s*(.+)""").find(normalized)
            if (partyMatch != null && partyName.isBlank()) {
                partyName = partyMatch.groupValues[1]
                    .replace(phoneRegex, "")
                    .trim()
            }

            // Financial totals (skip registration/tax IDs, item counts, and change due)
            val isRegOrIdLine = lower.contains("vat no") || lower.contains("vat #") ||
                lower.contains("tax no") || lower.contains("tax id") || lower.contains("trn") ||
                lower.contains("tin") || lower.contains("cr no") || lower.contains("c.r.") ||
                lower.contains("auth code") || lower.contains("الرقم الضريبي") || lower.contains("سجل تجاري")
            val isItemCountLine = lower.contains("total items") || lower.contains("item count") ||
                lower.contains("items count") || lower.contains("total qty") ||
                lower.contains("total quantity") || lower.contains("عدد الأصناف") ||
                lower.contains("عدد القطع") || lower.contains("الكمية الإجمالية")
            val isChangeLine = lower.startsWith("change") || lower.contains(" change") ||
                lower.contains("cashback") || lower.contains("الباقي")

            val trailingAmount = extractLastNumber(normalized)
            when {
                isRegOrIdLine || isItemCountLine || isChangeLine -> Unit
                lower.contains("subtotal") || lower.contains("sub total") || lower.contains("sub-total") ||
                    lower.contains("المجموع الفرعي") ->
                    if (trailingAmount != null && trailingAmount > 0) subtotal = trailingAmount
                lower.contains("discount") || lower.contains("خصم") ->
                    if (trailingAmount != null && trailingAmount >= 0) discount = trailingAmount
                lower.contains("tax") || lower.contains("vat") || lower.contains("gst") || lower.contains("ضريب") ->
                    if (trailingAmount != null && trailingAmount >= 0) tax = trailingAmount
                lower.contains("paid") || lower.contains("tendered") || lower.contains("amount paid") ||
                    (lower.contains("cash") && !lower.contains("cash receipt")) ||
                    lower.contains("المدفوع") || lower.contains("سداد") ->
                    if (trailingAmount != null && trailingAmount > 0) paidAmount = trailingAmount
                lower.contains("grand total") || lower.contains("net total") || lower.contains("total due") ||
                    lower.contains("amount due") || lower.contains("balance due") || lower.contains("total amount") ||
                    lower.contains("net payable") || lower.contains("to pay") ||
                    lower.contains("الإجمالي النهائي") || lower.contains("الاجمالي النهائي") ||
                    lower.contains("صافي الفاتورة") || lower.contains("المبلغ المستحق") || lower.contains("المطلوب") ->
                    if (trailingAmount != null && trailingAmount > 0) grandTotalAmount = trailingAmount
                lower.startsWith("total") || lower.contains(" total") ||
                    lower.contains("الإجمالي") || lower.contains("الاجمالي") ||
                    lower.contains("الصافي") || lower.contains("المجموع") ->
                    if (trailingAmount != null && trailingAmount > 0) genericTotalAmount = trailingAmount
                else -> {
                    // Check if line looks like a line item: "<Item Name>   <qty>   <unitPrice>   <total>" or "<Item Name>  <amount>"
                    parseLineItem(normalized)?.let { item ->
                        if (item.name.length >= 2 && item.lineTotal > 0.0) {
                            lineItems.add(item)
                        }
                    }
                }
            }
        }

        // Heuristic: detect Merchant/Store header from top receipt lines when not explicitly labeled
        if (merchantName.isBlank()) {
            for (line in lines.take(6)) {
                val n = Formatters.normalizeArabicDigits(line)
                val l = n.lowercase()
                val letterCount = n.count { it.isLetter() }
                val looksLikeBoilerplate = l.contains("invoice") || l.contains("receipt") ||
                    l.contains("date") || l.contains("customer") || l.contains("client") ||
                    l.contains("phone") || l.contains("tel") || l.contains("mobile") ||
                    l.contains("trn") || l.contains("vat") || l.contains("tax") ||
                    l.contains("cr ") || l.contains("c.r") || l.contains("cashier") ||
                    l.contains("subtotal") || l.contains("total") || l.contains("qty") ||
                    l.contains("فاتورة") || l.contains("إيصال") || l.contains("ايصال") ||
                    l.contains("العميل") || l.contains("التاريخ") || l.contains("الرقم الضريبي") ||
                    l.contains("سجل تجاري")
                val isOnlySymbolsOrNumbers = letterCount < 2 || Formatters.parseAmount(n) != null
                val matchesDate = dateRegex.find(n)?.value == n
                val isLineItem = parseLineItem(n) != null
                if (!looksLikeBoilerplate && !isOnlySymbolsOrNumbers && !matchesDate && !isLineItem) {
                    merchantName = n.replace(phoneRegex, "").trim(' ', '-', '*', '|')
                    if (merchantName.isNotBlank()) break
                }
            }
        }

        // If partyName wasn't explicitly labeled, fall back to merchantName or first descriptive non-header line
        if (partyName.isBlank()) {
            partyName = merchantName.ifBlank {
                lines.firstOrNull { line ->
                    val n = Formatters.normalizeArabicDigits(line)
                    val l = n.lowercase()
                    n.count { it.isLetter() } >= 2 &&
                        !l.contains("invoice") && !l.contains("receipt") && !l.contains("total") &&
                        !l.contains("date") && !l.contains("qty") && !l.contains("فاتورة") &&
                        !l.contains("trn") && !l.contains("vat") &&
                        Formatters.parseAmount(n) == null &&
                        dateRegex.find(n)?.value != n &&
                        parseLineItem(n) == null
                }?.replace(phoneRegex, "")?.trim().orEmpty()
            }
        }
        if (merchantName.isBlank() && partyName.isNotBlank()) {
            merchantName = partyName
        }

        if (subtotal == 0.0 && lineItems.isNotEmpty()) {
            subtotal = lineItems.sumOf { it.lineTotal }
        }
        var totalAmount = when {
            grandTotalAmount > 0.0 -> grandTotalAmount
            genericTotalAmount > 0.0 -> genericTotalAmount
            subtotal > 0.0 -> (subtotal - discount + tax).coerceAtLeast(0.0)
            paidAmount > 0.0 -> paidAmount
            else -> extractLargestAmount(lines, dateRegex)
        }
        if (isReceipt && paidAmount == 0.0 && totalAmount > 0.0) {
            paidAmount = totalAmount
        }

        return OcrExtractedInvoice(
            merchantName = merchantName,
            partyName = partyName,
            phone = phone,
            invoiceNumber = invoiceNumber,
            dateMillis = dateMillis,
            dueDateMillis = dueDateMillis,
            subtotal = subtotal,
            discount = discount,
            tax = tax,
            totalAmount = totalAmount,
            paidAmount = paidAmount,
            transactionTypeHint = if (isReceipt) "PAYMENT" else "DEBT",
            items = lineItems,
            notes = lines.take(4).joinToString(" | ")
        )
    }

    private fun parseLineItem(line: String): OcrStructuredLineItem? {
        // Ignore pure date/phone/header lines
        val lower = line.lowercase()
        if (lower.contains("phone") || lower.contains("tel") || lower.contains("date") ||
            lower.contains("invoice #") || lower.contains("receipt #") ||
            lower.contains("trn") || lower.contains("vat no") || lower.contains("tax id")
        ) return null
        val tokens = line.split(Regex("""\s{2,}|\||\t""")).map { it.trim() }.filter { it.isNotBlank() }
        if (tokens.size >= 3) {
            val nums = tokens.drop(1).mapNotNull { Formatters.parseAmount(it) }
            val itemName = tokens.first()
            if (Formatters.parseAmount(itemName) == null && nums.size >= 2) {
                return if (nums.size >= 3) {
                    OcrStructuredLineItem(
                        name = itemName,
                        quantity = nums[0].coerceAtLeast(0.01),
                        unitPrice = nums[1],
                        lineTotal = nums[2]
                    )
                } else {
                    val qty = if (nums[0] in 1.0..1000.0 && nums[1] >= nums[0]) nums[0] else 1.0
                    val price = if (qty > 1.0) nums[1] / qty else nums[0]
                    OcrStructuredLineItem(
                        name = itemName,
                        quantity = qty,
                        unitPrice = price,
                        lineTotal = nums.last()
                    )
                }
            }
        }
        // Fallback single-line "<Name> <Price>" where price has decimal or currency
        val match = Regex("""^([A-Za-z\u0600-\u06FF][A-Za-z0-9\u0600-\u06FF\s\-]{1,40})\s+(\d+(?:\.\d{1,2})?)\s*(?:SAR|USD|YER|AED|EUR|GBP|ر\.س|ريال)?$""", RegexOption.IGNORE_CASE).find(line)
        if (match != null) {
            val name = match.groupValues[1].trim()
            val price = match.groupValues[2].toDoubleOrNull() ?: return null
            if (price > 0.0 && !Formatters.isValidPhone(match.groupValues[2])) {
                return OcrStructuredLineItem(name = name, quantity = 1.0, unitPrice = price, lineTotal = price)
            }
        }
        return null
    }

    private fun extractLastNumber(line: String): Double? {
        val matches = Regex("""-?\d[\d,]*(?:\.\d+)?""").findAll(line).toList()
        for (m in matches.reversed()) {
            val raw = m.value
            val nextIdx = m.range.last + 1
            if (nextIdx < line.length && line[nextIdx] == '%') continue // Skip percentage rates like 15%
            if (raw.length >= 7 && !raw.contains('.')) continue // Skip likely phone / VAT / CR IDs
            val parsed = Formatters.parseAmount(raw)
            if (parsed != null) return parsed
        }
        return null
    }

    private fun extractLargestAmount(lines: List<String>, dateRegex: Regex? = null): Double {
        var best = 0.0
        for (line in lines) {
            val n = Formatters.normalizeArabicDigits(line)
            val l = n.lowercase()
            if (l.contains("trn") || l.contains("vat no") || l.contains("tax no") ||
                l.contains("tax id") || l.contains("cr ") || l.contains("phone") || l.contains("tel")
            ) continue
            val stripped = if (dateRegex != null) n.replace(dateRegex, " ") else n
            val amt = extractLastNumber(stripped) ?: continue
            if (amt > best && amt < 10_000_000.0) best = amt
        }
        return best
    }

    private fun decodeScaledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        var sampleSize = 1
        if (origW > 0 && origH > 0) {
            while ((origW / sampleSize) > maxDimension || (origH / sampleSize) > maxDimension) {
                sampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val maxSide = maxOf(decoded.width, decoded.height)
        if (maxSide <= maxDimension) return decoded
        val scale = maxDimension.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true
        ).also {
            if (it != decoded) decoded.recycle()
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if (cont.isActive) cont.resume(it) }
        addOnFailureListener { if (cont.isActive) cont.resumeWithException(it) }
    }

    companion object {
        private const val TAG = "PaperInvoiceOcrModule"
    }
}
