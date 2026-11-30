package com.example.importexport

import android.net.Uri
import com.example.backup.BackupManager
import com.example.database.AppDatabase
import com.example.models.BatchDeletionResult
import com.example.models.BatchProtectionReport
import com.example.models.BatchProtectionResolution
import com.example.models.DuplicateAction
import com.example.models.ImportHistoryEntity
import com.example.models.ImportMode
import com.example.models.ImportPreviewResult
import com.example.models.ImportReport
import com.example.ocr.OcrExtractedInvoice
import com.example.ocr.OcrStructuredResult
import com.example.ocr.PaperInvoiceOcrModule
import com.example.repositories.LedgerRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Unified Room-backed data import service that handles SQLite databases, CSV, Excel (XLSX/XLS),
 * JSON, PDF documents, and ML Kit OCR extracted records, enforcing DatabaseSchemaValidator,
 * mandatory verified backups, and ImportBatchProtectionEngine checks before merging into AppDatabase.
 */
class DataImportService(
    private val db: AppDatabase,
    private val repository: LedgerRepository,
    val sqliteImporter: SqliteImporter,
    val tabularCodec: TabularCodec,
    val documentExtractor: DocumentImportExtractor,
    val ocrModule: PaperInvoiceOcrModule,
    val schemaValidator: DatabaseSchemaValidator,
    val importEngine: ImportEngine,
    val backupManager: BackupManager? = null,
    val protectionEngine: ImportBatchProtectionEngine = ImportBatchProtectionEngine(db, repository)
) {

    suspend fun inspectAndBuildSqlitePreview(uri: Uri, fileName: String): Result<Pair<SqliteInspection, ImportPreviewResult>> {
        val inspRes = withContext(Dispatchers.IO) { sqliteImporter.inspectDatabaseUri(uri, fileName) }
        val insp = inspRes.getOrElse { return Result.failure(it) }
        return buildSqliteTablePreview(insp, insp.recommendedPrimaryTable).map { insp to it }
    }

    suspend fun buildSqliteTablePreview(insp: SqliteInspection, tableName: String): Result<ImportPreviewResult> {
        val readRes = withContext(Dispatchers.IO) { sqliteImporter.readTable(insp.tempFile, tableName) }
        val (cols, rows) = readRes.getOrElse { return Result.failure(it) }
        val mapping = importEngine.autoMapColumns(cols)
        val preview = importEngine.buildPreview(
            fileName = insp.fileName,
            fileType = "SQLITE",
            availableTables = insp.tables,
            selectedTable = tableName,
            columns = cols,
            rawRows = rows,
            columnMapping = mapping,
            sourceFileSha256 = insp.fileSha256
        )
        return Result.success(preview)
    }

    suspend fun buildSqliteRelationalPreview(insp: SqliteInspection): Result<ImportPreviewResult> {
        val relRes = withContext(Dispatchers.IO) { sqliteImporter.buildRelationalCombinedRows(insp) }
        val (cols, rows) = relRes.getOrElse { return Result.failure(it) }
        val mapping = importEngine.autoMapColumns(cols)
        return Result.success(
            importEngine.buildPreview(
                fileName = insp.fileName,
                fileType = "SQLITE",
                availableTables = insp.tables,
                selectedTable = "RELATIONAL_ALL",
                columns = cols,
                rawRows = rows,
                columnMapping = mapping,
                sourceFileSha256 = insp.fileSha256
            )
        )
    }

    suspend fun inspectTabularUri(uri: Uri, fileName: String, section: String? = null): Result<Pair<TabularParseResult, ImportPreviewResult>> {
        val parsed = withContext(Dispatchers.IO) { tabularCodec.parseUri(uri, fileName, section) }
            .getOrElse { return Result.failure(it) }
        val mapping = importEngine.autoMapColumns(parsed.columns)
        val preview = importEngine.buildPreview(
            fileName = parsed.fileName,
            fileType = parsed.fileType,
            availableTables = parsed.availableSections,
            selectedTable = parsed.selectedSection,
            columns = parsed.columns,
            rawRows = parsed.rows,
            columnMapping = mapping,
            rawExtractedText = parsed.rawText,
            sourceFileSha256 = parsed.fileSha256
        )
        return Result.success(parsed to preview)
    }

    suspend fun inspectPdfUri(uri: Uri, fileName: String): Result<Pair<DocumentExtractionResult, ImportPreviewResult>> {
        val doc = withContext(Dispatchers.IO) { documentExtractor.extractPdfUri(uri, fileName) }
            .getOrElse { return Result.failure(it) }
        val mapping = importEngine.autoMapColumns(doc.columns)
        val preview = importEngine.buildPreview(
            fileName = doc.fileName,
            fileType = "PDF",
            availableTables = emptyList(),
            selectedTable = if (doc.usedOcrFallback) "PDF_OCR" else "PDF_TEXT",
            columns = doc.columns,
            rawRows = doc.rows,
            columnMapping = mapping,
            rawExtractedText = doc.rawText,
            sourceFileSha256 = doc.fileSha256
        )
        return Result.success(doc to preview)
    }

    suspend fun processOcrUriToPreview(uri: Uri, fileName: String): Result<Pair<OcrStructuredResult, ImportPreviewResult>> {
        val ocrRes = ocrModule.processImageUri(uri, fileName).getOrElse { return Result.failure(it) }
        val preview = buildPreviewFromOcr(ocrRes)
        return Result.success(ocrRes to preview)
    }

    suspend fun buildPreviewFromOcr(ocr: OcrStructuredResult): ImportPreviewResult {
        val mapping = importEngine.autoMapColumns(ocr.columns)
        return importEngine.buildPreview(
            fileName = ocr.sourceName,
            fileType = "OCR",
            availableTables = emptyList(),
            selectedTable = ocr.documentKind.name,
            columns = ocr.columns,
            rawRows = ocr.ledgerRows,
            columnMapping = mapping,
            rawExtractedText = ocr.rawText
        )
    }

    suspend fun analyzeBatchProtection(batchId: String, operationType: String = "DELETE"): BatchProtectionReport =
        withContext(Dispatchers.IO) {
            protectionEngine.analyzeBatchProtection(batchId, operationType)
        }

    suspend fun deleteImportBatchSafely(
        batchId: String,
        userConfirmed: Boolean,
        resolution: BatchProtectionResolution = BatchProtectionResolution.KEEP_PROTECTED_REPLACE_REST
    ): BatchDeletionResult {
        val bm = backupManager
            ?: return BatchDeletionResult(
                batchId = batchId,
                success = false,
                message = "BackupManager is required before batch deletion."
            )
        return protectionEngine.deleteBatchSafely(
            batchId = batchId,
            backupManager = bm,
            userConfirmed = userConfirmed,
            resolution = resolution,
            postMergeValidator = { schemaValidator.verifyPostMergeRoomIntegrity() }
        )
    }

    suspend fun validateBeforeMerge(
        preview: ImportPreviewResult,
        sqliteInspection: SqliteInspection? = null,
        allowUneditedPdfReview: Boolean = true
    ): SchemaValidationReport = withContext(Dispatchers.IO) {
        schemaValidator.validateBeforeMerge(preview, sqliteInspection, allowUneditedPdfReview)
    }

    /**
     * Validates schema integrity & data safety first, then merges atomically into Room AppDatabase
     * and verifies post-merge database integrity.
     */
    suspend fun validateAndMergeWithRoom(
        preview: ImportPreviewResult,
        defaultCurrencyCode: String,
        defaultDuplicateAction: DuplicateAction? = null,
        sqliteInspection: SqliteInspection? = null,
        importMode: ImportMode = ImportMode.ADD_NEW,
        targetReplaceBatchId: String? = null,
        conflictResolution: BatchProtectionResolution = BatchProtectionResolution.KEEP_PROTECTED_REPLACE_REST,
        allowUneditedPdfReview: Boolean = true,
        userConfirmedBatchAction: Boolean = true
    ): Pair<SchemaValidationReport, ImportReport> {
        val validation = validateBeforeMerge(preview, sqliteInspection, allowUneditedPdfReview)
        if (!validation.isSafeToMerge) {
            db.systemDao().insertImportHistory(
                ImportHistoryEntity(
                    fileName = preview.fileName,
                    fileType = preview.fileType,
                    totalRows = preview.parsedRows.size,
                    errorCount = validation.blockingReasons.size,
                    errorDetails = validation.blockingReasons.joinToString("\n"),
                    status = "BLOCKED_VALIDATION"
                )
            )
            return validation to ImportReport(
                fileName = preview.fileName,
                fileType = preview.fileType,
                totalRows = preview.parsedRows.size,
                importedCustomers = 0,
                updatedCustomers = 0,
                importedTransactions = 0,
                skippedDuplicates = 0,
                invalidRows = preview.invalidCount,
                errors = validation.blockingReasons,
                success = false
            )
        }

        val report = importEngine.executeImport(
            preview = preview,
            defaultCurrencyCode = defaultCurrencyCode,
            defaultDuplicateAction = defaultDuplicateAction,
            postMergeValidator = { schemaValidator.verifyPostMergeRoomIntegrity() },
            importMode = importMode,
            targetReplaceBatchId = targetReplaceBatchId,
            conflictResolution = conflictResolution,
            backupManager = backupManager,
            protectionEngine = protectionEngine,
            userConfirmedBatchAction = userConfirmedBatchAction
        )
        return validation to report
    }

    /**
     * Saves a structured OCR paper invoice directly into Room (creates customer if needed,
     * records InvoiceEntity + line items + resulting debt transaction atomically).
     */
    suspend fun saveOcrInvoiceToRoom(
        extracted: OcrExtractedInvoice,
        existingCustomerId: Long?,
        currencyCode: String
    ): Result<Long> {
        val total = if (extracted.totalAmount > 0.0) extracted.totalAmount
        else (extracted.subtotal - extracted.discount + extracted.tax).coerceAtLeast(0.0)
        if (total <= 0.0 && extracted.items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Invoice has no amount or line items to save"))
        }

        var resolvedCustomerId = existingCustomerId
        val party = extracted.partyName.trim()
            .ifBlank { extracted.merchantName.trim() }
            .ifBlank { "OCR Customer" }
        if (resolvedCustomerId == null) {
            val matches = repository.findSimilarCustomers(party, extracted.phone)
            resolvedCustomerId = matches.firstOrNull()?.id ?: repository.addCustomer(
                customer = com.example.models.CustomerEntity(
                    fullName = party,
                    phone = extracted.phone.ifBlank { "0000000" },
                    dueDateMillis = extracted.dueDateMillis,
                    notes = extracted.notes
                ),
                openingBalance = 0.0,
                currencyCode = currencyCode
            ).getOrElse { return Result.failure(it) }
        }

        val items = if (extracted.items.isNotEmpty()) {
            extracted.items.map { it.toInvoiceLineItem() }
        } else {
            listOf(
                com.example.models.InvoiceLineItem(
                    name = if (extracted.invoiceNumber.isNotBlank()) "OCR Invoice #${extracted.invoiceNumber}" else "Scanned Paper Invoice",
                    quantity = 1.0,
                    unitPrice = total
                )
            )
        }

        return repository.createInvoice(
            customerId = resolvedCustomerId,
            customerName = party,
            items = items,
            discount = extracted.discount,
            tax = extracted.tax,
            paidAmount = extracted.paidAmount.coerceAtMost(total),
            currencyCode = currencyCode,
            dueDateMillis = extracted.dueDateMillis,
            notes = buildString {
                if (extracted.invoiceNumber.isNotBlank()) append("Ref #${extracted.invoiceNumber}. ")
                append(extracted.notes)
            }.trim(),
            dateMillis = extracted.dateMillis ?: System.currentTimeMillis()
        )
    }
}
