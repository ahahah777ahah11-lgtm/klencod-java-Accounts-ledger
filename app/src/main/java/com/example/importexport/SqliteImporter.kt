package com.example.importexport

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.example.models.SqliteColumnInfo
import com.example.models.SqliteForeignKeyInfo
import com.example.models.SqliteTableProfile
import com.example.models.SqliteTableRole
import java.io.File
import java.io.FileOutputStream

data class SqliteInspection(
    val tempFile: File,
    val fileName: String,
    val tables: List<String>,
    val integrityOk: Boolean = true,
    val integrityMessage: String = "ok",
    val schemaVersion: Int = 0,
    val tableProfiles: List<SqliteTableProfile> = emptyList(),
    val deletedPreviousFilesCount: Int = 0,
    val fileSha256: String = ""
) {
    val customerTables: List<SqliteTableProfile> get() = tableProfiles.filter { it.role == SqliteTableRole.CUSTOMERS }
    val debtTables: List<SqliteTableProfile> get() = tableProfiles.filter { it.role == SqliteTableRole.DEBTS }
    val paymentTables: List<SqliteTableProfile> get() = tableProfiles.filter { it.role == SqliteTableRole.PAYMENTS }
    val transactionTables: List<SqliteTableProfile> get() = tableProfiles.filter { it.role == SqliteTableRole.TRANSACTIONS }
    val recommendedPrimaryTable: String
        get() = customerTables.firstOrNull()?.name
            ?: transactionTables.firstOrNull()?.name
            ?: debtTables.firstOrNull()?.name
            ?: paymentTables.firstOrNull()?.name
            ?: tables.first()
}

class SqliteImporter(private val context: Context) {

    fun sqliteImportsCacheDir(): File = File(context.cacheDir, "sqlite_imports").apply { mkdirs() }

    fun listCachedImportedFiles(): List<File> {
        val cacheFiles = File(context.cacheDir, "sqlite_imports").listFiles()?.filter { it.isFile }.orEmpty()
        val legacyFiles = File(context.filesDir, "sqlite_imports").listFiles()?.filter { it.isFile }.orEmpty()
        return cacheFiles + legacyFiles
    }

    /**
     * Deletes any previously imported/cached SQLite files before copying a newly selected database file.
     */
    fun clearPreviouslyImportedFiles(excludeFile: File? = null): Int {
        var deletedCount = 0
        val dirs = listOf(
            File(context.cacheDir, "sqlite_imports"),
            File(context.filesDir, "sqlite_imports")
        )
        for (dir in dirs) {
            if (!dir.exists()) continue
            dir.listFiles()?.forEach { file ->
                if (file.isFile && (excludeFile == null || file.absolutePath != excludeFile.absolutePath)) {
                    if (file.delete()) deletedCount++
                }
            }
        }
        return deletedCount
    }

    /**
     * Clears any previously imported cached DB files, copies the source URI into a fresh temporary file
     * so the original .db/.sqlite/.sqlite3 database is never modified, opens it strictly READ-ONLY,
     * runs PRAGMA integrity_check, lists tables, inspects columns & foreign keys, reads sample records,
     * and identifies table roles.
     */
    fun inspectDatabaseUri(uri: Uri, fileName: String): Result<SqliteInspection> {
        return try {
            val deletedCount = clearPreviouslyImportedFiles()
            val tempDir = sqliteImportsCacheDir()
            val tempFile = File(tempDir, "import_${System.currentTimeMillis()}.db")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return Result.failure(IllegalStateException("Unable to open selected database file"))

            inspectDatabaseFile(
                dbFile = tempFile,
                fileName = fileName,
                deleteOnFailure = true,
                deletedPreviousFilesCount = deletedCount
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun inspectDatabaseFile(
        dbFile: File,
        fileName: String = dbFile.name,
        deleteOnFailure: Boolean = false,
        deletedPreviousFilesCount: Int = 0
    ): Result<SqliteInspection> {
        return try {
            if (dbFile.length() < 100) {
                if (deleteOnFailure) dbFile.delete()
                return Result.failure(IllegalArgumentException("File is too small or empty to be a valid SQLite database"))
            }

            val header = ByteArray(16)
            dbFile.inputStream().use { it.read(header) }
            val headerStr = String(header, Charsets.US_ASCII)
            if (!headerStr.startsWith("SQLite format 3")) {
                if (deleteOnFailure) dbFile.delete()
                return Result.failure(IllegalArgumentException("Unsupported or corrupted database header (not SQLite 3)"))
            }

            val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            db.use { sqlite ->
                // 1. Inspect database integrity
                var integrityMsg = "ok"
                sqlite.rawQuery("PRAGMA integrity_check", null).use { ic ->
                    val lines = mutableListOf<String>()
                    while (ic.moveToNext()) {
                        lines.add(ic.getString(0).orEmpty())
                    }
                    if (lines.isNotEmpty()) integrityMsg = lines.joinToString("; ")
                }
                val integrityOk = integrityMsg.equals("ok", ignoreCase = true)

                var schemaVersion = 0
                sqlite.rawQuery("PRAGMA user_version", null).use { vc ->
                    if (vc.moveToFirst()) schemaVersion = vc.getInt(0)
                }

                // 2. List user tables
                val tables = mutableListOf<String>()
                sqlite.rawQuery(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' AND name != 'room_master_table' ORDER BY name",
                    null
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        tables.add(cursor.getString(0))
                    }
                }
                if (tables.isEmpty()) {
                    if (deleteOnFailure) dbFile.delete()
                    return Result.failure(IllegalStateException("No user tables found inside SQLite database"))
                }

                // 3. Detect columns, foreign keys, row counts, sample records, and table roles
                val profiles = tables.map { table ->
                    val escaped = table.replace("\"", "\"\"")
                    val columns = mutableListOf<SqliteColumnInfo>()
                    sqlite.rawQuery("PRAGMA table_info(\"$escaped\")", null).use { colCursor ->
                        val nameIdx = colCursor.getColumnIndex("name")
                        val typeIdx = colCursor.getColumnIndex("type")
                        val notNullIdx = colCursor.getColumnIndex("notnull")
                        val pkIdx = colCursor.getColumnIndex("pk")
                        while (colCursor.moveToNext()) {
                            columns.add(
                                SqliteColumnInfo(
                                    name = if (nameIdx >= 0) colCursor.getString(nameIdx).orEmpty() else "",
                                    type = if (typeIdx >= 0) colCursor.getString(typeIdx).orEmpty() else "",
                                    notNull = notNullIdx >= 0 && colCursor.getInt(notNullIdx) == 1,
                                    isPrimaryKey = pkIdx >= 0 && colCursor.getInt(pkIdx) > 0
                                )
                            )
                        }
                    }

                    val fks = mutableListOf<SqliteForeignKeyInfo>()
                    sqlite.rawQuery("PRAGMA foreign_key_list(\"$escaped\")", null).use { fkCursor ->
                        val fromIdx = fkCursor.getColumnIndex("from")
                        val tableIdx = fkCursor.getColumnIndex("table")
                        val toIdx = fkCursor.getColumnIndex("to")
                        while (fkCursor.moveToNext()) {
                            fks.add(
                                SqliteForeignKeyInfo(
                                    fromColumn = if (fromIdx >= 0) fkCursor.getString(fromIdx).orEmpty() else "",
                                    targetTable = if (tableIdx >= 0) fkCursor.getString(tableIdx).orEmpty() else "",
                                    toColumn = if (toIdx >= 0) fkCursor.getString(toIdx).orEmpty() else ""
                                )
                            )
                        }
                    }

                    var rowCount = 0
                    sqlite.rawQuery("SELECT COUNT(*) FROM \"$escaped\"", null).use { cc ->
                        if (cc.moveToFirst()) rowCount = cc.getInt(0)
                    }

                    val samples = readCursorRows(sqlite, escaped, limit = 5)
                    val (role, reason) = identifyTableRole(table, columns, fks)
                    SqliteTableProfile(
                        name = table,
                        rowCount = rowCount,
                        role = role,
                        roleConfidenceReason = reason,
                        columns = columns,
                        foreignKeys = fks,
                        sampleRows = samples
                    )
                }

                val fileHash = TabularCodec.sha256Hex(dbFile.readBytes())
                Result.success(
                    SqliteInspection(
                        tempFile = dbFile,
                        fileName = fileName,
                        tables = tables,
                        integrityOk = integrityOk,
                        integrityMessage = integrityMsg,
                        schemaVersion = schemaVersion,
                        tableProfiles = profiles,
                        deletedPreviousFilesCount = deletedPreviousFilesCount,
                        fileSha256 = fileHash
                    )
                )
            }
        } catch (e: Exception) {
            if (deleteOnFailure) dbFile.delete()
            Result.failure(e)
        }
    }

    fun readTable(tempFile: File, tableName: String, limit: Int = 10000): Result<Pair<List<String>, List<Map<String, String>>>> {
        return try {
            val db = SQLiteDatabase.openDatabase(tempFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            db.use { sqlite ->
                val escapedTable = tableName.replace("\"", "\"\"")
                val columns = mutableListOf<String>()
                sqlite.rawQuery("PRAGMA table_info(\"$escapedTable\")", null).use { colCursor ->
                    val nameIdx = colCursor.getColumnIndex("name")
                    while (colCursor.moveToNext()) {
                        if (nameIdx >= 0) columns.add(colCursor.getString(nameIdx))
                    }
                }
                val rows = readCursorRows(sqlite, escapedTable, limit = limit)
                Result.success(columns to rows)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Combines Customers + Debts + Payments tables into unified import rows using FK / customer_id links.
     */
    fun buildRelationalCombinedRows(inspection: SqliteInspection): Result<Pair<List<String>, List<Map<String, String>>>> {
        return try {
            val custProfile = inspection.customerTables.firstOrNull()
                ?: return Result.failure(IllegalStateException("No customer table identified in database"))
            val (_, customerRows) = readTable(inspection.tempFile, custProfile.name).getOrThrow()

            val idCol = custProfile.columns.firstOrNull { it.isPrimaryKey }?.name
                ?: custProfile.columns.firstOrNull { it.name.lowercase() in setOf("id", "customer_id", "client_id", "_id") }?.name
                ?: custProfile.columns.firstOrNull()?.name
                ?: ""

            val nameCol = findBestCol(custProfile.columns.map { it.name }, listOf("fullname", "full_name", "customer_name", "client_name", "name", "الاسم", "اسم"))
            val phoneCol = findBestCol(custProfile.columns.map { it.name }, listOf("phone", "mobile", "tel", "phone_number", "الهاتف", "الجوال", "هاتف"))

            val custLookup = mutableMapOf<String, Pair<String, String>>()
            val combinedRows = mutableListOf<Map<String, String>>()

            for (row in customerRows) {
                val cid = row[idCol].orEmpty()
                val cname = row[nameCol].orEmpty()
                val cphone = row[phoneCol].orEmpty()
                if (cid.isNotBlank()) custLookup[cid] = cname to cphone
                val enriched = LinkedHashMap<String, String>(row)
                if (cname.isNotBlank()) enriched["__resolved_name"] = cname
                if (cphone.isNotBlank()) enriched["__resolved_phone"] = cphone
                combinedRows.add(enriched)
            }

            fun appendChildTable(profile: SqliteTableProfile, forcedType: String) {
                val (_, childRows) = readTable(inspection.tempFile, profile.name).getOrNull() ?: return
                val colNames = profile.columns.map { it.name }
                val fkCol = profile.foreignKeys.firstOrNull { it.targetTable.equals(custProfile.name, ignoreCase = true) }?.fromColumn
                    ?: findBestCol(colNames, listOf("customer_id", "client_id", "cust_id", "account_id", "رقم_العميل"))
                val amtCol = findBestCol(colNames, listOf("amount", "total", "value", "debt_amount", "paid_amount", "المبلغ", "القيمة"))
                val dateCol = findBestCol(colNames, listOf("date", "date_millis", "created_at", "tx_date", "due_date", "التاريخ"))
                val descCol = findBestCol(colNames, listOf("description", "desc", "details", "notes", "البيان", "الوصف", "ملاحظات"))
                val refCol = findBestCol(colNames, listOf("reference", "ref", "reference_number", "receipt_no", "المرجع"))
                val currCol = findBestCol(colNames, listOf("currency_code", "currency", "curr", "العملة"))

                for (r in childRows) {
                    val fkVal = r[fkCol].orEmpty()
                    val (cName, cPhone) = custLookup[fkVal] ?: ("" to "")
                    if (cName.isBlank()) continue
                    combinedRows.add(
                        linkedMapOf(
                            "customer_name" to cName,
                            "phone" to cPhone,
                            "amount" to r[amtCol].orEmpty(),
                            "transaction_type" to forcedType,
                            "date" to r[dateCol].orEmpty(),
                            "description" to r[descCol].orEmpty().ifBlank { "$forcedType (${profile.name})" },
                            "reference_number" to r[refCol].orEmpty(),
                            "currency_code" to r[currCol].orEmpty()
                        )
                    )
                }
            }

            inspection.debtTables.forEach { appendChildTable(it, "DEBT") }
            inspection.paymentTables.forEach { appendChildTable(it, "PAYMENT") }
            inspection.transactionTables.forEach { profile ->
                val (_, txRows) = readTable(inspection.tempFile, profile.name).getOrNull() ?: return@forEach
                val colNames = profile.columns.map { it.name }
                val fkCol = profile.foreignKeys.firstOrNull { it.targetTable.equals(custProfile.name, ignoreCase = true) }?.fromColumn
                    ?: findBestCol(colNames, listOf("customer_id", "client_id", "cust_id"))
                val amtCol = findBestCol(colNames, listOf("amount", "value", "المبلغ"))
                val typeCol = findBestCol(colNames, listOf("type", "transaction_type", "kind", "النوع"))
                val dateCol = findBestCol(colNames, listOf("date", "date_millis", "created_at", "التاريخ"))
                val descCol = findBestCol(colNames, listOf("description", "notes", "البيان"))
                val refCol = findBestCol(colNames, listOf("reference", "reference_number", "المرجع"))
                val currCol = findBestCol(colNames, listOf("currency_code", "currency", "curr", "العملة"))
                for (r in txRows) {
                    val (cName, cPhone) = custLookup[r[fkCol].orEmpty()] ?: ("" to "")
                    if (cName.isBlank()) continue
                    combinedRows.add(
                        linkedMapOf(
                            "customer_name" to cName,
                            "phone" to cPhone,
                            "amount" to r[amtCol].orEmpty(),
                            "transaction_type" to r[typeCol].orEmpty().ifBlank { "DEBT" },
                            "date" to r[dateCol].orEmpty(),
                            "description" to r[descCol].orEmpty(),
                            "reference_number" to r[refCol].orEmpty(),
                            "currency_code" to r[currCol].orEmpty()
                        )
                    )
                }
            }

            val finalCols = linkedSetOf<String>().apply {
                combinedRows.forEach { addAll(it.keys) }
            }.toList()

            Result.success(finalCols to combinedRows)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readCursorRows(sqlite: SQLiteDatabase, escapedTable: String, limit: Int): List<Map<String, String>> {
        val rows = mutableListOf<Map<String, String>>()
        sqlite.rawQuery("SELECT * FROM \"$escapedTable\" LIMIT $limit", null).use { dataCursor ->
            while (dataCursor.moveToNext()) {
                val rowMap = linkedMapOf<String, String>()
                for (i in 0 until dataCursor.columnCount) {
                    val colName = dataCursor.getColumnName(i)
                    val value = when (dataCursor.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> ""
                        Cursor.FIELD_TYPE_INTEGER -> dataCursor.getLong(i).toString()
                        Cursor.FIELD_TYPE_FLOAT -> dataCursor.getDouble(i).toString()
                        Cursor.FIELD_TYPE_STRING -> dataCursor.getString(i).orEmpty()
                        Cursor.FIELD_TYPE_BLOB -> ""
                        else -> ""
                    }
                    rowMap[colName] = value
                }
                rows.add(rowMap)
            }
        }
        return rows
    }

    private fun findBestCol(columns: List<String>, candidates: List<String>): String {
        val lower = columns.associateBy { it.lowercase() }
        for (c in candidates) {
            lower[c]?.let { return it }
        }
        for (c in candidates) {
            lower.entries.firstOrNull { it.key.contains(c) }?.let { return it.value }
        }
        return ""
    }

    companion object {
        fun identifyTableRole(
            tableName: String,
            columns: List<SqliteColumnInfo>,
            foreignKeys: List<SqliteForeignKeyInfo>
        ): Pair<SqliteTableRole, String> {
            val tLower = tableName.lowercase()
            val cNames = columns.map { it.name.lowercase() }

            val hasName = cNames.any { it.contains("name") || it.contains("اسم") || it.contains("client") || it.contains("customer") }
            val hasPhone = cNames.any { it.contains("phone") || it.contains("mobile") || it.contains("tel") || it.contains("هاتف") || it.contains("جوال") }
            val hasAmount = cNames.any { it.contains("amount") || it.contains("total") || it.contains("مبلغ") || it.contains("balance") || it.contains("رصيد") }
            val hasCustFk = foreignKeys.any { it.targetTable.lowercase().contains("cust") || it.targetTable.lowercase().contains("client") } ||
                cNames.any { it in setOf("customer_id", "customerid", "client_id", "clientid", "cust_id") }

            return when {
                tLower.contains("debt") || tLower.contains("loan") || tLower.contains("credit_sale") || tLower.contains("دين") || tLower.contains("ديون") ->
                    SqliteTableRole.DEBTS to "Table/columns match debt records"
                tLower.contains("payment") || tLower.contains("receipt") || tLower.contains("pay") || tLower.contains("سداد") || tLower.contains("دفع") || tLower.contains("قبض") ->
                    SqliteTableRole.PAYMENTS to "Table/columns match payment records"
                tLower.contains("transaction") || tLower.contains("ledger") || tLower.contains("entry") || tLower.contains("حرك") || tLower.contains("معامل") ->
                    SqliteTableRole.TRANSACTIONS to "Table matches ledger transactions"
                tLower.contains("invoice") || tLower.contains("bill") || tLower.contains("فاتور") ->
                    SqliteTableRole.INVOICES to "Table matches invoices"
                tLower.contains("transfer") || tLower.contains("remit") || tLower.contains("حوال") ->
                    SqliteTableRole.TRANSFERS to "Table matches money transfers"
                tLower.contains("customer") || tLower.contains("client") || tLower.contains("account") || tLower.contains("عميل") || tLower.contains("عملاء") || tLower.contains("زبون") || (hasName && hasPhone && !hasCustFk) ->
                    SqliteTableRole.CUSTOMERS to "Contains customer name & phone columns"
                hasCustFk && hasAmount && cNames.any { it.contains("method") || it.contains("paid") } ->
                    SqliteTableRole.PAYMENTS to "References customer + payment method/amount"
                hasCustFk && hasAmount && cNames.any { it.contains("due") } ->
                    SqliteTableRole.DEBTS to "References customer + amount + due date"
                hasCustFk && hasAmount ->
                    SqliteTableRole.TRANSACTIONS to "References customer + financial amount"
                else ->
                    SqliteTableRole.OTHER to "General table (${columns.size} columns)"
            }
        }
    }
}
