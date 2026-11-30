package com.example.importexport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.example.utils.Formatters
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DocumentExtractionResult(
    val fileName: String,
    val fileType: String, // "PDF" or "OCR"
    val rawText: String,
    val columns: List<String>,
    val rows: List<Map<String, String>>,
    val previewBitmap: Bitmap? = null,
    val usedOcrFallback: Boolean = false,
    val fileSha256: String = ""
)

class DocumentImportExtractor(private val context: Context) {

    private val pdfBoxInitialized = AtomicBoolean(false)

    private fun ensurePdfBoxInitialized() {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            runCatching {
                PDFBoxResourceLoader.init(context.applicationContext)
            }.onFailure {
                pdfBoxInitialized.set(false)
                Log.w(TAG, "PDFBox init warning: ${it.message}")
            }
        }
    }

    suspend fun extractPdfUri(uri: Uri, fileName: String): Result<DocumentExtractionResult> {
        return try {
            ensurePdfBoxInitialized()
            val tempDir = File(context.cacheDir, "doc_imports").apply { mkdirs() }
            val tempPdf = File(tempDir, "doc_${System.currentTimeMillis()}.pdf")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { output -> input.copyTo(output) }
            } ?: return Result.failure(IllegalStateException("Unable to read selected PDF file"))

            val extractedText = runCatching {
                PDDocument.load(tempPdf).use { document ->
                    val stripper = PDFTextStripper().apply {
                        sortByPosition = true
                    }
                    stripper.getText(document).orEmpty().trim()
                }
            }.getOrElse { err ->
                Log.w(TAG, "PDFBox text extraction failed, trying renderer+OCR: ${err.message}")
                ""
            }

            var previewBitmap: Bitmap? = null
            var finalText = extractedText
            var usedOcr = false

            // If PDF has little or no selectable text (scanned PDF), render pages and run ML Kit OCR
            if (extractedText.replace(Regex("\\s+"), "").length < 20) {
                val (ocrText, firstPageBmp) = runPdfRendererOcr(tempPdf)
                if (ocrText.isNotBlank()) {
                    finalText = ocrText
                    usedOcr = true
                }
                previewBitmap = firstPageBmp
            } else {
                // Capture page 1 thumbnail as optional visual context for AI structuring
                previewBitmap = renderFirstPdfPage(tempPdf)
            }

            val fileSha256 = TabularCodec.sha256Hex(tempPdf.readBytes())
            tempPdf.delete()

            val (cols, rows) = parseTabularFromText(finalText)
            Result.success(
                DocumentExtractionResult(
                    fileName = fileName,
                    fileType = "PDF",
                    rawText = finalText,
                    columns = cols,
                    rows = rows,
                    previewBitmap = previewBitmap,
                    usedOcrFallback = usedOcr,
                    fileSha256 = fileSha256
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun extractImageOcrUri(uri: Uri, fileName: String): Result<DocumentExtractionResult> {
        return try {
            val fileSha256 = context.contentResolver.openInputStream(uri)?.use {
                TabularCodec.sha256Hex(it.readBytes())
            }.orEmpty()
            val bitmap = decodeScaledBitmapFromUri(uri, maxDimension = 1600)
                ?: return Result.failure(IllegalStateException("Unable to decode selected image"))

            val ocrText = runMlKitTextRecognition(bitmap)
            val (cols, rows) = parseTabularFromText(ocrText)
            Result.success(
                DocumentExtractionResult(
                    fileName = fileName,
                    fileType = "OCR",
                    rawText = ocrText,
                    columns = cols,
                    rows = rows,
                    previewBitmap = bitmap,
                    usedOcrFallback = true,
                    fileSha256 = fileSha256
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun runPdfRendererOcr(pdfFile: File): Pair<String, Bitmap?> {
        var firstBitmap: Bitmap? = null
        val sb = StringBuilder()
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val maxPages = renderer.pageCount.coerceAtMost(6)
            for (i in 0 until maxPages) {
                renderer.openPage(i).use { page ->
                    val scale = (1400f / page.width.coerceAtLeast(1)).coerceIn(1f, 2.5f)
                    val w = (page.width * scale).toInt().coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = createBitmap(w, h)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    if (i == 0) firstBitmap = bmp
                    val pageText = runCatching { runMlKitTextRecognition(bmp) }.getOrDefault("")
                    if (pageText.isNotBlank()) {
                        sb.append("--- Page ${i + 1} ---\n").append(pageText).append('\n')
                    }
                    if (i > 0) bmp.recycle()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "PdfRenderer OCR fallback unavailable/error: ${t.message}")
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
        return sb.toString().trim() to firstBitmap
    }

    private fun renderFirstPdfPage(pdfFile: File): Bitmap? {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        return try {
            pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            if (renderer.pageCount == 0) return null
            renderer.openPage(0).use { page ->
                val scale = (1100f / page.width.coerceAtLeast(1)).coerceIn(0.8f, 2f)
                val w = (page.width * scale).toInt().coerceAtLeast(1)
                val h = (page.height * scale).toInt().coerceAtLeast(1)
                val bmp = createBitmap(w, h)
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    private suspend fun runMlKitTextRecognition(bitmap: Bitmap): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = recognizer.process(image).awaitTask()
        if (visionText.textBlocks.isEmpty()) return visionText.text.orEmpty()

        // Sort text lines top-to-bottom then left-to-right to reconstruct table rows cleanly
        val linesWithBoxes = visionText.textBlocks
            .flatMap { it.lines }
            .mapNotNull { line ->
                val box = line.boundingBox
                val text = line.text.trim()
                if (text.isBlank()) null else Triple(box?.top ?: 0, box?.left ?: 0, text)
            }
            .sortedWith(compareBy({ it.first / 24 }, { it.second }))

        val groupedLines = mutableListOf<String>()
        var currentBandTop = Int.MIN_VALUE
        val rowFragments = mutableListOf<Pair<Int, String>>()

        fun flushRow() {
            if (rowFragments.isNotEmpty()) {
                val joined = rowFragments.sortedBy { it.first }.joinToString("  ") { it.second }
                groupedLines.add(joined)
                rowFragments.clear()
            }
        }

        for ((top, left, text) in linesWithBoxes) {
            if (currentBandTop == Int.MIN_VALUE || kotlin.math.abs(top - currentBandTop) <= 18) {
                if (currentBandTop == Int.MIN_VALUE) currentBandTop = top
                rowFragments.add(left to text)
            } else {
                flushRow()
                currentBandTop = top
                rowFragments.add(left to text)
            }
        }
        flushRow()
        return groupedLines.joinToString("\n").ifBlank { visionText.text.orEmpty() }
    }

    private fun decodeScaledBitmapFromUri(uri: Uri, maxDimension: Int): Bitmap? {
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
        val w = (decoded.width * scale).toInt().coerceAtLeast(1)
        val h = (decoded.height * scale).toInt().coerceAtLeast(1)
        return decoded.scale(w, h).also {
            if (it != decoded) decoded.recycle()
        }
    }

    /**
     * Converts raw extracted PDF/OCR text into structured tabular columns and rows as an immediate
     * deterministic baseline (before or without AI structuring).
     */
    fun parseTabularFromText(rawText: String): Pair<List<String>, List<Map<String, String>>> {
        val lines = rawText.lines()
            .map { it.trim() }
            .filter { line ->
                line.isNotBlank() &&
                    !line.startsWith("--- Page") &&
                    !line.all { it == '-' || it == '=' || it == '_' || it == '|' }
            }
        if (lines.isEmpty()) return emptyList<String>() to emptyList()

        // 1. Check for delimited tabular format (pipe, tab, semicolon, CSV, or multi-space)
        val splitLines = lines.map { splitVisualLine(it) }
        val multiCellLines = splitLines.filter { it.size >= 2 }

        if (multiCellLines.size >= 2) {
            // Pick header line as the first multi-cell line that looks non-numeric
            val headerIdx = splitLines.indexOfFirst { cells ->
                cells.size >= 2 && cells.none { c -> Formatters.parseAmount(c) != null && !Formatters.isValidPhone(c) }
            }.takeIf { it >= 0 } ?: splitLines.indexOfFirst { it.size >= 2 }

            val rawHeader = splitLines[headerIdx]
            val looksLikeDataFirstRow = rawHeader.any { Formatters.isValidPhone(it) || Formatters.parseAmount(it) != null }
            val startDataIdx = if (looksLikeDataFirstRow) 0 else headerIdx + 1

            val maxCols = splitLines.drop(startDataIdx).maxOfOrNull { it.size }?.coerceAtLeast(rawHeader.size) ?: rawHeader.size
            val headers = if (looksLikeDataFirstRow) {
                (0 until maxCols).map { idx -> "Column_${idx + 1}" }
            } else {
                (0 until maxCols).map { idx ->
                    rawHeader.getOrNull(idx)?.trim()?.ifBlank { "Column_${idx + 1}" } ?: "Column_${idx + 1}"
                }
            }

            val rows = splitLines.drop(startDataIdx)
                .filter { it.size >= 2 || it.firstOrNull()?.isNotBlank() == true }
                .map { cells ->
                    linkedMapOf<String, String>().apply {
                        for (c in headers.indices) {
                            put(headers[c], cells.getOrNull(c)?.trim().orEmpty())
                        }
                    }
                }
            if (rows.isNotEmpty()) return headers to rows
        }

        // 2. Fallback: extract phone / amount / currency / reference / name tokens per line
        val heuristicHeaders = listOf("customer_name", "phone", "amount", "currency_code", "reference_number", "date", "notes")
        val heuristicRows = mutableListOf<Map<String, String>>()
        val phoneRegex = Regex("""(\+?\d[\d\-\s]{6,15}\d)""")
        val dateRegex = Regex("""(\d{4}[-/]\d{1,2}[-/]\d{1,2}|\d{1,2}[-/]\d{1,2}[-/]\d{2,4})""")
        val refRegex = Regex("""\b(?:INV|REF|NO|ID|#)[-_#:]?\s*([A-Z0-9-]{3,})\b""", RegexOption.IGNORE_CASE)
        val currencyRegex = Regex("""\b(SAR|YER|USD|AED|EGP|EUR|KWD|OMR|QAR)\b|ر\.س|ر\.ي|ريال|دولار""", RegexOption.IGNORE_CASE)
        val numRegex = Regex("""(-?\d[\d,.\u0660-\u0669]*(\.\d+)?)""")

        for (line in lines) {
            val normalizedLine = Formatters.normalizeArabicDigits(line)
            val phoneMatch = phoneRegex.find(normalizedLine)?.value.orEmpty()
            var remainder = if (phoneMatch.isNotBlank()) normalizedLine.replace(phoneMatch, " ") else normalizedLine
            val dateMatch = dateRegex.find(remainder)?.value.orEmpty()
            if (dateMatch.isNotBlank()) remainder = remainder.replace(dateMatch, " ")

            val refMatchFull = refRegex.find(remainder)
            val refNumber = refMatchFull?.groupValues?.getOrNull(1).orEmpty()
            if (refMatchFull != null) {
                remainder = remainder.replace(refMatchFull.value, " ")
            }

            val currToken = currencyRegex.find(remainder)?.value.orEmpty()
            val currencyCode = when {
                currToken.contains("ر.س") || currToken.contains("ريال") -> "SAR"
                currToken.contains("ر.ي") -> "YER"
                currToken.contains("دولار") -> "USD"
                currToken.isNotBlank() -> currToken.uppercase()
                else -> ""
            }
            if (currToken.isNotBlank()) {
                remainder = remainder.replace(currToken, " ")
            }

            val numbers = numRegex.findAll(remainder).mapNotNull { m ->
                val raw = m.value
                Formatters.parseAmount(raw)?.let { raw to it }
            }.toList()
            val amountStr = numbers.lastOrNull()?.first.orEmpty()
            if (amountStr.isNotBlank()) {
                remainder = remainder.replace(amountStr, " ")
            }
            val cleanedName = remainder
                .replace(Regex("""[|,;:\t]+"""), " ")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()

            if (cleanedName.isNotBlank() && (phoneMatch.isNotBlank() || amountStr.isNotBlank())) {
                heuristicRows.add(
                    linkedMapOf(
                        "customer_name" to cleanedName,
                        "phone" to Formatters.normalizePhone(phoneMatch),
                        "amount" to amountStr,
                        "currency_code" to currencyCode,
                        "reference_number" to refNumber,
                        "date" to dateMatch,
                        "notes" to line
                    )
                )
            }
        }
        return if (heuristicRows.isNotEmpty()) {
            heuristicHeaders to heuristicRows
        } else {
            listOf("raw_line") to lines.map { linkedMapOf("raw_line" to it) }
        }
    }

    private fun splitVisualLine(line: String): List<String> {
        return when {
            line.contains('|') -> line.split('|').map { it.trim() }.filter { it.isNotBlank() }
            line.contains('\t') -> line.split('\t').map { it.trim() }
            line.contains(';') -> line.split(';').map { it.trim() }
            line.contains(',') && line.count { it == ',' } >= 2 -> line.split(',').map { it.trim() }
            else -> line.split(Regex("""\s{2,}""")).map { it.trim() }.filter { it.isNotBlank() }
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWithException(err)
        }
    }

    companion object {
        private const val TAG = "DocumentImportExtractor"
    }
}
