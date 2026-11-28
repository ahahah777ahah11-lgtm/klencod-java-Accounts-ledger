package com.example.importexport

import androidx.room.withTransaction
import com.example.ai.AiRowCorrection
import com.example.database.AppDatabase
import com.example.models.AuditLogEntity
import com.example.models.CustomerEntity
import com.example.models.DuplicateAction
import com.example.models.ImportHistoryEntity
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
            // Pass 1: exact match across all candidates first
            for (cand in candidates) {
                val exact = lowerCols[cand]
                if (exact != null && !mapping.containsValue(exact)) {
                    mapping[target] = exact
                    return
                }
            }
            // Pass 2: substring match across all candidates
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
    }

    private data class EffectiveImportComparisonState(
        val customers: List<CustomerEntity>,
        val transactions: List<TransactionEntity>,
        val reimportLinkedCustomerIds: Set<Long>
    )

    private suspend fun loadEffectiveComparisonState(
        fileType: String,
        fileName: String
    ): EffectiveImportComparisonState {
        val sourceKey = buildSourceKey(fileType, fileName)
        val allCustomers = db.customerDao().getAllCustomersOnce()
        val allTransactions = db.accountingDao().getAllTransactionsOnce()
        if (sourceKey.isBlank()) {
            return EffectiveImportComparisonState(allCustomers, allTransactions, emptySet())
        }
        val nonSourceTransactions = allTransactions.filter { it.importSourceKey != sourceKey }
        val survivingCustomerIds = nonSourceTransactions.mapTo(mutableSetOf()) { it.customerId }
        db.operationsDao().getAllInvoicesOnce().mapNotNullTo(survivingCustomerIds) { it.customerId }
        db.operationsDao().getAllVouchersOnce().mapNotNullTo(survivingCustomerIds) { it.customerId }

        val effectiveCustomers = allCustomers.filter { c ->
            c.importSourceKey != sourceKey || c.id in survivingCustomerIds
        }
        val reimportLinkedIds = buildSet {
            allCustomers.filterTo(mutableListOf()) { it.importSourceKey == sourceKey }.forEach { add(it.id) }
            allTransactions.filter { it.importSourceKey == sourceKey }.forEach { add(it.customerId) }
        }
        return EffectiveImportComparisonState(
            customers = effectiveCustomers,
            transactions = nonSourceTransactions,
            reimportLinkedCustomerIds = reimportLinkedIds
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
        rawExtractedText: String = ""
    ): ImportPreviewResult {
        val comp = loadEffectiveComparisonState(fileType, fileName)
        val existingCustomers = comp.customers
        val existingTransactions = comp.transactions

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
                return Formatters.parseAmount(s) ?: run {
                    errors.add("Invalid $label: '$s'")
                    0.0
                }
            }

            val openingVal = parseNum(openingStr, "opening balance")
            val totalDebtVal = parseNum(debtStr, "total debt")
            val totalPayVal = parseNum(payStr, "total payments")
            val amountVal = parseNum(amountStr, "amount")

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
                reimportLinkedCustomerIds = comp.reimportLinkedCustomerIds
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
            rawExtractedText = rawExtractedText
        )
    }

    /**
     * Deterministic offline cleanup: rescues merged name+phone cells, invalid Arabic digits,
     * and common formatting glitches without overwriting valid parsed fields.
     */
    suspend fun applyLocalErrorCleanup(preview: ImportPreviewResult): ImportPreviewResult {
        val comp = loadEffectiveComparisonState(preview.fileType, preview.fileName)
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

            // 1. Extract embedded phone from customerName if phone missing or malformed
            val normName = Formatters.normalizeArabicDigits(newName)
            val embeddedPhone = phonePattern.find(normName)?.value
            if (embeddedPhone != null && (!Formatters.isValidPhone(newPhone))) {
                newPhone = Formatters.normalizePhone(embeddedPhone)
                newName = normName.replace(embeddedPhone, "").replace(Regex("""[|,;\-]+"""), " ").trim()
                fixed = true
                notesApplied.add("Separated merged phone from name")
            }

            // 2. If name is missing, look across raw row cells for any plausible non-numeric text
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

            // 3. If amount was invalid because of currency text/noise, try finding any valid numeric cell if error mentions amount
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
                // Keep non-numeric errors that weren't resolved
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
                    reimportLinkedCustomerIds = comp.reimportLinkedCustomerIds,
                    aiFixed = fixed,
                    aiFixNote = notesApplied.joinToString("; ")
                )
            }
        }

        return preview.copy(
            parsedRows = cleaned,
            validCount = cleaned.count { it.isValid },
            invalidCount = cleaned.count { !it.isValid },
            duplicateCount = cleaned.count { it.duplicateReason.isNotBlank() && !it.isTransactionOnlyForExisting },
            aiCorrectedCount = cleaned.count { it.aiFixed }
        )
    }

    suspend fun applyAiCorrections(
        preview: ImportPreviewResult,
        corrections: List<AiRowCorrection>
    ): ImportPreviewResult {
        if (corrections.isEmpty()) return preview
        val comp = loadEffectiveComparisonState(preview.fileType, preview.fileName)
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
                reimportLinkedCustomerIds = comp.reimportLinkedCustomerIds,
                aiFixed = true,
                aiFixNote = corr.fixNote.ifBlank { "AI repaired record" }
            )
        }

        return preview.copy(
            parsedRows = updated,
            validCount = updated.count { it.isValid },
            invalidCount = updated.count { !it.isValid },
            duplicateCount = updated.count { it.duplicateReason.isNotBlank() && !it.isTransactionOnlyForExisting },
            aiCorrectedCount = updated.count { it.aiFixed }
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
        reimportLinkedCustomerIds: Set<Long> = emptySet(),
        aiFixed: Boolean = false,
        aiFixNote: String = ""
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

        val isReimportLinked = dupCustomer != null && dupCustomer.id in reimportLinkedCustomerIds
        val isTxOnlyForExisting = dupCustomer != null && amount > 0.0 && !dupRef && !dupTx

        val dupReason = when {
            dupRef -> "Duplicate reference #$referenceNumber"
            dupTx -> "Similar amount & date transaction (${dupCustomer?.fullName})"
            isReimportLinked -> "Re-import matching preserved customer (${dupCustomer?.fullName})"
            isTxOnlyForExisting -> "Append transaction to existing customer (${dupCustomer?.fullName})"
            dupCustomer != null -> "Existing customer (${dupCustomer.fullName})"
            else -> ""
        }

        val defaultAction = when {
            isReimportLinked -> DuplicateAction.UPDATE_EXISTING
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
            chosenAction = defaultAction
        )
    }

    suspend fun executeImport(
        preview: ImportPreviewResult,
        defaultCurrencyCode: String,
        defaultDuplicateAction: DuplicateAction? = null,
        postMergeValidator: (() -> Unit)? = null
    ): ImportReport {
        var importedCustomers = 0
        var updatedCustomers = 0
        var importedTransactions = 0
        var skippedDuplicates = 0
        val errors = mutableListOf<String>()

        try {
            db.withTransaction {
                val customerDao = db.customerDao()
                val accountingDao = db.accountingDao()
                val opsDao = db.operationsDao()
                val sourceKey = buildSourceKey(preview.fileType, preview.fileName)
                val previouslyLinkedCustomerIds = mutableSetOf<Long>()
                var replacedPriorEntries = 0

                if (sourceKey.isNotBlank() && preview.parsedRows.any { it.isValid }) {
                    customerDao.getCustomersByImportSource(sourceKey).forEach {
                        previouslyLinkedCustomerIds.add(it.id)
                    }
                    accountingDao.getCustomerIdsWithTransactionsByImportSource(sourceKey).forEach {
                        previouslyLinkedCustomerIds.add(it)
                    }
                    accountingDao.getCustomerIdsWithDebtsByImportSource(sourceKey).forEach {
                        previouslyLinkedCustomerIds.add(it)
                    }
                    accountingDao.getCustomerIdsWithPaymentsByImportSource(sourceKey).forEach {
                        previouslyLinkedCustomerIds.add(it)
                    }
                    accountingDao.getCustomerIdsWithOpeningBalancesByImportSource(sourceKey).forEach {
                        previouslyLinkedCustomerIds.add(it)
                    }
                    accountingDao.getCustomerIdsWithAdjustmentsByImportSource(sourceKey).forEach {
                        previouslyLinkedCustomerIds.add(it)
                    }

                    replacedPriorEntries += accountingDao.deleteTransactionsByImportSource(sourceKey)
                    accountingDao.deleteDebtsByImportSource(sourceKey)
                    accountingDao.deletePaymentsByImportSource(sourceKey)
                    accountingDao.deleteOpeningBalancesByImportSource(sourceKey)
                    accountingDao.deleteAdjustmentsByImportSource(sourceKey)

                    for (cust in customerDao.getCustomersByImportSource(sourceKey)) {
                        val remainingRefs =
                            accountingDao.countTransactionsForCustomer(cust.id) +
                                accountingDao.countDebtsForCustomer(cust.id) +
                                accountingDao.countPaymentsForCustomer(cust.id) +
                                accountingDao.countOpeningBalancesForCustomer(cust.id) +
                                accountingDao.countAdjustmentsForCustomer(cust.id) +
                                opsDao.countInvoicesForCustomer(cust.id) +
                                opsDao.countVouchersForCustomer(cust.id)
                        if (remainingRefs == 0) {
                            customerDao.deleteCustomerById(cust.id)
                        }
                    }

                    for (affectedId in previouslyLinkedCustomerIds) {
                        if (customerDao.getCustomerById(affectedId) != null) {
                            repository.recalculateCustomerRunningBalancesInternal(affectedId)
                        }
                    }
                }

                val sessionCustomers = mutableMapOf<String, Long>()
                val touchedExistingCustomerIds = mutableSetOf<Long>()

                for (row in preview.parsedRows) {
                    if (!row.isValid) {
                        errors.add("Row ${row.rowIndex}: ${row.validationError}")
                        continue
                    }

                    val existingTarget = row.duplicateOfCustomerId?.let { customerDao.getCustomerById(it) }
                    val action = when {
                        existingTarget == null -> DuplicateAction.IMPORT_NEW
                        row.duplicateOfCustomerId in previouslyLinkedCustomerIds ->
                            if (defaultDuplicateAction == DuplicateAction.IMPORT_NEW) DuplicateAction.IMPORT_NEW else DuplicateAction.UPDATE_EXISTING
                        row.isTransactionOnlyForExisting ->
                            if (defaultDuplicateAction == DuplicateAction.IMPORT_NEW) DuplicateAction.IMPORT_NEW else DuplicateAction.UPDATE_EXISTING
                        row.duplicateReason.isNotBlank() ->
                            defaultDuplicateAction ?: row.chosenAction
                        else -> DuplicateAction.IMPORT_NEW
                    }

                    if (existingTarget != null && action == DuplicateAction.SKIP) {
                        skippedDuplicates++
                        continue
                    }

                    val key = "${row.customerName.trim().lowercase()}|${row.phone}"
                    val customerId: Long = when {
                        existingTarget != null && action == DuplicateAction.UPDATE_EXISTING -> {
                            if (!row.isTransactionOnlyForExisting) {
                                customerDao.updateCustomer(
                                    existingTarget.copy(
                                        phone = row.phone.ifBlank { existingTarget.phone },
                                        notes = row.notes.ifBlank { existingTarget.notes },
                                        dueDateMillis = row.dueDateMillis ?: existingTarget.dueDateMillis,
                                        updatedAtMillis = System.currentTimeMillis()
                                    )
                                )
                                updatedCustomers++
                            }
                            touchedExistingCustomerIds.add(existingTarget.id)
                            existingTarget.id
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
                                    importSourceKey = sourceKey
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

                    val txDate = row.dateMillis ?: System.currentTimeMillis()

                    // Case 1: Single transaction row (Amount + Type)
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
                                currencyCode = defaultCurrencyCode,
                                accountId = null,
                                transferId = null,
                                txType = TransactionType.PAYMENT,
                                importSourceKey = sourceKey
                            )
                        } else {
                            repository.insertDebtInternal(
                                customerId = customerId,
                                amount = row.amount,
                                dateMillis = txDate,
                                dueDateMillis = row.dueDateMillis,
                                description = row.description.ifBlank { "Imported Debt" },
                                notes = row.notes,
                                currencyCode = defaultCurrencyCode,
                                accountId = null,
                                referenceNumber = row.referenceNumber,
                                invoiceId = null,
                                importSourceKey = sourceKey
                            )
                        }
                        importedTransactions++
                    } else {
                        // Case 2: Aggregate balances — import cleanly as documented Opening Balance / totals without inventing fake history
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
                                    currencyCode = defaultCurrencyCode,
                                    accountId = null,
                                    referenceNumber = row.referenceNumber,
                                    invoiceId = null,
                                    importSourceKey = sourceKey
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
                                    currencyCode = defaultCurrencyCode,
                                    accountId = null,
                                    transferId = null,
                                    txType = TransactionType.PAYMENT,
                                    importSourceKey = sourceKey
                                )
                                importedTransactions++
                            }
                        } else if (netOpening > 0.0) {
                            repository.insertOpeningBalanceInternal(
                                customerId = customerId,
                                amount = netOpening,
                                currencyCode = defaultCurrencyCode,
                                dateMillis = txDate,
                                sourceDescription = row.description.ifBlank { "Imported Opening Balance (${preview.fileName})" },
                                notes = row.notes,
                                importSourceKey = sourceKey
                            )
                            importedTransactions++
                        } else if (netOpening < 0.0) {
                            repository.insertAdjustmentInternal(
                                customerId = customerId,
                                amount = -netOpening,
                                isDebit = false,
                                currencyCode = defaultCurrencyCode,
                                dateMillis = txDate,
                                reason = "Imported Credit Opening Balance (${preview.fileName})",
                                notes = row.notes,
                                importSourceKey = sourceKey
                            )
                            importedTransactions++
                        }
                    }
                }

                for (cid in touchedExistingCustomerIds) {
                    repository.recalculateCustomerRunningBalancesInternal(cid)
                }

                accountingDao.insertAuditLog(
                    AuditLogEntity(
                        actionType = if (replacedPriorEntries > 0) "DATA_REIMPORTED" else "DATA_IMPORTED",
                        entityType = preview.fileType,
                        summary = buildString {
                            append("Imported ${preview.fileName}: +$importedCustomers customers, +$importedTransactions transactions")
                            if (replacedPriorEntries > 0) append(" (replaced $replacedPriorEntries prior entries)")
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
                success = true
            )
        } catch (e: Exception) {
            val errMsg = e.message ?: "Import failed"
            errors.add(errMsg)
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
                success = false
            )
        }
    }
}
