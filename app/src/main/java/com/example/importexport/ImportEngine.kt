package com.example.importexport

import androidx.room.withTransaction
import com.example.ai.AiRowCorrection
import com.example.backup.BackupManager
import com.example.database.AppDatabase
import com.example.models.AuditLogEntity
import com.example.models.BatchProtectionReport
import com.example.models.BatchProtectionResolution
import com.example.models.CustomerEntity
import com.example.models.DuplicateAction
import com.example.models.ImportBatchAuditEntity
import com.example.models.ImportBatchEntity
import com.example.models.ImportHistoryEntity
import com.example.models.ImportMode
import com.example.models.ImportPreviewResult
import com.example.models.ImportReport
import com.example.models.ParsedImportRow
import com.example.models.PaymentMethod
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.repositories.LedgerRepository
import com.example.utils.Formatters

object ImportFieldKeys {
    const val EXTERNAL_CUSTOMER_ID = "externalCustomerId"
    const val CUSTOMER_NAME = "customerName"
    const val PHONE = "phone"
    const val OPENING_BALANCE = "openingBalance"
    const val TOTAL_DEBT = "totalDebt"
    const val TOTAL_PAYMENTS = "totalPayments"
    const val AMOUNT = "amount"
    const val CURRENCY_CODE = "currencyCode"
    const val TRANSACTION_TYPE = "transactionType"
    const val DATE = "date"
    const val DUE_DATE = "dueDate"
    const val DESCRIPTION = "description"
    const val REFERENCE_NUMBER = "referenceNumber"
    const val NOTES = "notes"

    val allTargetFields = listOf(
        EXTERNAL_CUSTOMER_ID,
        CUSTOMER_NAME,
        PHONE,
        OPENING_BALANCE,
        TOTAL_DEBT,
        TOTAL_PAYMENTS,
        AMOUNT,
        CURRENCY_CODE,
        TRANSACTION_TYPE,
        DATE,
        DUE_DATE,
        DESCRIPTION,
        REFERENCE_NUMBER,
        NOTES
    )
}

class ImportEngine(
    private val db: AppDatabase,
    private val repository: LedgerRepository
) {
    fun autoMapColumns(columns: List<String>): Map<String, String> {
        val mapping = mutableMapOf<String, String>()
        val lowerCols = columns.associateBy { it.trim().lowercase() }

        fun pick(target: String, candidates: List<String>) {
            for (cand in candidates) {
                val exact = lowerCols[cand]
                if (exact != null && !mapping.containsValue(exact)) {
                    mapping[target] = exact
                    return
                }
            }
            for (cand in candidates) {
                val sub = lowerCols.entries.firstOrNull { (k, v) ->
                    k.contains(cand) && !mapping.containsValue(v)
                }
                if (sub != null) {
                    mapping[target] = sub.value
                    return
                }
            }
        }

        pick(ImportFieldKeys.CUSTOMER_NAME, listOf("customer_name", "__resolved_name", "fullname", "full_name", "client_name", "name", "customer", "client", "اسم العميل", "الاسم", "العميل", "اسم"))
        pick(ImportFieldKeys.PHONE, listOf("phone", "__resolved_phone", "mobile", "tel", "phone_number", "رقم الهاتف", "الهاتف", "الجوال", "موبايل", "هاتف"))
        pick(ImportFieldKeys.EXTERNAL_CUSTOMER_ID, listOf("customer_id", "client_id", "cust_id", "external_id", "account_number", "account_no", "رقم العميل", "رقم_العميل", "id"))
        pick(ImportFieldKeys.OPENING_BALANCE, listOf("opening_balance", "opening", "balance", "current_balance", "الرصيد الافتتاحي", "الرصيد", "رصيد"))
        pick(ImportFieldKeys.TOTAL_DEBT, listOf("total_debt", "total_debts", "debts", "debit", "إجمالي الديون", "الديون", "مدين", "عليه"))
        pick(ImportFieldKeys.TOTAL_PAYMENTS, listOf("total_payments", "payments", "paid", "credit", "إجمالي المدفوعات", "المدفوعات", "المدفوع", "دائن", "له"))
        pick(ImportFieldKeys.AMOUNT, listOf("amount", "value", "sum", "debt_amount", "paid_amount", "المبلغ", "القيمة"))
        pick(ImportFieldKeys.CURRENCY_CODE, listOf("currency_code", "currency", "curr", "العملة", "عملة"))
        pick(ImportFieldKeys.TRANSACTION_TYPE, listOf("transaction_type", "tx_type", "type", "kind", "نوع المعاملة", "النوع", "نوع"))
        pick(ImportFieldKeys.DUE_DATE, listOf("due_date", "due_at", "payment_due", "تاريخ الاستحقاق", "الاستحقاق"))
        pick(ImportFieldKeys.DATE, listOf("date", "tx_date", "created_at", "transaction_date", "التاريخ", "تاريخ"))
        pick(ImportFieldKeys.DESCRIPTION, listOf("description", "desc", "details", "statement", "البيان", "الوصف", "التفاصيل"))
        pick(ImportFieldKeys.REFERENCE_NUMBER, listOf("reference", "ref", "reference_number", "ref_no", "receipt_no", "المرجع", "الرقم المرجعي"))
        pick(ImportFieldKeys.NOTES, listOf("notes", "note", "remarks", "ملاحظات", "ملاحظة"))

        return mapping
    }

    companion object {
        fun buildSourceKey(fileType: String, fileName: String): String {
            val cleanName = fileName.trim().lowercase()
            if (cleanName.isBlank()) return ""
            val cleanType = fileType.trim().uppercase().ifBlank { "FILE" }
            return "$cleanType:$cleanName"
        }

        fun normalizeImportCurrency(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val upper = trimmed.uppercase()
            return when {
                upper in setOf("SAR", "YER", "USD", "AED", "EGP", "EUR", "KWD", "OMR", "QAR", "BHD", "JOD", "GBP") -> upper
                trimmed.contains("ر.س") || trimmed.contains("سعودي") || trimmed == "ريال" -> "SAR"
                trimmed.contains("ر.ي") || trimmed.contains("يمني") -> "YER"
                trimmed.contains("دولار") || trimmed == "$" -> "USD"
                trimmed.contains("درهم") || trimmed.contains("د.إ") -> "AED"
                trimmed.contains("جنيه") || trimmed.contains("ج.م") -> "EGP"
                Regex("""^[A-Z]{3}$""").matches(upper) -> upper
                else -> upper.take(6)
            }
        }

        fun looksLikeReferenceIdNotAmount(raw: String): Boolean {
            val t = Formatters.normalizeArabicDigits(raw).trim()
            if (t.isBlank()) return false
            if (t.startsWith("#")) return true
            if (Regex("""^(INV|REF|TX|DOC|NO|ID)[-_#:\s]+\d+""", RegexOption.IGNORE_CASE).containsMatchIn(t)) {
                return true
            }
            return false
        }
    }

    private data class EffectiveImportComparisonState(
        val customers: List<CustomerEntity>,
        val transactions: List<TransactionEntity>
    )

    private suspend fun loadEffectiveComparisonState(
        targetReplaceBatchId: String? = null
    ): EffectiveImportComparisonState {
        val allCustomers = db.customerDao().getAllCustomersOnce()
        val allTransactions = db.accountingDao().getAllTransactionsOnce()
        if (targetReplaceBatchId.isNullOrBlank()) {
            return EffectiveImportComparisonState(allCustomers, allTransactions)
        }
        val nonTargetTransactions = allTransactions.filter { it.importBatchId != targetReplaceBatchId }
        val survivingCustomerIds = nonTargetTransactions.mapTo(mutableSetOf()) { it.customerId }
        db.operationsDao().getAllInvoicesOnce().mapNotNullTo(survivingCustomerIds) { it.customerId }
        db.operationsDao().getAllVouchersOnce().mapNotNullTo(survivingCustomerIds) { it.customerId }
        db.operationsDao().getAllTransfersOnce().mapNotNullTo(survivingCustomerIds) { it.linkedCustomerId }

        val effectiveCustomers = allCustomers.filter { c ->
            c.importBatchId != targetReplaceBatchId || c.isManuallyModified || c.id in survivingCustomerIds
        }
        return EffectiveImportComparisonState(
            customers = effectiveCustomers,
            transactions = nonTargetTransactions
        )
    }

    suspend fun buildPreview(
        fileName: String,
        fileType: String,
        availableTables: List<String>,
        selectedTable: String,
        columns: List<String>,
        rawRows: List<Map<String, String>>,
        columnMapping: Map<String, String>,
        rawExtractedText: String = "",
        sourceFileSha256: String = "",
        targetReplaceBatchId: String? = null
    ): ImportPreviewResult {
        val comp = loadEffectiveComparisonState(targetReplaceBatchId)
        val existingCustomers = comp.customers
        val existingTransactions = comp.transactions
        val needsManualReview = fileType.equals("PDF", ignoreCase = true) ||
            fileType.equals("OCR", ignoreCase = true)

        val seenInBatchRefs = mutableSetOf<String>()
        val seenInBatchTxKeys = mutableSetOf<String>()

        val parsed = rawRows.mapIndexed { idx, row ->
            fun col(fieldKey: String): String {
                val colName = columnMapping[fieldKey] ?: return ""
                return row[colName]?.trim().orEmpty()
            }

            val extId = col(ImportFieldKeys.EXTERNAL_CUSTOMER_ID)
            val name = col(ImportFieldKeys.CUSTOMER_NAME)
                .ifBlank { row["__resolved_name"]?.trim().orEmpty() }
            val rawPhone = col(ImportFieldKeys.PHONE)
                .ifBlank { row["__resolved_phone"]?.trim().orEmpty() }
            val cleanPhone = Formatters.normalizePhone(rawPhone)

            val openingStr = col(ImportFieldKeys.OPENING_BALANCE)
            val debtStr = col(ImportFieldKeys.TOTAL_DEBT)
            val payStr = col(ImportFieldKeys.TOTAL_PAYMENTS)
            val amountStr = col(ImportFieldKeys.AMOUNT)
            val currRaw = col(ImportFieldKeys.CURRENCY_CODE)
            val txTypeRaw = col(ImportFieldKeys.TRANSACTION_TYPE)
            val dateStr = col(ImportFieldKeys.DATE)
            val dueDateStr = col(ImportFieldKeys.DUE_DATE)
            val desc = col(ImportFieldKeys.DESCRIPTION)
            val ref = col(ImportFieldKeys.REFERENCE_NUMBER)
            val notes = col(ImportFieldKeys.NOTES)

            val errors = mutableListOf<String>()
            if (name.isBlank()) errors.add("Missing customer name")

            fun parseNum(s: String, label: String): Double {
                if (s.isBlank()) return 0.0
                if (looksLikeReferenceIdNotAmount(s)) {
                    errors.add("Reference ID '$s' cannot be imported as $label")
                    return 0.0
                }
                return Formatters.parseAmount(s) ?: run {
                    errors.add("Invalid $label: '$s'")
                    0.0
                }
            }

            val openingVal = parseNum(openingStr, "opening balance")
            val totalDebtVal = parseNum(debtStr, "total debt")
            val totalPayVal = parseNum(payStr, "total payments")
            val amountVal = parseNum(amountStr, "amount")
            val normalizedCurr = normalizeImportCurrency(currRaw)

            val parsedDate = if (dateStr.isBlank()) null else {
                Formatters.parseFlexibleDate(dateStr) ?: run {
                    errors.add("Invalid date: '$dateStr'")
                    null
                }
            }
            val parsedDueDate = if (dueDateStr.isBlank()) null else {
                Formatters.parseFlexibleDate(dueDateStr) ?: run {
                    errors.add("Invalid due date: '$dueDateStr'")
                    null
                }
            }

            val refLower = ref.trim().lowercase()
            val txBatchKey = if (amountVal > 0.0 && parsedDate != null && name.isNotBlank()) {
                "${name.trim().lowercase()}|${cleanPhone}|${"%.2f".format(amountVal)}|${parsedDate / 86_400_000L}"
            } else ""
            val inBatchDupReason = when {
                refLower.isNotBlank() && !seenInBatchRefs.add(refLower) ->
                    "Duplicate reference inside same file (#$ref)"
                txBatchKey.isNotBlank() && !seenInBatchTxKeys.add(txBatchKey) ->
                    "Duplicate transaction inside same file (${name.trim()})"
                else -> ""
            }

            evaluateDuplicateAndBuildRow(
                rowIndex = idx + 1,
                externalCustomerId = extId,
                customerName = name,
                phone = cleanPhone.ifBlank { rawPhone },
                openingBalance = openingVal,
                totalDebt = totalDebtVal,
                totalPayments = totalPayVal,
                amount = amountVal,
                transactionType = txTypeRaw,
                dateMillis = parsedDate,
                dueDateMillis = parsedDueDate,
                description = desc,
                referenceNumber = ref,
                notes = notes,
                errors = errors,
                existingCustomers = existingCustomers,
                existingTransactions = existingTransactions,
                currencyCode = normalizedCurr,
                requiresManualReview = needsManualReview,
                inBatchDupReason = inBatchDupReason
            )
        }

        return ImportPreviewResult(
            fileName = fileName,
            fileType = fileType,
            availableTables = availableTables,
            selectedTable = selectedTable,
            columns = columns,
            rawRows = rawRows,
            columnMapping = columnMapping,
            parsedRows = parsed,
            validCount = parsed.count { it.isValid },
            invalidCount = parsed.count { !it.isValid },
            duplicateCount = parsed.count { it.duplicateReason.isNotBlank() && !it.isTransactionOnlyForExisting },
            aiCorrectedCount = 0,
            rawExtractedText = rawExtractedText,
            sourceFileSha256 = sourceFileSha256,
            manualReviewCount = parsed.count { it.requiresManualReview && !it.isManuallyEditedInPreview }
        )
    }

    fun updatePreviewRow(preview: ImportPreviewResult, editedRow: ParsedImportRow): ImportPreviewResult {
        val cleanPhone = Formatters.normalizePhone(editedRow.phone).ifBlank { editedRow.phone.trim() }
        val cleanCurr = normalizeImportCurrency(editedRow.currencyCode)
        val errors = mutableListOf<String>()
        if (editedRow.customerName.trim().isBlank()) errors.add("Missing customer name")
        if (editedRow.amount < 0.0 || editedRow.totalDebt < 0.0 || editedRow.totalPayments < 0.0) {
            errors.add("Financial amounts cannot be negative")
        }
        val finalized = editedRow.copy(
            customerName = editedRow.customerName.trim(),
            phone = cleanPhone,
            currencyCode = cleanCurr,
            isValid = errors.isEmpty(),
            validationError = errors.joinToString("; "),
            isManuallyEditedInPreview = true
        )
        val updatedRows = preview.parsedRows.map { if (it.rowIndex == finalized.rowIndex) finalized else it }
        return preview.copy(
            parsedRows = updatedRows,
            validCount = updatedRows.count { it.isValid },
            invalidCount = updatedRows.count { !it.isValid },
            duplicateCount = updatedRows.count { it.duplicateReason.isNotBlank() && !it.isTransactionOnlyForExisting },
            manualReviewCount = updatedRows.count { it.requiresManualReview && !it.isManuallyEditedInPreview }
        )
    }

    fun markAllPreviewRowsReviewed(preview: ImportPreviewResult): ImportPreviewResult {
        val updatedRows = preview.parsedRows.map { it.copy(isManuallyEditedInPreview = true) }
        return preview.copy(
            parsedRows = updatedRows,
            manualReviewCount = 0
        )
    }

    /**
     * Deterministic offline cleanup: rescues merged name+phone cells, invalid Arabic digits,
     * and common formatting glitches without overwriting valid parsed fields.
     */
    suspend fun applyLocalErrorCleanup(preview: ImportPreviewResult): ImportPreviewResult {
        val comp = loadEffectiveComparisonState()
        val existingCustomers = comp.customers
        val existingTransactions = comp.transactions
        val phonePattern = Regex("""(\+?\d[\d\-\s]{6,15}\d)""")

        val cleaned = preview.parsedRows.mapIndexed { idx, row ->
            val rawRow = preview.rawRows.getOrNull(idx).orEmpty()
            var newName = row.customerName.trim()
            var newPhone = Formatters.normalizePhone(row.phone)
            var newAmount = row.amount
            var fixed = false
            val notesApplied = mutableListOf<String>()

            val normName = Formatters.normalizeArabicDigits(newName)
            val embeddedPhone = phonePattern.find(normName)?.value
            if (embeddedPhone != null && (!Formatters.isValidPhone(newPhone))) {
                newPhone = Formatters.normalizePhone(embeddedPhone)
                newName = normName.replace(embeddedPhone, "").replace(Regex("""[|,;\-]+"""), " ").trim()
                fixed = true
                notesApplied.add("Separated merged phone from name")
            }

            if (newName.isBlank() && rawRow.isNotEmpty()) {
                val fallbackName = rawRow.values
                    .map { it.trim() }
                    .firstOrNull { v ->
                        v.isNotBlank() && Formatters.parseAmount(v) == null && !Formatters.isValidPhone(v)
                    }.orEmpty()
                if (fallbackName.isNotBlank()) {
                    newName = fallbackName
                    fixed = true
                    notesApplied.add("Recovered customer name from raw row")
                }
            }

            if (!row.isValid && row.validationError.contains("Invalid amount", ignoreCase = true) && rawRow.isNotEmpty()) {
                val mappedCol = preview.columnMapping[ImportFieldKeys.AMOUNT]
                val rawAmt = mappedCol?.let { rawRow[it] }.orEmpty()
                val recovered = Regex("""-?\d[\d.,\u0660-\u0669]*""").find(Formatters.normalizeArabicDigits(rawAmt))
                    ?.value?.let { Formatters.parseAmount(it) }
                if (recovered != null) {
                    newAmount = recovered
                    fixed = true
                    notesApplied.add("Cleaned amount characters")
                }
            }

            if (!fixed && row.isValid) {
                row
            } else {
                val errors = mutableListOf<String>()
                if (newName.isBlank()) errors.add("Missing customer name")
                if (!fixed && !row.isValid) {
                    return@mapIndexed row
                }
                evaluateDuplicateAndBuildRow(
                    rowIndex = row.rowIndex,
                    externalCustomerId = row.externalCustomerId,
                    customerName = newName,
                    phone = newPhone.ifBlank { row.phone },
                    openingBalance = row.openingBalance,
                    totalDebt = row.totalDebt,
                    totalPayments = row.totalPayments,
                    amount = newAmount,
                    transactionType = row.transactionType,
                    dateMillis = row.dateMillis,
                    dueDateMillis = row.dueDateMillis,
                    description = row.description,
                    referenceNumber = row.referenceNumber,
                    notes = row.notes,
                    errors = errors,
                    existingCustomers = existingCustomers,
                    existingTransactions = existingTransactions,
                    aiFixed = fixed,
                    aiFixNote = notesApplied.joinToString("; "),
                    currencyCode = row.currencyCode,
                    requiresManualReview = row.requiresManualReview,
                    isManuallyEditedInPreview = row.isManuallyEditedInPreview
                )
            }
        }

        return preview.copy(
            parsedRows = cleaned,
            validCount = cleaned.count { it.isValid },
            invalidCount = cleaned.count { !it.isValid },
            duplicateCount = cleaned.count { it.duplicateReason.isNotBlank() && !it.isTransactionOnlyForExisting },
            aiCorrectedCount = cleaned.count { it.aiFixed },
            manualReviewCount = cleaned.count { it.requiresManualReview && !it.isManuallyEditedInPreview }
        )
    }

    suspend fun applyAiCorrections(
        preview: ImportPreviewResult,
        corrections: List<AiRowCorrection>
    ): ImportPreviewResult {
        if (corrections.isEmpty()) return preview
        val comp = loadEffectiveComparisonState()
        val existingCustomers = comp.customers
        val existingTransactions = comp.transactions
        val byIndex = corrections.associateBy { it.rowIndex }

        val updated = preview.parsedRows.map { row ->
            val corr = byIndex[row.rowIndex] ?: return@map row
            val finalName = corr.customerName.trim().ifBlank { row.customerName }
            val finalPhone = Formatters.normalizePhone(corr.phone).ifBlank { row.phone }
            val finalOpen = corr.openingBalance ?: row.openingBalance
            val finalDebt = corr.totalDebt ?: row.totalDebt
            val finalPay = corr.totalPayments ?: row.totalPayments
            val finalAmt = corr.amount ?: row.amount
            val finalType = corr.transactionType.ifBlank { row.transactionType }
            val finalDate = corr.dateIso.takeIf { it.isNotBlank() }?.let { Formatters.parseFlexibleDate(it) } ?: row.dateMillis
            val finalDue = corr.dueDateIso.takeIf { it.isNotBlank() }?.let { Formatters.parseFlexibleDate(it) } ?: row.dueDateMillis
            val finalDesc = corr.description.ifBlank { row.description }
            val finalNotes = corr.notes.ifBlank { row.notes }

            val errors = mutableListOf<String>()
            if (finalName.isBlank()) errors.add("Missing customer name")

            evaluateDuplicateAndBuildRow(
                rowIndex = row.rowIndex,
                externalCustomerId = row.externalCustomerId,
                customerName = finalName,
                phone = finalPhone,
                openingBalance = finalOpen,
                totalDebt = finalDebt,
                totalPayments = finalPay,
                amount = finalAmt,
                transactionType = finalType,
                dateMillis = finalDate,
                dueDateMillis = finalDue,
                description = finalDesc,
                referenceNumber = row.referenceNumber,
                notes = finalNotes,
                errors = errors,
                existingCustomers = existingCustomers,
                existingTransactions = existingTransactions,
                aiFixed = true,
                aiFixNote = corr.fixNote.ifBlank { "AI repaired record" },
                currencyCode = row.currencyCode,
                requiresManualReview = row.requiresManualReview,
                isManuallyEditedInPreview = row.isManuallyEditedInPreview
            )
        }

        return preview.copy(
            parsedRows = updated,
            validCount = updated.count { it.isValid },
            invalidCount = updated.count { !it.isValid },
            duplicateCount = updated.count { it.duplicateReason.isNotBlank() && !it.isTransactionOnlyForExisting },
            aiCorrectedCount = updated.count { it.aiFixed },
            manualReviewCount = updated.count { it.requiresManualReview && !it.isManuallyEditedInPreview }
        )
    }

    private fun evaluateDuplicateAndBuildRow(
        rowIndex: Int,
        externalCustomerId: String,
        customerName: String,
        phone: String,
        openingBalance: Double,
        totalDebt: Double,
        totalPayments: Double,
        amount: Double,
        transactionType: String,
        dateMillis: Long?,
        dueDateMillis: Long?,
        description: String,
        referenceNumber: String,
        notes: String,
        errors: List<String>,
        existingCustomers: List<CustomerEntity>,
        existingTransactions: List<TransactionEntity>,
        aiFixed: Boolean = false,
        aiFixNote: String = "",
        currencyCode: String = "",
        requiresManualReview: Boolean = false,
        isManuallyEditedInPreview: Boolean = false,
        inBatchDupReason: String = ""
    ): ParsedImportRow {
        val cleanPhone = Formatters.normalizePhone(phone)
        val dupCustomer = existingCustomers.firstOrNull { existing ->
            val phoneHit = cleanPhone.isNotBlank() && Formatters.normalizePhone(existing.phone) == cleanPhone
            val nameHit = customerName.isNotBlank() && existing.fullName.trim().equals(customerName.trim(), ignoreCase = true)
            phoneHit || nameHit
        }

        val dupRef = referenceNumber.isNotBlank() && existingTransactions.any {
            it.referenceNumber.equals(referenceNumber, ignoreCase = true)
        }
        val dupTx = dupCustomer != null && amount > 0.0 && dateMillis != null &&
            existingTransactions.any {
                it.customerId == dupCustomer.id &&
                    kotlin.math.abs(it.amount - amount) < 0.01 &&
                    kotlin.math.abs(it.dateMillis - dateMillis) < 86_400_000L
            }

        val isTxOnlyForExisting = dupCustomer != null && amount > 0.0 && !dupRef && !dupTx && inBatchDupReason.isBlank()

        val dupReason = when {
            inBatchDupReason.isNotBlank() -> inBatchDupReason
            dupRef -> "Duplicate reference #$referenceNumber"
            dupTx -> "Similar amount & date transaction (${dupCustomer?.fullName})"
            isTxOnlyForExisting -> "Append transaction to existing customer (${dupCustomer?.fullName})"
            dupCustomer != null -> "Existing customer (${dupCustomer.fullName})"
            else -> ""
        }

        val defaultAction = when {
            inBatchDupReason.isNotBlank() -> DuplicateAction.SKIP
            isTxOnlyForExisting -> DuplicateAction.UPDATE_EXISTING
            dupReason.isNotBlank() -> DuplicateAction.SKIP
            else -> DuplicateAction.IMPORT_NEW
        }

        return ParsedImportRow(
            rowIndex = rowIndex,
            externalCustomerId = externalCustomerId,
            customerName = customerName,
            phone = cleanPhone.ifBlank { phone },
            openingBalance = openingBalance,
            totalDebt = totalDebt,
            totalPayments = totalPayments,
            amount = amount,
            transactionType = transactionType,
            dateMillis = dateMillis,
            dueDateMillis = dueDateMillis,
            description = description,
            referenceNumber = referenceNumber,
            notes = notes,
            isValid = errors.isEmpty(),
            validationError = errors.joinToString("; "),
            duplicateOfCustomerId = dupCustomer?.id,
            duplicateReason = dupReason,
            isTransactionOnlyForExisting = isTxOnlyForExisting,
            aiFixed = aiFixed,
            aiFixNote = aiFixNote,
            chosenAction = defaultAction,
            currencyCode = currencyCode,
            requiresManualReview = requiresManualReview,
            isManuallyEditedInPreview = isManuallyEditedInPreview
        )
    }

    suspend fun analyzeTargetBatchForReplace(targetBatchId: String): BatchProtectionReport {
        val engine = ImportBatchProtectionEngine(db, repository)
        return engine.analyzeBatchProtection(targetBatchId, operationType = "REPLACE")
    }

    suspend fun executeImport(
        preview: ImportPreviewResult,
        defaultCurrencyCode: String,
        defaultDuplicateAction: DuplicateAction? = null,
        postMergeValidator: (() -> Unit)? = null,
        importMode: ImportMode = ImportMode.ADD_NEW,
        targetReplaceBatchId: String? = null,
        conflictResolution: BatchProtectionResolution = BatchProtectionResolution.KEEP_PROTECTED_REPLACE_REST,
        backupManager: BackupManager? = null,
        protectionEngine: ImportBatchProtectionEngine? = null,
        userConfirmedBatchAction: Boolean = true
    ): ImportReport {
        val newBatchId = "BATCH-${System.currentTimeMillis()}-${(1000..9999).random()}"
        val operationType = if (importMode == ImportMode.REPLACE_BATCH) "REPLACE" else "ADD"
        val manualReviewRows = preview.parsedRows.count { it.requiresManualReview }
        var importedCustomers = 0
        var updatedCustomers = 0
        var importedTransactions = 0
        var skippedDuplicates = 0
        var replacedCount = 0
        var deletedCount = 0
        var preservedCount = 0
        var protectedConflictsCount = 0
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (importMode == ImportMode.REPLACE_BATCH && targetReplaceBatchId.isNullOrBlank()) {
            val msg = "Replace mode requires selecting a target previous import batch."
            return ImportReport(
                fileName = preview.fileName,
                fileType = preview.fileType,
                totalRows = preview.parsedRows.size,
                importedCustomers = 0,
                updatedCustomers = 0,
                importedTransactions = 0,
                skippedDuplicates = 0,
                invalidRows = preview.parsedRows.size,
                errors = listOf(msg),
                success = false,
                batchId = newBatchId,
                operationType = operationType
            )
        }

        if (importMode == ImportMode.REPLACE_BATCH &&
            (!userConfirmedBatchAction || conflictResolution == BatchProtectionResolution.CANCEL)
        ) {
            val msg = "Batch replacement cancelled or awaiting user confirmation."
            return ImportReport(
                fileName = preview.fileName,
                fileType = preview.fileType,
                totalRows = preview.parsedRows.size,
                importedCustomers = 0,
                updatedCustomers = 0,
                importedTransactions = 0,
                skippedDuplicates = 0,
                invalidRows = 0,
                errors = listOf(msg),
                success = false,
                batchId = newBatchId,
                operationType = operationType,
                replacedBatchId = targetReplaceBatchId.orEmpty()
            )
        }

        // Mandatory pre-operation verified backup whenever BackupManager is supplied
        var backupRef = ""
        if (backupManager != null) {
            val backupRes = backupManager.createAndVerifyPreOperationBackup("imp_${operationType.lowercase()}")
            if (backupRes.isFailure) {
                val errMsg = "Aborted import: mandatory pre-operation backup failed verification (${backupRes.exceptionOrNull()?.message})."
                db.systemDao().insertImportBatchAudit(
                    ImportBatchAuditEntity(
                        batchId = newBatchId,
                        sourceFileName = preview.fileName,
                        operationType = operationType,
                        failedCount = preview.parsedRows.size,
                        errorDetails = errMsg,
                        userConfirmed = userConfirmedBatchAction,
                        backupReference = "",
                        details = "Aborted before DB write because backup verification failed"
                    )
                )
                return ImportReport(
                    fileName = preview.fileName,
                    fileType = preview.fileType,
                    totalRows = preview.parsedRows.size,
                    importedCustomers = 0,
                    updatedCustomers = 0,
                    importedTransactions = 0,
                    skippedDuplicates = 0,
                    invalidRows = preview.parsedRows.size,
                    errors = listOf(errMsg),
                    success = false,
                    batchId = newBatchId,
                    operationType = operationType,
                    replacedBatchId = targetReplaceBatchId.orEmpty()
                )
            }
            backupRef = backupRes.getOrThrow().fileName
        }

        try {
            db.withTransaction {
                val customerDao = db.customerDao()
                val accountingDao = db.accountingDao()
                val sourceKey = buildSourceKey(preview.fileType, preview.fileName)

                // Explicit Mode 2: Delete/replace ONLY the selected prior batch safely inside same transaction
                if (importMode == ImportMode.REPLACE_BATCH &&
                    !targetReplaceBatchId.isNullOrBlank() &&
                    preview.parsedRows.any { it.isValid }
                ) {
                    val protector = protectionEngine ?: ImportBatchProtectionEngine(db, repository)
                    val cleanup = protector.executeProtectedBatchCleanupInTx(
                        batchId = targetReplaceBatchId,
                        resolution = conflictResolution,
                        newBatchStatus = "REPLACED"
                    )
                    deletedCount = cleanup.deletedCustomers + cleanup.deletedTransactions + cleanup.deletedProducts
                    replacedCount = deletedCount
                    preservedCount = cleanup.preservedRecords
                    protectedConflictsCount = cleanup.conflictsDetected
                    if (preservedCount > 0) {
                        warnings.add("Preserved $preservedCount manually modified or shared record(s) from replaced batch $targetReplaceBatchId.")
                    }
                }

                val sessionCustomers = mutableMapOf<String, Long>()
                val touchedExistingCustomerIds = mutableSetOf<Long>()
                val seenInTxRefs = mutableSetOf<String>()
                val seenInTxKeys = mutableSetOf<String>()

                for (row in preview.parsedRows) {
                    if (!row.isValid) {
                        errors.add("Row ${row.rowIndex}: ${row.validationError}")
                        continue
                    }

                    // Enforce in-batch deduplication against previously inserted rows in this same run
                    val refLower = row.referenceNumber.trim().lowercase()
                    val rowKey = if (row.amount > 0.0 && row.dateMillis != null) {
                        "${row.customerName.trim().lowercase()}|${row.phone}|${"%.2f".format(row.amount)}|${row.dateMillis / 86_400_000L}"
                    } else ""
                    if (refLower.isNotBlank() && !seenInTxRefs.add(refLower)) {
                        skippedDuplicates++
                        continue
                    }
                    if (rowKey.isNotBlank() && !seenInTxKeys.add(rowKey)) {
                        skippedDuplicates++
                        continue
                    }

                    // Re-check DB customer dynamically so ADD_NEW works safely even if prior batch/session inserted customer
                    val resolvedExisting = row.duplicateOfCustomerId?.let { customerDao.getCustomerById(it) }
                        ?: row.phone.takeIf { it.isNotBlank() && it != "0000000" }?.let { customerDao.findByPhone(it) }
                        ?: customerDao.findByExactName(row.customerName.trim())

                    val action = when {
                        resolvedExisting == null -> DuplicateAction.IMPORT_NEW
                        row.isTransactionOnlyForExisting ->
                            if (defaultDuplicateAction == DuplicateAction.IMPORT_NEW) DuplicateAction.IMPORT_NEW else DuplicateAction.UPDATE_EXISTING
                        row.duplicateReason.startsWith("Duplicate reference inside same file") ||
                            row.duplicateReason.startsWith("Duplicate transaction inside same file") ->
                            DuplicateAction.SKIP
                        row.duplicateReason.isNotBlank() ->
                            defaultDuplicateAction ?: row.chosenAction
                        else -> DuplicateAction.IMPORT_NEW
                    }

                    if (resolvedExisting != null && action == DuplicateAction.SKIP) {
                        skippedDuplicates++
                        continue
                    }

                    val key = "${row.customerName.trim().lowercase()}|${row.phone}"
                    val customerId: Long = when {
                        resolvedExisting != null && action == DuplicateAction.UPDATE_EXISTING -> {
                            if (!row.isTransactionOnlyForExisting && !resolvedExisting.isManuallyModified) {
                                customerDao.updateCustomer(
                                    resolvedExisting.copy(
                                        phone = row.phone.ifBlank { resolvedExisting.phone },
                                        notes = row.notes.ifBlank { resolvedExisting.notes },
                                        dueDateMillis = row.dueDateMillis ?: resolvedExisting.dueDateMillis,
                                        updatedAtMillis = System.currentTimeMillis()
                                    )
                                )
                                updatedCustomers++
                            }
                            touchedExistingCustomerIds.add(resolvedExisting.id)
                            resolvedExisting.id
                        }
                        sessionCustomers.containsKey(key) -> sessionCustomers.getValue(key)
                        else -> {
                            val now = row.dateMillis ?: System.currentTimeMillis()
                            val safePhone = row.phone.ifBlank { "0000000" }
                            val newId = customerDao.insertCustomer(
                                CustomerEntity(
                                    fullName = row.customerName.trim(),
                                    phone = safePhone,
                                    notes = row.notes,
                                    dueDateMillis = row.dueDateMillis,
                                    createdAtMillis = now,
                                    updatedAtMillis = now,
                                    importSourceKey = sourceKey,
                                    importBatchId = newBatchId
                                )
                            )
                            val inserted = customerDao.getCustomerById(newId)
                            if (inserted != null) {
                                customerDao.updateCustomer(
                                    inserted.copy(
                                        accountNumber = row.externalCustomerId.ifBlank {
                                            "ACC-${newId.toString().padStart(4, '0')}"
                                        }
                                    )
                                )
                            }
                            sessionCustomers[key] = newId
                            importedCustomers++
                            newId
                        }
                    }

                    // Check existing ref in DB before adding transaction to prevent silent duplication
                    if (refLower.isNotBlank()) {
                        val refExists = accountingDao.getTransactionsByCustomerAndRef(customerId, row.referenceNumber.trim()).isNotEmpty()
                        if (refExists) {
                            skippedDuplicates++
                            continue
                        }
                    }

                    val txDate = row.dateMillis ?: System.currentTimeMillis()
                    // Preserve original row currency without silent FX conversion
                    val rowCurrency = row.currencyCode.trim().uppercase()
                        .takeIf { Regex("""^[A-Z]{3}$""").matches(it) }
                        ?: defaultCurrencyCode

                    if (row.amount > 0.0) {
                        val tLower = row.transactionType.lowercase()
                        val isPayment = tLower.contains("pay") || tLower.contains("credit") ||
                            tLower.contains("سداد") || tLower.contains("دفع") || tLower.contains("قبض")
                        if (isPayment) {
                            repository.insertPaymentInternal(
                                customerId = customerId,
                                amount = row.amount,
                                dateMillis = txDate,
                                paymentMethod = PaymentMethod.CASH.name,
                                referenceNumber = row.referenceNumber,
                                notes = row.notes,
                                currencyCode = rowCurrency,
                                accountId = null,
                                transferId = null,
                                txType = TransactionType.PAYMENT,
                                importSourceKey = sourceKey,
                                importBatchId = newBatchId
                            )
                        } else {
                            repository.insertDebtInternal(
                                customerId = customerId,
                                amount = row.amount,
                                dateMillis = txDate,
                                dueDateMillis = row.dueDateMillis,
                                description = row.description.ifBlank { "Imported Debt" },
                                notes = row.notes,
                                currencyCode = rowCurrency,
                                accountId = null,
                                referenceNumber = row.referenceNumber,
                                invoiceId = null,
                                importSourceKey = sourceKey,
                                importBatchId = newBatchId
                            )
                        }
                        importedTransactions++
                    } else {
                        val netOpening = when {
                            row.openingBalance != 0.0 -> row.openingBalance
                            row.totalDebt > 0.0 || row.totalPayments > 0.0 -> row.totalDebt - row.totalPayments
                            else -> 0.0
                        }
                        if (row.openingBalance == 0.0 && (row.totalDebt > 0.0 || row.totalPayments > 0.0)) {
                            if (row.totalDebt > 0.0) {
                                repository.insertDebtInternal(
                                    customerId = customerId,
                                    amount = row.totalDebt,
                                    dateMillis = txDate,
                                    dueDateMillis = row.dueDateMillis,
                                    description = row.description.ifBlank { "Imported Total Debt" },
                                    notes = row.notes,
                                    currencyCode = rowCurrency,
                                    accountId = null,
                                    referenceNumber = row.referenceNumber,
                                    invoiceId = null,
                                    importSourceKey = sourceKey,
                                    importBatchId = newBatchId
                                )
                                importedTransactions++
                            }
                            if (row.totalPayments > 0.0) {
                                repository.insertPaymentInternal(
                                    customerId = customerId,
                                    amount = row.totalPayments,
                                    dateMillis = txDate,
                                    paymentMethod = PaymentMethod.CASH.name,
                                    referenceNumber = row.referenceNumber,
                                    notes = row.notes.ifBlank { "Imported Total Payments" },
                                    currencyCode = rowCurrency,
                                    accountId = null,
                                    transferId = null,
                                    txType = TransactionType.PAYMENT,
                                    importSourceKey = sourceKey,
                                    importBatchId = newBatchId
                                )
                                importedTransactions++
                            }
                        } else if (netOpening > 0.0) {
                            repository.insertOpeningBalanceInternal(
                                customerId = customerId,
                                amount = netOpening,
                                currencyCode = rowCurrency,
                                dateMillis = txDate,
                                sourceDescription = row.description.ifBlank { "Imported Opening Balance (${preview.fileName})" },
                                notes = row.notes,
                                importSourceKey = sourceKey,
                                importBatchId = newBatchId
                            )
                            importedTransactions++
                        } else if (netOpening < 0.0) {
                            repository.insertAdjustmentInternal(
                                customerId = customerId,
                                amount = -netOpening,
                                isDebit = false,
                                currencyCode = rowCurrency,
                                dateMillis = txDate,
                                reason = "Imported Credit Opening Balance (${preview.fileName})",
                                notes = row.notes,
                                importSourceKey = sourceKey,
                                importBatchId = newBatchId
                            )
                            importedTransactions++
                        }
                    }
                }

                for (cid in touchedExistingCustomerIds) {
                    repository.recalculateCustomerRunningBalancesInternal(cid)
                }

                db.systemDao().insertImportBatch(
                    ImportBatchEntity(
                        batchId = newBatchId,
                        fileName = preview.fileName,
                        fileFormat = preview.fileType,
                        fileSha256 = preview.sourceFileSha256,
                        operationMode = importMode.name,
                        replacedBatchId = targetReplaceBatchId.orEmpty(),
                        totalDetected = preview.parsedRows.size,
                        insertedCount = importedCustomers + importedTransactions,
                        updatedCount = updatedCustomers,
                        skippedDuplicates = skippedDuplicates,
                        invalidCount = errors.size,
                        manualReviewCount = manualReviewRows,
                        replacedCount = replacedCount,
                        deletedCount = deletedCount,
                        preservedCount = preservedCount,
                        status = "ACTIVE",
                        backupReference = backupRef
                    )
                )

                db.systemDao().insertImportBatchAudit(
                    ImportBatchAuditEntity(
                        batchId = newBatchId,
                        sourceFileName = preview.fileName,
                        operationType = operationType,
                        insertedCount = importedCustomers + importedTransactions,
                        updatedCount = updatedCustomers,
                        skippedCount = skippedDuplicates,
                        deletedCount = deletedCount,
                        preservedCount = preservedCount,
                        failedCount = errors.size,
                        errorDetails = errors.take(10).joinToString("\n"),
                        userConfirmed = userConfirmedBatchAction,
                        backupReference = backupRef,
                        details = buildString {
                            append("Mode=${importMode.name}, Format=${preview.fileType}")
                            if (!targetReplaceBatchId.isNullOrBlank()) append(", ReplacedBatch=$targetReplaceBatchId")
                            if (manualReviewRows > 0) append(", ManualReviewRows=$manualReviewRows")
                        }
                    )
                )

                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = if (importMode == ImportMode.REPLACE_BATCH) "DATA_BATCH_REPLACED" else "DATA_IMPORTED",
                        entityType = preview.fileType,
                        summary = buildString {
                            append("Batch $newBatchId (${preview.fileName}): +$importedCustomers customers, +$importedTransactions txs")
                            if (deletedCount > 0) append(", replaced/deleted $deletedCount")
                            if (preservedCount > 0) append(", preserved $preservedCount protected")
                        }
                    )
                )

                postMergeValidator?.invoke()
            }

            db.systemDao().insertImportHistory(
                ImportHistoryEntity(
                    fileName = preview.fileName,
                    fileType = preview.fileType,
                    totalRows = preview.parsedRows.size,
                    importedCustomers = importedCustomers,
                    importedTransactions = importedTransactions,
                    skippedDuplicates = skippedDuplicates,
                    errorCount = errors.size,
                    errorDetails = errors.joinToString("\n"),
                    status = if (errors.isEmpty()) "SUCCESS" else "PARTIAL"
                )
            )

            return ImportReport(
                fileName = preview.fileName,
                fileType = preview.fileType,
                totalRows = preview.parsedRows.size,
                importedCustomers = importedCustomers,
                updatedCustomers = updatedCustomers,
                importedTransactions = importedTransactions,
                skippedDuplicates = skippedDuplicates,
                invalidRows = errors.size,
                errors = errors,
                success = true,
                batchId = newBatchId,
                operationType = operationType,
                replacedBatchId = targetReplaceBatchId.orEmpty(),
                replacedCount = replacedCount,
                deletedCount = deletedCount,
                preservedCount = preservedCount,
                manualReviewRows = manualReviewRows,
                protectedConflictsCount = protectedConflictsCount,
                backupReference = backupRef,
                warnings = warnings
            )
        } catch (e: Exception) {
            val errMsg = e.message ?: "Import failed"
            errors.add(errMsg)
            db.systemDao().insertImportBatchAudit(
                ImportBatchAuditEntity(
                    batchId = newBatchId,
                    sourceFileName = preview.fileName,
                    operationType = operationType,
                    failedCount = preview.parsedRows.size,
                    errorDetails = errMsg,
                    userConfirmed = userConfirmedBatchAction,
                    backupReference = backupRef,
                    details = "Rolled back atomically: $errMsg"
                )
            )
            db.systemDao().insertImportHistory(
                ImportHistoryEntity(
                    fileName = preview.fileName,
                    fileType = preview.fileType,
                    totalRows = preview.parsedRows.size,
                    errorCount = errors.size,
                    errorDetails = errors.joinToString("\n"),
                    status = "FAILED"
                )
            )
            return ImportReport(
                fileName = preview.fileName,
                fileType = preview.fileType,
                totalRows = preview.parsedRows.size,
                importedCustomers = 0,
                updatedCustomers = 0,
                importedTransactions = 0,
                skippedDuplicates = 0,
                invalidRows = errors.size,
                errors = errors,
                success = false,
                batchId = newBatchId,
                operationType = operationType,
                replacedBatchId = targetReplaceBatchId.orEmpty(),
                backupReference = backupRef,
                warnings = warnings
            )
        }
    }
}
