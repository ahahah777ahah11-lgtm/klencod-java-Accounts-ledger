package com.example.importexport

import com.example.models.ProductEntity
import com.example.utils.Formatters
import java.io.OutputStream

object ItemFieldKeys {
    const val NAME = "name"
    const val SKU = "sku"
    const val BARCODE = "barcode"
    const val CATEGORY = "category"
    const val UNIT = "unit"
    const val COST_PRICE = "costPrice"
    const val SELL_PRICE = "sellPrice"
    const val STOCK_QTY = "stockQuantity"
    const val MIN_STOCK = "minStockAlert"
    const val SUPPLIER_NAME = "supplierName"
    const val NOTES = "notes"

    val allFields: List<String> = listOf(
        NAME,
        SKU,
        BARCODE,
        CATEGORY,
        UNIT,
        COST_PRICE,
        SELL_PRICE,
        STOCK_QTY,
        MIN_STOCK,
        SUPPLIER_NAME,
        NOTES
    )
}

data class ParsedItemRow(
    val rowIndex: Int,
    val name: String,
    val sku: String = "",
    val barcode: String = "",
    val category: String = "General",
    val unit: String = "PCS",
    val costPrice: Double = 0.0,
    val sellPrice: Double = 0.0,
    val stockQuantity: Double = 0.0,
    val minStockAlert: Double = 5.0,
    val supplierName: String = "",
    val notes: String = "",
    val isValid: Boolean = true,
    val validationError: String = "",
    val isDuplicate: Boolean = false,
    val existingProductId: Long? = null,
    val duplicateReason: String = ""
)

data class ItemsImportPreview(
    val fileName: String,
    val fileType: String,
    val availableSheets: List<String> = emptyList(),
    val selectedSheet: String = "",
    val columns: List<String>,
    val rawRows: List<Map<String, String>>,
    val columnMapping: Map<String, String>,
    val parsedRows: List<ParsedItemRow>,
    val validCount: Int,
    val duplicateCount: Int,
    val invalidCount: Int
)

data class ItemsImportReport(
    val fileName: String,
    val fileType: String,
    val totalRows: Int,
    val importedCount: Int,
    val updatedCount: Int,
    val skippedDuplicates: Int,
    val invalidRows: Int,
    val createdSuppliers: Int,
    val success: Boolean = true,
    val errors: List<String> = emptyList()
)

class ItemsExcelImporter {

    fun autoMapColumns(columns: List<String>): Map<String, String> {
        val map = linkedMapOf<String, String>()
        val used = mutableSetOf<String>()

        fun pickFirst(targetKey: String, keywords: List<String>) {
            for (kw in keywords) {
                val found = columns.firstOrNull { col ->
                    col !in used && col.trim().equals(kw, ignoreCase = true)
                }
                if (found != null) {
                    map[targetKey] = found
                    used.add(found)
                    return
                }
            }
            for (kw in keywords) {
                val found = columns.firstOrNull { col ->
                    col !in used && col.lowercase().contains(kw.lowercase())
                }
                if (found != null) {
                    map[targetKey] = found
                    used.add(found)
                    return
                }
            }
        }

        pickFirst(
            ItemFieldKeys.NAME,
            listOf(
                "item_name", "product_name", "name", "item", "product", "title",
                "اسم الصنف", "اسم المنتج", "الصنف", "المنتج", "البيان", "الاسم"
            )
        )
        pickFirst(
            ItemFieldKeys.SKU,
            listOf("sku", "item_code", "product_code", "code", "رمز الصنف", "كود الصنف", "الكود", "الرمز")
        )
        pickFirst(
            ItemFieldKeys.BARCODE,
            listOf("barcode", "bar_code", "ean", "upc", "الباركود", "رقم الباركود")
        )
        pickFirst(
            ItemFieldKeys.CATEGORY,
            listOf("category", "group", "type", "التصنيف", "الفئة", "المجموعة")
        )
        pickFirst(
            ItemFieldKeys.UNIT,
            listOf("unit", "uom", "measure", "الوحدة", "وحدة القياس")
        )
        pickFirst(
            ItemFieldKeys.COST_PRICE,
            listOf(
                "cost_price", "cost", "purchase_price", "buy_price",
                "سعر التكلفة", "التكلفة", "سعر الشراء"
            )
        )
        pickFirst(
            ItemFieldKeys.SELL_PRICE,
            listOf(
                "sell_price", "sale_price", "unit_price", "price", "retail_price",
                "سعر البيع", "السعر", "سعر الوحدة"
            )
        )
        pickFirst(
            ItemFieldKeys.STOCK_QTY,
            listOf(
                "stock_quantity", "stock", "quantity", "qty", "opening_stock",
                "الكمية", "المخزون", "الرصيد", "الكمية الافتتاحية"
            )
        )
        pickFirst(
            ItemFieldKeys.MIN_STOCK,
            listOf("min_stock", "min_alert", "reorder", "حد التنبيه", "الحد الأدنى")
        )
        pickFirst(
            ItemFieldKeys.SUPPLIER_NAME,
            listOf("supplier_name", "supplier", "vendor", "vendor_name", "المورد", "اسم المورد", "الشركة الموردة")
        )
        pickFirst(
            ItemFieldKeys.NOTES,
            listOf("notes", "note", "remarks", "description", "ملاحظات", "وصف")
        )
        return map
    }

    fun buildPreview(
        fileName: String,
        fileType: String,
        availableSheets: List<String>,
        selectedSheet: String,
        columns: List<String>,
        rawRows: List<Map<String, String>>,
        columnMapping: Map<String, String>,
        existingProducts: List<ProductEntity>
    ): ItemsImportPreview {
        val currentSourceKey = fileName.trim().lowercase().takeIf { it.isNotBlank() }?.let {
            "ITEMS_${fileType.trim().uppercase().ifBlank { "TABULAR" }}:$it"
        }.orEmpty()
        val effectiveProducts = if (currentSourceKey.isBlank()) {
            existingProducts
        } else {
            existingProducts.filter { it.importSourceKey != currentSourceKey }
        }
        val existingBySku = effectiveProducts
            .filter { it.sku.isNotBlank() }
            .associateBy { it.sku.trim().lowercase() }
        val existingByName = effectiveProducts
            .associateBy { it.name.trim().lowercase() }

        val seenBatchKeys = mutableSetOf<String>()

        val parsed = rawRows.mapIndexed { idx, row ->
            fun read(key: String): String {
                val col = columnMapping[key] ?: return ""
                return row[col]?.trim().orEmpty()
            }

            val name = read(ItemFieldKeys.NAME)
            val sku = read(ItemFieldKeys.SKU)
            val barcode = read(ItemFieldKeys.BARCODE)
            val category = read(ItemFieldKeys.CATEGORY).ifBlank { "General" }
            val unit = read(ItemFieldKeys.UNIT).ifBlank { "PCS" }
            val supplierName = read(ItemFieldKeys.SUPPLIER_NAME)
            val notes = read(ItemFieldKeys.NOTES)

            val costRaw = read(ItemFieldKeys.COST_PRICE)
            val sellRaw = read(ItemFieldKeys.SELL_PRICE)
            val stockRaw = read(ItemFieldKeys.STOCK_QTY)
            val minRaw = read(ItemFieldKeys.MIN_STOCK)

            val costPrice = if (costRaw.isBlank()) 0.0 else Formatters.parseAmount(costRaw)
            val sellPrice = if (sellRaw.isBlank()) 0.0 else Formatters.parseAmount(sellRaw)
            val stockQty = if (stockRaw.isBlank()) 0.0 else Formatters.parseAmount(stockRaw)
            val minStock = if (minRaw.isBlank()) 5.0 else Formatters.parseAmount(minRaw)

            val errors = mutableListOf<String>()
            if (name.isBlank()) errors.add("Missing item name")
            if (costPrice == null || costPrice < 0.0) errors.add("Invalid cost price '$costRaw'")
            if (sellPrice == null || sellPrice < 0.0) errors.add("Invalid sell price '$sellRaw'")
            if (stockQty == null || stockQty < 0.0) errors.add("Invalid quantity '$stockRaw'")
            if (minStock == null || minStock < 0.0) errors.add("Invalid min stock '$minRaw'")

            val matchBySku = sku.takeIf { it.isNotBlank() }?.lowercase()?.let { existingBySku[it] }
            val matchByName = name.takeIf { it.isNotBlank() }?.lowercase()?.let { existingByName[it] }
            val matchedExisting = matchBySku ?: matchByName

            val batchKey = (sku.ifBlank { name }).trim().lowercase()
            val isBatchDup = batchKey.isNotBlank() && !seenBatchKeys.add(batchKey)

            val dupReason = when {
                matchBySku != null -> "SKU '${sku}' matches '${matchBySku.name}'"
                matchByName != null -> "Item '${name}' already exists"
                isBatchDup -> "Duplicate row in file"
                else -> ""
            }

            ParsedItemRow(
                rowIndex = idx + 1,
                name = name,
                sku = sku,
                barcode = barcode,
                category = category,
                unit = unit,
                costPrice = costPrice ?: 0.0,
                sellPrice = sellPrice ?: 0.0,
                stockQuantity = stockQty ?: 0.0,
                minStockAlert = minStock ?: 5.0,
                supplierName = supplierName,
                notes = notes,
                isValid = errors.isEmpty(),
                validationError = errors.joinToString("; "),
                isDuplicate = matchedExisting != null || isBatchDup,
                existingProductId = matchedExisting?.id,
                duplicateReason = dupReason
            )
        }

        return ItemsImportPreview(
            fileName = fileName,
            fileType = fileType,
            availableSheets = availableSheets,
            selectedSheet = selectedSheet,
            columns = columns,
            rawRows = rawRows,
            columnMapping = columnMapping,
            parsedRows = parsed,
            validCount = parsed.count { it.isValid },
            duplicateCount = parsed.count { it.isDuplicate },
            invalidCount = parsed.count { !it.isValid }
        )
    }

    fun writeSampleTemplateXlsx(codec: TabularCodec, output: OutputStream) {
        val headers = listOf(
            "name",
            "sku",
            "barcode",
            "category",
            "unit",
            "costPrice",
            "sellPrice",
            "stockQuantity",
            "minStockAlert",
            "supplierName",
            "notes"
        )
        val sampleRows = listOf(
            listOf("Coffee Beans 1kg", "SKU-1001", "6281000100011", "Beverages", "BAG", "45.0", "65.0", "20", "5", "Al Noor Wholesale", "Premium roast"),
            listOf("Olive Oil 500ml", "SKU-1002", "6281000100028", "Grocery", "BTL", "18.5", "28.0", "40", "10", "Al Noor Wholesale", "Extra virgin")
        )
        codec.writeXlsx(output, "Items", headers, sampleRows)
    }
}
