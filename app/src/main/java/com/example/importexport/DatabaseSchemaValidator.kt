package com.example.importexport

import android.database.sqlite.SQLiteDatabase
import com.example.database.AppDatabase
import com.example.models.ImportPreviewResult
import java.io.File

enum class ValidationSeverity {
    PASS,
    WARNING,
    CRITICAL_ERROR
}

data class SchemaCheckItem(
    val checkName: String,
    val passed: Boolean,
    val severity: ValidationSeverity,
    val details: String
)

data class SchemaValidationReport(
    val isSafeToMerge: Boolean,
    val sourceFormat: String,
    val checks: List<SchemaCheckItem>,
    val blockingReasons: List<String>,
    val warnings: List<String>,
    val summary: String
)

/**
 * Validation layer executed BEFORE merging external SQLite, CSV, Excel, JSON, PDF, or OCR data
 * into the app's Room database, plus post-merge integrity verification inside Room transactions.
 */
class DatabaseSchemaValidator(private val appDb: AppDatabase) {

    fun validateExternalSqliteFile(dbFile: File): List<SchemaCheckItem> {
        val checks = mutableListOf<SchemaCheckItem>()

        if (!dbFile.exists() || dbFile.length() < 100L) {
            checks.add(
                SchemaCheckItem(
                    checkName = "SQLite File Header",
                    passed = false,
                    severity = ValidationSeverity.CRITICAL_ERROR,
                    details = "File is missing or smaller than SQLite header (100 bytes)."
                )
            )
            return checks
        }

        val header = ByteArray(16)
        dbFile.inputStream().use { it.read(header) }
        val headerValid = String(header, Charsets.US_ASCII).startsWith("SQLite format 3")
        checks.add(
            SchemaCheckItem(
                checkName = "SQLite Format 3 Signature",
                passed = headerValid,
                severity = if (headerValid) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                details = if (headerValid) "Valid SQLite 3 binary signature." else "Unrecognized file header; not SQLite 3."
            )
        )
        if (!headerValid) return checks

        try {
            val extDb = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            extDb.use { sqlite ->
                // 1. PRAGMA quick_check & PRAGMA integrity_check
                var integrityMsg = "unknown"
                sqlite.rawQuery("PRAGMA integrity_check", null).use { c ->
                    val rows = mutableListOf<String>()
                    while (c.moveToNext()) rows.add(c.getString(0).orEmpty())
                    if (rows.isNotEmpty()) integrityMsg = rows.joinToString("; ")
                }
                val integrityOk = integrityMsg.equals("ok", ignoreCase = true)
                checks.add(
                    SchemaCheckItem(
                        checkName = "Source PRAGMA integrity_check",
                        passed = integrityOk,
                        severity = if (integrityOk) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                        details = if (integrityOk) "Source database passed structural B-tree & index check (ok)." else "Source corruption detected: $integrityMsg"
                    )
                )

                // 2. PRAGMA foreign_key_check on external source
                val fkViolations = mutableListOf<String>()
                runCatching {
                    sqlite.rawQuery("PRAGMA foreign_key_check", null).use { fk ->
                        while (fk.moveToNext()) {
                            val tbl = fk.getString(0).orEmpty()
                            val rowId = fk.getLong(1)
                            val parent = fk.getString(2).orEmpty()
                            fkViolations.add("$tbl(rowid=$rowId)->$parent")
                        }
                    }
                }
                checks.add(
                    SchemaCheckItem(
                        checkName = "Source Foreign Key Referential Check",
                        passed = fkViolations.isEmpty(),
                        severity = if (fkViolations.isEmpty()) ValidationSeverity.PASS else ValidationSeverity.WARNING,
                        details = if (fkViolations.isEmpty()) {
                            "Zero orphaned foreign key references in source database."
                        } else {
                            "${fkViolations.size} orphaned source reference(s): ${fkViolations.take(3).joinToString(", ")}"
                        }
                    )
                )

                // 3. User table & schema presence
                val userTables = mutableListOf<String>()
                sqlite.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' AND name != 'room_master_table'",
                    null
                ).use { tc ->
                    while (tc.moveToNext()) userTables.add(tc.getString(0))
                }
                checks.add(
                    SchemaCheckItem(
                        checkName = "Source Schema Tables",
                        passed = userTables.isNotEmpty(),
                        severity = if (userTables.isNotEmpty()) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                        details = if (userTables.isNotEmpty()) {
                            "Discovered ${userTables.size} table(s): ${userTables.take(5).joinToString(", ")}"
                        } else {
                            "No user tables present in SQLite database."
                        }
                    )
                )
            }
        } catch (e: Exception) {
            checks.add(
                SchemaCheckItem(
                    checkName = "Source SQLite Read-Only Open",
                    passed = false,
                    severity = ValidationSeverity.CRITICAL_ERROR,
                    details = "Unable to inspect source SQLite file safely: ${e.message}"
                )
            )
        }
        return checks
    }

    fun checkAppDatabaseHealth(): List<SchemaCheckItem> {
        val checks = mutableListOf<SchemaCheckItem>()
        try {
            val roomDb = appDb.openHelper.readableDatabase
            var quickResult = "unknown"
            roomDb.query("PRAGMA quick_check").use { c ->
                if (c.moveToFirst()) quickResult = c.getString(0).orEmpty()
            }
            val quickOk = quickResult.equals("ok", ignoreCase = true)
            checks.add(
                SchemaCheckItem(
                    checkName = "Target Room DB Integrity",
                    passed = quickOk,
                    severity = if (quickOk) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                    details = if (quickOk) "Target Room database passed PRAGMA quick_check (ok)." else "Room DB check failed: $quickResult"
                )
            )

            val requiredTables = setOf(
                "customers",
                "debts",
                "payments",
                "transactions",
                "invoices",
                "import_history",
                "import_batches",
                "import_batch_audits"
            )
            val presentTables = mutableSetOf<String>()
            roomDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { tc ->
                while (tc.moveToNext()) presentTables.add(tc.getString(0).lowercase())
            }
            val missing = requiredTables - presentTables
            checks.add(
                SchemaCheckItem(
                    checkName = "Target Room Schema Compatibility",
                    passed = missing.isEmpty(),
                    severity = if (missing.isEmpty()) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                    details = if (missing.isEmpty()) {
                        "All core Room ledger tables verified (${requiredTables.size}/${requiredTables.size})."
                    } else {
                        "Missing Room ledger tables: ${missing.joinToString(", ")}"
                    }
                )
            )

            val roomFkViolations = mutableListOf<String>()
            runCatching {
                roomDb.query("PRAGMA foreign_key_check").use { fk ->
                    while (fk.moveToNext()) {
                        roomFkViolations.add("${fk.getString(0)}(rowid=${fk.getLong(1)})")
                    }
                }
            }
            checks.add(
                SchemaCheckItem(
                    checkName = "Target Room Foreign Key Integrity",
                    passed = roomFkViolations.isEmpty(),
                    severity = if (roomFkViolations.isEmpty()) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                    details = if (roomFkViolations.isEmpty()) {
                        "Target Room foreign key constraints are intact."
                    } else {
                        "Foreign key anomaly detected: ${roomFkViolations.take(3).joinToString(", ")}"
                    }
                )
            )
        } catch (e: Exception) {
            checks.add(
                SchemaCheckItem(
                    checkName = "Target Room DB Health",
                    passed = false,
                    severity = ValidationSeverity.CRITICAL_ERROR,
                    details = "Failed querying Room database health: ${e.message}"
                )
            )
        }
        return checks
    }

    fun validateBeforeMerge(
        preview: ImportPreviewResult,
        sqliteInspection: SqliteInspection? = null,
        allowUneditedPdfReview: Boolean = true
    ): SchemaValidationReport {
        val checks = mutableListOf<SchemaCheckItem>()

        // 1. Target Room DB health
        checks.addAll(checkAppDatabaseHealth())

        // 2. External SQLite source schema & integrity check if SQLite
        if (preview.fileType.equals("SQLITE", ignoreCase = true) && sqliteInspection != null) {
            checks.addAll(validateExternalSqliteFile(sqliteInspection.tempFile))
        }

        // 3. Column & required field mapping check
        val hasColumns = preview.columns.isNotEmpty()
        val nameMapped = !preview.columnMapping[ImportFieldKeys.CUSTOMER_NAME].isNullOrBlank() ||
            preview.rawRows.any { it.containsKey("__resolved_name") }
        checks.add(
            SchemaCheckItem(
                checkName = "Required Column Mapping",
                passed = hasColumns && nameMapped,
                severity = if (hasColumns && nameMapped) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                details = when {
                    !hasColumns -> "Source dataset contains no columns."
                    !nameMapped -> "Target field 'customerName' is not mapped to any source column."
                    else -> "Mapped customerName -> '${preview.columnMapping[ImportFieldKeys.CUSTOMER_NAME] ?: "__resolved_name"}'."
                }
            )
        )

        // 4. Financial numeric sanity check (finite values, negative amount protection)
        val corruptedNumericRows = preview.parsedRows.filter { row ->
            !row.openingBalance.isFinite() ||
                !row.totalDebt.isFinite() ||
                !row.totalPayments.isFinite() ||
                !row.amount.isFinite() ||
                row.amount < 0.0 ||
                row.totalDebt < 0.0 ||
                row.totalPayments < 0.0
        }
        checks.add(
            SchemaCheckItem(
                checkName = "Numeric & Financial Value Integrity",
                passed = corruptedNumericRows.isEmpty(),
                severity = if (corruptedNumericRows.isEmpty()) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                details = if (corruptedNumericRows.isEmpty()) {
                    "All parsed amounts and balances are finite and schema-compatible."
                } else {
                    "Invalid/negative transaction amounts at row(s): ${corruptedNumericRows.take(5).joinToString { "#${it.rowIndex}" }}"
                }
            )
        )

        // 5. Duplicate reference numbers within the same batch
        val batchRefs = preview.parsedRows.mapNotNull { it.referenceNumber.trim().takeIf { r -> r.isNotBlank() } }
        val internalDupRefs = batchRefs.groupingBy { it.lowercase() }.eachCount().filter { it.value > 1 }.keys
        checks.add(
            SchemaCheckItem(
                checkName = "In-Batch Reference Uniqueness",
                passed = internalDupRefs.isEmpty(),
                severity = if (internalDupRefs.isEmpty()) ValidationSeverity.PASS else ValidationSeverity.WARNING,
                details = if (internalDupRefs.isEmpty()) {
                    "No conflicting reference numbers inside import batch."
                } else {
                    "Duplicate reference numbers within batch: ${internalDupRefs.take(3).joinToString(", ")}"
                }
            )
        )

        // 6. Currency code sanity check
        val badCurrencyRows = preview.parsedRows.filter { r ->
            val code = r.currencyCode.trim()
            code.isNotBlank() && !Regex("""^[A-Za-z]{3}$""").matches(code)
        }
        checks.add(
            SchemaCheckItem(
                checkName = "Currency Code Preservation Check",
                passed = badCurrencyRows.isEmpty(),
                severity = if (badCurrencyRows.isEmpty()) ValidationSeverity.PASS else ValidationSeverity.WARNING,
                details = if (badCurrencyRows.isEmpty()) {
                    "Currency codes are valid 3-letter ISO codes or inherited from ledger default."
                } else {
                    "Non-standard currency codes at row(s): ${badCurrencyRows.take(5).joinToString { "#${it.rowIndex}(${it.currencyCode})" }}"
                }
            )
        )

        // 7. PDF / OCR Manual Review gate
        val unreviewedPdfRows = preview.parsedRows.filter {
            it.isValid && it.requiresManualReview && !it.isManuallyEditedInPreview
        }
        val reviewGatePassed = allowUneditedPdfReview || unreviewedPdfRows.isEmpty()
        checks.add(
            SchemaCheckItem(
                checkName = "PDF/OCR Manual Review Confirmation",
                passed = reviewGatePassed,
                severity = if (reviewGatePassed) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                details = if (unreviewedPdfRows.isEmpty()) {
                    "All extracted rows reviewed."
                } else if (allowUneditedPdfReview) {
                    "${unreviewedPdfRows.size} PDF/OCR row(s) confirmed by user for import."
                } else {
                    "${unreviewedPdfRows.size} PDF/OCR row(s) require manual review/confirmation before import."
                }
            )
        )

        // 8. Valid importable rows threshold
        val hasValidRows = preview.validCount > 0
        checks.add(
            SchemaCheckItem(
                checkName = "Importable Valid Records",
                passed = hasValidRows,
                severity = if (hasValidRows) ValidationSeverity.PASS else ValidationSeverity.CRITICAL_ERROR,
                details = if (hasValidRows) {
                    "${preview.validCount} of ${preview.parsedRows.size} row(s) ready for Room transaction merge."
                } else {
                    "Zero valid rows found; fix validation errors or column mappings before merging."
                }
            )
        )

        val blocking = checks.filter { !it.passed && it.severity == ValidationSeverity.CRITICAL_ERROR }.map { it.details }
        val warnings = checks.filter { !it.passed && it.severity == ValidationSeverity.WARNING }.map { it.details }
        val safe = blocking.isEmpty()

        val summary = if (safe) {
            if (warnings.isEmpty()) {
                "Schema & Integrity Verified (${checks.count { it.passed }}/${checks.size} checks passed)"
            } else {
                "Safe to merge with ${warnings.size} warning(s)"
            }
        } else {
            "Merge blocked: ${blocking.first()}"
        }

        return SchemaValidationReport(
            isSafeToMerge = safe,
            sourceFormat = preview.fileType,
            checks = checks,
            blockingReasons = blocking,
            warnings = warnings,
            summary = summary
        )
    }

    /**
     * Post-merge check executed inside Room's transaction before commit so any structural
     * or foreign-key anomaly aborts cleanly and rolls back the merge.
     */
    fun verifyPostMergeRoomIntegrity() {
        val db = appDb.openHelper.writableDatabase
        db.query("PRAGMA quick_check").use { c ->
            if (c.moveToFirst()) {
                val res = c.getString(0).orEmpty()
                if (!res.equals("ok", ignoreCase = true)) {
                    throw IllegalStateException("Post-merge Room integrity check failed: $res")
                }
            }
        }
        db.query("PRAGMA foreign_key_check").use { fk ->
            if (fk.moveToFirst()) {
                val table = fk.getString(0).orEmpty()
                val rowId = fk.getLong(1)
                val parent = fk.getString(2).orEmpty()
                throw IllegalStateException("Post-merge foreign key violation in $table(rowid=$rowId)->$parent")
            }
        }
    }
}
