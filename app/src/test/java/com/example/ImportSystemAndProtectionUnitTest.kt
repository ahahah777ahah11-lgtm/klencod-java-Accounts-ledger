package com.example

import com.example.database.AppDatabase
import com.example.importexport.ImportEngine
import com.example.models.AppBackupPayload
import com.example.models.BatchProtectionResolution
import com.example.models.ConflictReason
import com.example.models.CustomerEntity
import com.example.models.ImportBatchAuditEntity
import com.example.models.ImportBatchEntity
import com.example.models.ImportMode
import com.example.models.ParsedImportRow
import com.example.models.ProductEntity
import com.example.models.TransactionEntity
import com.example.utils.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportSystemAndProtectionUnitTest {

    @Test
    fun `currency normalization preserves original currencies accurately`() {
        assertEquals("SAR", ImportEngine.normalizeImportCurrency("SAR"))
        assertEquals("SAR", ImportEngine.normalizeImportCurrency("ر.س"))
        assertEquals("SAR", ImportEngine.normalizeImportCurrency("ريال سعودي"))
        assertEquals("YER", ImportEngine.normalizeImportCurrency("yer"))
        assertEquals("YER", ImportEngine.normalizeImportCurrency("ريال يمني"))
        assertEquals("USD", ImportEngine.normalizeImportCurrency("$"))
        assertEquals("USD", ImportEngine.normalizeImportCurrency("دولار"))
        assertEquals("AED", ImportEngine.normalizeImportCurrency("د.إ"))
        assertEquals("EGP", ImportEngine.normalizeImportCurrency("ج.م"))
        assertEquals("", ImportEngine.normalizeImportCurrency("   "))
    }

    @Test
    fun `reference id vs monetary amount guard blocks invoice or ref tokens`() {
        assertTrue(ImportEngine.looksLikeReferenceIdNotAmount("#1045"))
        assertTrue(ImportEngine.looksLikeReferenceIdNotAmount("INV-2025-88"))
        assertTrue(ImportEngine.looksLikeReferenceIdNotAmount("REF_9001"))
        assertTrue(ImportEngine.looksLikeReferenceIdNotAmount("DOC:123"))
        assertTrue(ImportEngine.looksLikeReferenceIdNotAmount("NO-44"))

        assertFalse(ImportEngine.looksLikeReferenceIdNotAmount("450.00"))
        assertFalse(ImportEngine.looksLikeReferenceIdNotAmount("1,250.50 SAR"))
        assertFalse(ImportEngine.looksLikeReferenceIdNotAmount("١٬٢٥٠ ر.س"))
        assertFalse(ImportEngine.looksLikeReferenceIdNotAmount("(500)"))
        assertFalse(ImportEngine.looksLikeReferenceIdNotAmount(""))
    }

    @Test
    fun `source keys normalize format and filename consistently`() {
        assertEquals("CSV:january_2025.csv", ImportEngine.buildSourceKey("csv", "  January_2025.csv "))
        assertEquals("SQLITE:backup.db", ImportEngine.buildSourceKey("sqlite", "BACKUP.DB"))
        assertEquals("", ImportEngine.buildSourceKey("CSV", "   "))
    }

    @Test
    fun `formatters safely reject invalid strings and parse Arabic numerals and Excel serials`() {
        assertEquals(1250.5, Formatters.parseAmount("١٬٢٥٠٫٥٠ ر.س")!!, 0.001)
        assertEquals(-320.25, Formatters.parseAmount("(320.25)")!!, 0.001)
        assertNull(Formatters.parseAmount("not-a-number"))
        assertEquals("+966501234567", Formatters.normalizePhone("+966 ٥٠-١٢٣-٤٥٦٧"))
        assertTrue(Formatters.isValidPhone("0501234567"))
        assertFalse(Formatters.isValidPhone("123"))
        assertNotNull(Formatters.parseFlexibleDate("45620"))
        assertNotNull(Formatters.parseFlexibleDate("2025-11-24T10:15:30Z"))
    }

    @Test
    fun `database schema version and import batch models uphold protection invariants`() {
        assertEquals(7, AppDatabase.DATABASE_VERSION)
        assertNotNull(AppDatabase.MIGRATION_6_7)

        val defaultCustomer = CustomerEntity(fullName = "Manual Client", phone = "0501112233")
        assertEquals("", defaultCustomer.importBatchId)
        assertFalse(defaultCustomer.isManuallyModified)

        val defaultTx = TransactionEntity(customerId = 1L, type = "DEBT", amount = 100.0, balanceAfter = 100.0)
        assertEquals("", defaultTx.importBatchId)
        assertFalse(defaultTx.isManuallyModified)

        val defaultProduct = ProductEntity(name = "Sugar")
        assertEquals("", defaultProduct.importBatchId)
        assertFalse(defaultProduct.isManuallyModified)

        val batch = ImportBatchEntity(
            batchId = "BATCH-123",
            fileName = "ledger.xlsx",
            fileFormat = "XLSX",
            fileSha256 = "abc123",
            operationMode = ImportMode.ADD_NEW.name,
            insertedCount = 12,
            backupReference = "pre_import_123.json"
        )
        assertEquals("ACTIVE", batch.status)
        assertEquals("pre_import_123.json", batch.backupReference)

        val audit = ImportBatchAuditEntity(
            batchId = batch.batchId,
            sourceFileName = batch.fileName,
            operationType = "ADD",
            insertedCount = 12,
            userConfirmed = true,
            backupReference = batch.backupReference
        )
        assertTrue(audit.userConfirmed)

        val pdfRow = ParsedImportRow(
            rowIndex = 1,
            customerName = "PDF Party",
            phone = "0501234567",
            amount = 500.0,
            currencyCode = "USD",
            requiresManualReview = true,
            isManuallyEditedInPreview = false
        )
        assertTrue(pdfRow.requiresManualReview)
        assertFalse(pdfRow.isManuallyEditedInPreview)

        val payload = AppBackupPayload(exportedAtMillis = 1_700_000_000_000L)
        assertEquals(4, payload.schemaVersion)
        assertEquals(3, BatchProtectionResolution.entries.size)
        assertTrue(ConflictReason.MANUALLY_MODIFIED in ConflictReason.entries)
    }
}
