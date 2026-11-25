package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.importexport.ImportFieldKeys
import com.example.models.ParsedImportRow
import com.example.models.SqliteTableProfile
import com.example.models.SqliteTableRole
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

data class AiMappingSuggestion(
    val detectedRole: SqliteTableRole?,
    val reasoning: String,
    val mapping: Map<String, String>
)

data class AiRowCorrection(
    val rowIndex: Int,
    val customerName: String = "",
    val phone: String = "",
    val openingBalance: Double? = null,
    val totalDebt: Double? = null,
    val totalPayments: Double? = null,
    val amount: Double? = null,
    val transactionType: String = "",
    val dateIso: String = "",
    val dueDateIso: String = "",
    val description: String = "",
    val notes: String = "",
    val fixNote: String = ""
)

class AiImportAssistant {

    private val mappingSchema = Schema.obj(
        properties = mapOf(
            "detectedRole" to Schema.enumeration(
                values = listOf("CUSTOMERS", "DEBTS", "PAYMENTS", "TRANSACTIONS", "INVOICES", "TRANSFERS", "OTHER"),
                description = "Semantic ledger role of the table or dataset"
            ),
            "reasoning" to Schema.string(description = "Brief explanation of the detected table role and mapping"),
            "mappings" to Schema.array(
                description = "Mapped pairs between target ledger field and source column name",
                items = Schema.obj(
                    properties = mapOf(
                        "targetField" to Schema.enumeration(
                            values = ImportFieldKeys.allTargetFields,
                            description = "Target Smart Ledger field key"
                        ),
                        "sourceColumn" to Schema.string(description = "Exact source column name from input columns")
                    )
                )
            )
        ),
        optionalProperties = listOf("reasoning")
    )

    private val correctionSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Summary of corrections applied"),
            "corrections" to Schema.array(
                description = "Cleaned and corrected import records",
                items = Schema.obj(
                    properties = mapOf(
                        "rowIndex" to Schema.integer(description = "1-based rowIndex from input"),
                        "customerName" to Schema.string(description = "Cleaned customer full name"),
                        "phone" to Schema.string(description = "Normalized phone digits, preserving leading zero or country +"),
                        "openingBalance" to Schema.double(description = "Numeric opening balance or 0", nullable = true),
                        "totalDebt" to Schema.double(description = "Numeric total debt or 0", nullable = true),
                        "totalPayments" to Schema.double(description = "Numeric total payments or 0", nullable = true),
                        "amount" to Schema.double(description = "Numeric single transaction amount or 0", nullable = true),
                        "transactionType" to Schema.string(description = "DEBT or PAYMENT or empty"),
                        "dateIso" to Schema.string(description = "Normalized date in yyyy-MM-dd format if present"),
                        "dueDateIso" to Schema.string(description = "Normalized due date in yyyy-MM-dd format if present"),
                        "description" to Schema.string(description = "Clean transaction description"),
                        "notes" to Schema.string(description = "Any leftover remarks"),
                        "fixNote" to Schema.string(description = "Short explanation of what was fixed")
                    ),
                    optionalProperties = listOf(
                        "openingBalance", "totalDebt", "totalPayments", "amount",
                        "transactionType", "dateIso", "dueDateIso", "description", "notes"
                    )
                )
            )
        )
    )

    private val documentExtractSchema = Schema.obj(
        properties = mapOf(
            "documentSummary" to Schema.string(description = "Brief description of extracted financial document"),
            "records" to Schema.array(
                description = "Structured customer and financial ledger rows extracted from the document",
                items = Schema.obj(
                    properties = mapOf(
                        "customerName" to Schema.string(description = "Customer or account holder name"),
                        "phone" to Schema.string(description = "Phone or mobile number if shown"),
                        "openingBalance" to Schema.string(description = "Numeric opening/previous balance or empty"),
                        "totalDebt" to Schema.string(description = "Numeric total debt or debit or empty"),
                        "totalPayments" to Schema.string(description = "Numeric total payments or credit or empty"),
                        "amount" to Schema.string(description = "Numeric transaction amount or empty"),
                        "transactionType" to Schema.string(description = "DEBT or PAYMENT if clear"),
                        "date" to Schema.string(description = "Transaction or statement date in yyyy-MM-dd"),
                        "dueDate" to Schema.string(description = "Payment due date in yyyy-MM-dd if shown"),
                        "description" to Schema.string(description = "Invoice, item, or statement description"),
                        "referenceNumber" to Schema.string(description = "Receipt or invoice number if shown"),
                        "notes" to Schema.string(description = "Additional notes")
                    ),
                    optionalProperties = listOf(
                        "phone", "openingBalance", "totalDebt", "totalPayments", "amount",
                        "transactionType", "date", "dueDate", "description", "referenceNumber", "notes"
                    )
                )
            )
        )
    )

    private val mappingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = mappingSchema
            }
        )
    }

    private val correctionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = correctionSchema
            }
        )
    }

    private val documentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = documentExtractSchema
            }
        )
    }

    suspend fun classifyAndSuggestMapping(
        fileName: String,
        tableName: String,
        columns: List<String>,
        sampleRows: List<Map<String, String>>,
        sqliteProfiles: List<SqliteTableProfile> = emptyList()
    ): Result<AiMappingSuggestion> {
        return try {
            val schemaDescription = JSONObject().apply {
                put("fileName", fileName)
                put("selectedTable", tableName)
                put("columns", JSONArray(columns))
                put("sampleRows", JSONArray(sampleRows.take(5).map { JSONObject(it) }))
                if (sqliteProfiles.isNotEmpty()) {
                    put(
                        "databaseTables",
                        JSONArray(
                            sqliteProfiles.map { prof ->
                                JSONObject().apply {
                                    put("name", prof.name)
                                    put("rowCount", prof.rowCount)
                                    put("heuristicRole", prof.role.name)
                                    put("columns", JSONArray(prof.columns.map { "${it.name}:${it.type}" }))
                                }
                            }
                        )
                    )
                }
            }

            val prompt = """
                You are an accounting data import assistant for a bilingual Arabic/English customer debt & payment ledger app.
                Analyze the provided dataset columns and sample rows, identify the semantic table role, and map the source columns to the best matching target fields.
                Allowed targetField values: ${ImportFieldKeys.allTargetFields.joinToString(", ")}.
                Only return sourceColumn names that EXACTLY exist in the provided columns array. Do not map two different targetFields to the same column unless genuinely necessary.
                Input schema and samples:
                $schemaDescription
            """.trimIndent()

            val response = withTimeout(60_000L) {
                mappingModel.generateContent(prompt)
            }
            val jsonText = response.text
                ?: return Result.failure(IllegalStateException("Gemini returned an empty response for mapping"))

            val json = JSONObject(jsonText)
            val roleStr = json.optString("detectedRole", "OTHER")
            val role = runCatching { SqliteTableRole.valueOf(roleStr) }.getOrNull()
            val reasoning = json.optString("reasoning", "")
            val validColSet = columns.toSet()
            val mapOut = linkedMapOf<String, String>()
            val mappingsArr = json.optJSONArray("mappings") ?: JSONArray()
            for (i in 0 until mappingsArr.length()) {
                val item = mappingsArr.optJSONObject(i) ?: continue
                val target = item.optString("targetField")
                val source = item.optString("sourceColumn")
                if (target in ImportFieldKeys.allTargetFields && source in validColSet) {
                    mapOut[target] = source
                }
            }
            Result.success(AiMappingSuggestion(role, reasoning, mapOut))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI mapping timed out", e)
            Result.failure(IllegalStateException("AI column mapping timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI mapping failed", e)
            Result.failure(e)
        }
    }

    suspend fun correctMalformedRows(
        rowsToFix: List<ParsedImportRow>,
        rawRows: List<Map<String, String>>
    ): Result<Pair<String, List<AiRowCorrection>>> {
        if (rowsToFix.isEmpty()) {
            return Result.success("No problematic rows found" to emptyList())
        }
        return try {
            val targetBatch = rowsToFix.take(50)
            val payload = JSONArray()
            for (row in targetBatch) {
                val raw = rawRows.getOrNull(row.rowIndex - 1).orEmpty()
                payload.put(
                    JSONObject().apply {
                        put("rowIndex", row.rowIndex)
                        put("currentError", row.validationError)
                        put("customerName", row.customerName)
                        put("phone", row.phone)
                        put("openingBalance", row.openingBalance)
                        put("totalDebt", row.totalDebt)
                        put("totalPayments", row.totalPayments)
                        put("amount", row.amount)
                        put("transactionType", row.transactionType)
                        put("description", row.description)
                        put("notes", row.notes)
                        put("rawCells", JSONObject(raw))
                    }
                )
            }

            val prompt = """
                You are an expert financial data cleaner for an Arabic/English customer ledger.
                Fix the following problematic import rows using both the parsed values and rawCells:
                - Extract separated customer name & phone if they were merged in one cell.
                - Convert Arabic-Indic digits (٠١٢٣٤٥٦٧٨٩) to ASCII digits.
                - Clean currency words (SAR, YER, USD, ريال, ر.س) out of numeric fields.
                - Normalize dates to yyyy-MM-dd where recognizable.
                - If a row represents a debt or payment transaction with only an amount or balance, preserve clean values.
                - Keep rowIndex identical to input.
                Rows to fix:
                $payload
            """.trimIndent()

            val response = withTimeout(60_000L) {
                correctionModel.generateContent(prompt)
            }
            val jsonText = response.text
                ?: return Result.failure(IllegalStateException("Gemini returned an empty response for error correction"))

            val json = JSONObject(jsonText)
            val summary = json.optString("summary", "AI cleanup completed")
            val corrArr = json.optJSONArray("corrections") ?: JSONArray()
            val list = mutableListOf<AiRowCorrection>()
            for (i in 0 until corrArr.length()) {
                val obj = corrArr.optJSONObject(i) ?: continue
                fun optNullableDouble(key: String): Double? {
                    if (!obj.has(key) || obj.isNull(key)) return null
                    return obj.optDouble(key).takeIf { !it.isNaN() }
                }
                list.add(
                    AiRowCorrection(
                        rowIndex = obj.optInt("rowIndex"),
                        customerName = obj.optString("customerName", ""),
                        phone = obj.optString("phone", ""),
                        openingBalance = optNullableDouble("openingBalance"),
                        totalDebt = optNullableDouble("totalDebt"),
                        totalPayments = optNullableDouble("totalPayments"),
                        amount = optNullableDouble("amount"),
                        transactionType = obj.optString("transactionType", ""),
                        dateIso = obj.optString("dateIso", ""),
                        dueDateIso = obj.optString("dueDateIso", ""),
                        description = obj.optString("description", ""),
                        notes = obj.optString("notes", ""),
                        fixNote = obj.optString("fixNote", "AI auto-corrected")
                    )
                )
            }
            Result.success(summary to list)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI row correction timed out", e)
            Result.failure(IllegalStateException("AI error correction timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI row correction failed", e)
            Result.failure(e)
        }
    }

    suspend fun structureDocumentWithAi(
        fileName: String,
        fileType: String,
        rawText: String,
        previewBitmap: Bitmap? = null
    ): Result<Pair<String, Pair<List<String>, List<Map<String, String>>>>> {
        return try {
            val promptText = """
                You are an accounting OCR & PDF document parser for a bilingual Arabic/English customer debt and payment ledger.
                Extract all customer account records, debts, payments, opening balances, phones, dates, and references from the $fileType file named '$fileName'.
                Normalize Arabic-Indic digits (٠١٢٣...) into ASCII digits, keep numeric amounts clean without currency text, and use yyyy-MM-dd for dates.
                Extracted text from document / ML Kit OCR:
                ${rawText.take(16_000)}
            """.trimIndent()

            val response = withTimeout(60_000L) {
                if (previewBitmap != null) {
                    val safeBitmap = downscaleIfNeeded(previewBitmap, 1024)
                    documentModel.generateContent(
                        content {
                            image(safeBitmap)
                            text(promptText)
                        }
                    )
                } else {
                    documentModel.generateContent(promptText)
                }
            }

            val jsonText = response.text
                ?: return Result.failure(IllegalStateException("Gemini returned an empty response while structuring $fileType"))

            val json = JSONObject(jsonText)
            val summary = json.optString("documentSummary", "AI structured $fileType document")
            val recordsArr = json.optJSONArray("records") ?: JSONArray()
            val columns = listOf(
                "customer_name", "phone", "opening_balance", "total_debt",
                "total_payments", "amount", "transaction_type", "date",
                "due_date", "description", "reference_number", "notes"
            )
            val rows = mutableListOf<Map<String, String>>()
            for (i in 0 until recordsArr.length()) {
                val obj = recordsArr.optJSONObject(i) ?: continue
                val map = linkedMapOf(
                    "customer_name" to obj.optString("customerName", ""),
                    "phone" to obj.optString("phone", ""),
                    "opening_balance" to obj.optString("openingBalance", ""),
                    "total_debt" to obj.optString("totalDebt", ""),
                    "total_payments" to obj.optString("totalPayments", ""),
                    "amount" to obj.optString("amount", ""),
                    "transaction_type" to obj.optString("transactionType", ""),
                    "date" to obj.optString("date", ""),
                    "due_date" to obj.optString("dueDate", ""),
                    "description" to obj.optString("description", ""),
                    "reference_number" to obj.optString("referenceNumber", ""),
                    "notes" to obj.optString("notes", "")
                )
                if (map.values.any { it.isNotBlank() }) {
                    rows.add(map)
                }
            }
            if (rows.isEmpty()) {
                return Result.failure(IllegalStateException("AI could not find any structured ledger records in $fileName"))
            }
            Result.success(summary to (columns to rows))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI document structuring timed out", e)
            Result.failure(IllegalStateException("AI document analysis timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI document structuring failed", e)
            Result.failure(e)
        }
    }

    private fun downscaleIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bmp.width, bmp.height)
        if (maxSide <= maxDim) return bmp
        val scale = maxDim.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * scale).toInt().coerceAtLeast(1),
            (bmp.height * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    companion object {
        private const val TAG = "AiImportAssistant"
        private const val MODEL_NAME = "gemini-3.8-flash"
    }
}
