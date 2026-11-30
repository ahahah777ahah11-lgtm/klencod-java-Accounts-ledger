package com.example.importexport

import android.content.Context
import android.net.Uri
import android.util.Xml
import jxl.Workbook
import jxl.WorkbookSettings
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class TabularParseResult(
    val fileName: String,
    val fileType: String, // CSV, XLSX, XLS, JSON, PDF, OCR
    val columns: List<String>,
    val rows: List<Map<String, String>>,
    val availableSections: List<String> = emptyList(),
    val selectedSection: String = "",
    val rawText: String = "",
    val rawBytes: ByteArray? = null,
    val fileSha256: String = ""
)

class TabularCodec(private val context: Context) {

    fun parseUri(uri: Uri, fileName: String, selectedSection: String? = null): Result<TabularParseResult> {
        val lower = fileName.lowercase()
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return Result.failure(IllegalStateException("Unable to read selected file"))
        return parseBytes(bytes, fileName, lower, selectedSection)
    }

    fun parseBytes(
        bytes: ByteArray,
        fileName: String,
        lowerName: String = fileName.lowercase(),
        selectedSection: String? = null
    ): Result<TabularParseResult> {
        return try {
            when {
                lowerName.endsWith(".xlsx") -> parseXlsx(bytes, fileName, selectedSection)
                lowerName.endsWith(".xls") -> parseXls(bytes, fileName, selectedSection)
                lowerName.endsWith(".json") -> parseJson(bytes, fileName, selectedSection)
                lowerName.endsWith(".csv") || lowerName.endsWith(".tsv") || lowerName.endsWith(".txt") || !lowerName.contains('.') ->
                    parseCsv(bytes, fileName)
                else -> Result.failure(IllegalArgumentException("Unsupported tabular file format: $fileName"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseJson(bytes: ByteArray, fileName: String, selectedSection: String? = null): Result<TabularParseResult> {
        val text = decodeArabicFriendlyBytes(bytes).trim()
        if (text.isBlank()) return Result.failure(IllegalArgumentException("JSON file is empty"))

        val root = JSONTokener(text).nextValue()
        val arrayEntries = linkedMapOf<String, JSONArray>()

        when (root) {
            is JSONArray -> arrayEntries["records"] = root
            is JSONObject -> {
                collectJsonArraysRecursive(prefix = "", value = root, out = arrayEntries)
                if (arrayEntries.isEmpty()) {
                    // Single record object
                    arrayEntries["record"] = JSONArray().apply { put(root) }
                }
            }
            else -> return Result.failure(IllegalArgumentException("Unsupported JSON root structure"))
        }

        val sections = arrayEntries.keys.toList()
        val activeSection = selectedSection?.takeIf { arrayEntries.containsKey(it) }
            ?: sections.firstOrNull { it.lowercase().contains("customer") || it.lowercase().contains("client") }
            ?: sections.first()
        val targetArray = arrayEntries.getValue(activeSection)

        val rows = mutableListOf<Map<String, String>>()
        val columnSet = linkedSetOf<String>()

        for (i in 0 until targetArray.length()) {
            val item = targetArray.opt(i)
            val rowMap = linkedMapOf<String, String>()
            when (item) {
                is JSONObject -> {
                    flattenJsonObject(prefix = "", obj = item, out = rowMap)
                }
                else -> {
                    rowMap["value"] = item?.toString().orEmpty()
                }
            }
            if (rowMap.isNotEmpty()) {
                columnSet.addAll(rowMap.keys)
                rows.add(rowMap)
            }
        }

        if (columnSet.isEmpty() || rows.isEmpty()) {
            return Result.failure(IllegalArgumentException("No tabular records found in JSON section '$activeSection'"))
        }

        val columns = columnSet.toList()
        val normalizedRows = rows.map { row ->
            linkedMapOf<String, String>().apply {
                for (c in columns) put(c, row[c].orEmpty())
            }
        }
        return Result.success(
            TabularParseResult(
                fileName = fileName,
                fileType = "JSON",
                columns = columns,
                rows = normalizedRows,
                availableSections = sections,
                selectedSection = activeSection,
                rawBytes = bytes,
                fileSha256 = sha256Hex(bytes)
            )
        )
    }

    private fun collectJsonArraysRecursive(
        prefix: String,
        value: Any?,
        out: MutableMap<String, JSONArray>
    ) {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val path = if (prefix.isBlank()) k else "$prefix.$k"
                    val child = value.opt(k)
                    if (child is JSONArray && child.length() > 0) {
                        out[path] = child
                    } else if (child is JSONObject) {
                        collectJsonArraysRecursive(path, child, out)
                    }
                }
            }
            is JSONArray -> {
                val key = prefix.ifBlank { "records" }
                if (value.length() > 0) out[key] = value
            }
        }
    }

    private fun flattenJsonObject(prefix: String, obj: JSONObject, out: MutableMap<String, String>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val fullKey = if (prefix.isBlank()) k else "$prefix.$k"
            val valObj = obj.opt(k)
            when (valObj) {
                null, JSONObject.NULL -> out[fullKey] = ""
                is JSONObject -> flattenJsonObject(fullKey, valObj, out)
                is JSONArray -> out[fullKey] = valObj.toString()
                else -> out[fullKey] = valObj.toString().trim()
            }
        }
    }

    fun parseCsv(bytes: ByteArray, fileName: String): Result<TabularParseResult> {
        val text = decodeArabicFriendlyBytes(bytes)
        val lines = splitCsvRecords(text)
        if (lines.isEmpty()) {
            return Result.failure(IllegalArgumentException("CSV file is empty"))
        }
        val delimiter = detectDelimiter(lines.first())
        val header = parseCsvRow(lines.first(), delimiter).mapIndexed { idx, col ->
            col.trim().ifBlank { "Column_${idx + 1}" }
        }
        if (header.isEmpty()) {
            return Result.failure(IllegalArgumentException("CSV header row is missing"))
        }
        val rows = mutableListOf<Map<String, String>>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.isBlank()) continue
            val values = parseCsvRow(line, delimiter)
            if (values.all { it.isBlank() }) continue
            val map = linkedMapOf<String, String>()
            for (c in header.indices) {
                map[header[c]] = values.getOrNull(c)?.trim().orEmpty()
            }
            rows.add(map)
        }
        return Result.success(
            TabularParseResult(
                fileName = fileName,
                fileType = "CSV",
                columns = header,
                rows = rows,
                rawBytes = bytes,
                fileSha256 = sha256Hex(bytes)
            )
        )
    }

    fun parseXlsx(bytes: ByteArray, fileName: String, selectedSheet: String? = null): Result<TabularParseResult> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry: ZipEntry? = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val sharedStringsBytes = entries["xl/sharedStrings.xml"]
        val sharedStrings = if (sharedStringsBytes != null) parseSharedStrings(sharedStringsBytes) else emptyList()

        // Sort sheet1.xml, sheet2.xml, ..., sheet10.xml numerically rather than lexicographically
        val sheetEntries = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sortedBy { name ->
                Regex("""sheet(\d+)\.xml""").find(name)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
            }
        if (sheetEntries.isEmpty()) {
            return Result.failure(IllegalArgumentException("Invalid XLSX file: no worksheet found"))
        }

        val sheetEntryName = selectedSheet?.takeIf { sheetEntries.contains(it) } ?: sheetEntries.first()
        val matrix = parseXlsxSheet(entries.getValue(sheetEntryName), sharedStrings)
        if (matrix.isEmpty()) {
            return Result.failure(IllegalArgumentException("XLSX worksheet is empty"))
        }
        val header = matrix.first().mapIndexed { idx, h -> h.trim().ifBlank { "Column_${idx + 1}" } }
        val rows = matrix.drop(1)
            .filter { r -> r.any { it.isNotBlank() } }
            .map { r ->
                val map = linkedMapOf<String, String>()
                for (i in header.indices) {
                    map[header[i]] = r.getOrNull(i)?.trim().orEmpty()
                }
                map
            }
        return Result.success(
            TabularParseResult(
                fileName = fileName,
                fileType = "XLSX",
                columns = header,
                rows = rows,
                availableSections = sheetEntries,
                selectedSection = sheetEntryName,
                rawBytes = bytes,
                fileSha256 = sha256Hex(bytes)
            )
        )
    }

    fun parseXls(bytes: ByteArray, fileName: String, selectedSheet: String? = null): Result<TabularParseResult> {
        val settings = WorkbookSettings().apply {
            encoding = "Cp1256"
            setSuppressWarnings(true)
        }
        val workbook = Workbook.getWorkbook(ByteArrayInputStream(bytes), settings)
        try {
            if (workbook.numberOfSheets == 0) {
                return Result.failure(IllegalArgumentException("XLS workbook has no sheets"))
            }
            val sheetNames = workbook.sheetNames.toList()
            val sheet = selectedSheet?.let { name ->
                val idx = sheetNames.indexOf(name)
                if (idx >= 0) workbook.getSheet(idx) else null
            } ?: workbook.getSheet(0)
            if (sheet.rows == 0) {
                return Result.failure(IllegalArgumentException("XLS sheet is empty"))
            }
            val header = (0 until sheet.columns).map { col ->
                sheet.getCell(col, 0).contents.trim().ifBlank { "Column_${col + 1}" }
            }
            val rows = mutableListOf<Map<String, String>>()
            for (r in 1 until sheet.rows) {
                val map = linkedMapOf<String, String>()
                var hasData = false
                for (c in 0 until sheet.columns) {
                    val v = sheet.getCell(c, r).contents.trim()
                    if (v.isNotBlank()) hasData = true
                    map[header[c]] = v
                }
                if (hasData) rows.add(map)
            }
            return Result.success(
                TabularParseResult(
                    fileName = fileName,
                    fileType = "XLS",
                    columns = header,
                    rows = rows,
                    availableSections = sheetNames,
                    selectedSection = sheet.name,
                    rawBytes = bytes,
                    fileSha256 = sha256Hex(bytes)
                )
            )
        } finally {
            workbook.close()
        }
    }

    fun writeCsv(output: OutputStream, headers: List<String>, rows: List<List<String>>) {
        output.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val sb = StringBuilder()
        sb.append(headers.joinToString(",") { escapeCsvCell(it) }).append("\r\n")
        for (row in rows) {
            sb.append(row.joinToString(",") { escapeCsvCell(it) }).append("\r\n")
        }
        output.write(sb.toString().toByteArray(Charsets.UTF_8))
        output.flush()
    }

    fun writeXlsx(output: OutputStream, sheetName: String, headers: List<String>, rows: List<List<String>>) {
        val allRows = listOf(headers) + rows
        ZipOutputStream(output).use { zos ->
            fun addEntry(name: String, xml: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(xml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            addEntry(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
            )
            addEntry(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            addEntry(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""
            )
            val safeSheet = escapeXml(sheetName.take(30).ifBlank { "Report" })
            addEntry(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="$safeSheet" sheetId="1" r:id="rId1"/></sheets>
</workbook>"""
            )
            val sheetXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
                allRows.forEachIndexed { rIdx, row ->
                    val rowNum = rIdx + 1
                    append("""<row r="$rowNum">""")
                    row.forEachIndexed { cIdx, cellVal ->
                        val ref = "${colIndexToLetters(cIdx)}$rowNum"
                        val num = if (rIdx > 0) cellVal.toDoubleOrNull() else null
                        if (num != null && !cellVal.startsWith("0") && !cellVal.startsWith("+")) {
                            append("""<c r="$ref"><v>$num</v></c>""")
                        } else {
                            append("""<c r="$ref" t="inlineStr"><is><t>${escapeXml(cellVal)}</t></is></c>""")
                        }
                    }
                    append("</row>")
                }
                append("</sheetData></worksheet>")
            }
            addEntry("xl/worksheets/sheet1.xml", sheetXml)
        }
    }

    private fun decodeArabicFriendlyBytes(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        return if (utf8.contains('\uFFFD')) {
            try {
                String(bytes, Charset.forName("windows-1256"))
            } catch (_: Exception) {
                utf8
            }
        } else {
            utf8
        }
    }

    private fun detectDelimiter(headerLine: String): Char {
        val candidates = listOf(',', ';', '\t')
        return candidates.maxByOrNull { delim -> headerLine.count { it == delim } } ?: ','
    }

    private fun splitCsvRecords(text: String): List<String> {
        val records = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '"') {
                inQuotes = !inQuotes
                current.append(ch)
            } else if ((ch == '\n' || ch == '\r') && !inQuotes) {
                if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                records.add(current.toString())
                current.clear()
            } else {
                current.append(ch)
            }
            i++
        }
        if (current.isNotEmpty()) records.add(current.toString())
        return records
    }

    private fun parseCsvRow(line: String, delimiter: Char): List<String> {
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '"') {
                if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i++
                } else {
                    inQuotes = !inQuotes
                }
            } else if (ch == delimiter && !inQuotes) {
                cells.add(current.toString())
                current.clear()
            } else {
                current.append(ch)
            }
            i++
        }
        cells.add(current.toString())
        return cells
    }

    private fun escapeCsvCell(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var inSi = false
        var inT = false
        val sb = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "si" -> { inSi = true; sb.clear() }
                        "t" -> if (inSi) inT = true
                    }
                }
                XmlPullParser.TEXT -> if (inSi && inT) sb.append(parser.text)
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "t" -> inT = false
                        "si" -> { inSi = false; strings.add(sb.toString()) }
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseXlsxSheet(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var currentRow = mutableMapOf<Int, String>()
        var currentColIdx = 0
        var cellType = ""
        var inV = false
        var inT = false
        val valueBuilder = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableMapOf()
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r") ?: ""
                            currentColIdx = parseColIndex(ref)
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            valueBuilder.clear()
                        }
                        "v" -> inV = true
                        "t" -> inT = true
                    }
                }
                XmlPullParser.TEXT -> if (inV || inT) valueBuilder.append(parser.text)
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v" -> inV = false
                        "t" -> inT = false
                        "c" -> {
                            val raw = valueBuilder.toString()
                            val decoded = when (cellType) {
                                "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                "b" -> if (raw == "1") "TRUE" else "FALSE"
                                else -> raw
                            }
                            currentRow[currentColIdx] = decoded
                        }
                        "row" -> {
                            val maxCol = currentRow.keys.maxOrNull() ?: -1
                            if (maxCol >= 0) {
                                rows.add((0..maxCol).map { idx -> currentRow[idx].orEmpty() })
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseColIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch.isLetter()) {
                col = col * 26 + (ch.uppercaseChar().code - 'A'.code + 1)
            } else break
        }
        return (col - 1).coerceAtLeast(0)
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

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
