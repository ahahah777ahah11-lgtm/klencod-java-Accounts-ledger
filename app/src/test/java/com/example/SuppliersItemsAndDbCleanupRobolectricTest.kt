package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.AppDatabase
import com.example.importexport.DatabaseSchemaValidator
import com.example.importexport.ImportEngine
import com.example.importexport.ItemFieldKeys
import com.example.importexport.ItemsExcelImporter
import com.example.importexport.SqliteImporter
import com.example.importexport.TabularCodec
import com.example.models.CustomerEntity
import com.example.models.DuplicateAction
import com.example.models.ProductEntity
import com.example.repositories.LedgerRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SuppliersItemsAndDbCleanupRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `importing db file deletes all previously imported cached db files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val importer = SqliteImporter(context)
        importer.clearPreviouslyImportedFiles()

        val cacheDir = importer.sqliteImportsCacheDir()
        val old1 = File(cacheDir, "import_1000.db").apply { writeText("old-db-1") }
        val old2 = File(cacheDir, "import_2000.sqlite").apply { writeText("old-db-2") }
        val legacyDir = File(context.filesDir, "sqlite_imports").apply { mkdirs() }
        val legacyOld = File(legacyDir, "legacy_import.db").apply { writeText("legacy") }

        assertTrue(old1.exists())
        assertTrue(old2.exists())
        assertTrue(legacyOld.exists())

        val sourceDbFile = File(context.cacheDir, "new_source.db").apply { delete() }
        val sqlite = SQLiteDatabase.openOrCreateDatabase(sourceDbFile, null)
        sqlite.execSQL("CREATE TABLE customers (id INTEGER PRIMARY KEY, full_name TEXT, phone TEXT)")
        sqlite.execSQL("INSERT INTO customers VALUES (1, 'Nadia Ali', '0501234567')")
        sqlite.close()

        val uri = Uri.fromFile(sourceDbFile)
        val inspection = importer.inspectDatabaseUri(uri, "new_source.db").getOrThrow()

        assertEquals(3, inspection.deletedPreviousFilesCount)
        assertFalse(old1.exists())
        assertFalse(old2.exists())
        assertFalse(legacyOld.exists())
        assertTrue(inspection.tempFile.exists())

        val remaining = importer.listCachedImportedFiles()
        assertEquals(1, remaining.size)
        assertEquals(inspection.tempFile.absolutePath, remaining.first().absolutePath)

        importer.clearPreviouslyImportedFiles()
        sourceDbFile.delete()
    }

    @Test
    fun `excel items importer parses xlsx and csv, links or creates suppliers, and handles duplicates`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AppDatabase.seedDefaults(db)
            val repo = LedgerRepository(db)
            val codec = TabularCodec(context)
            val itemsImporter = ItemsExcelImporter()

            val baos = ByteArrayOutputStream()
            codec.writeXlsx(
                output = baos,
                sheetName = "Items",
                headers = listOf("اسم الصنف", "الكود", "الباركود", "التصنيف", "الوحدة", "التكلفة", "سعر البيع", "الكمية", "المورد"),
                rows = listOf(
                    listOf("شاي أحمد 500جم", "SKU-201", "628111", "مشروبات", "علبة", "12.0", "18.5", "30", "شركة النور للتوريد"),
                    listOf("أرز بسمتي 5كجم", "SKU-202", "628222", "مواد غذائية", "كيس", "40.0", "55.0", "15", "شركة النور للتوريد"),
                    listOf("", "SKU-BAD", "000", "عام", "حبة", "5", "10", "2", "")
                )
            )
            val parsed = codec.parseXlsx(baos.toByteArray(), "items_catalog.xlsx").getOrThrow()
            val mapping = itemsImporter.autoMapColumns(parsed.columns)

            assertEquals("اسم الصنف", mapping[ItemFieldKeys.NAME])
            assertEquals("الكود", mapping[ItemFieldKeys.SKU])
            assertEquals("سعر البيع", mapping[ItemFieldKeys.SELL_PRICE])
            assertEquals("المورد", mapping[ItemFieldKeys.SUPPLIER_NAME])

            val preview = itemsImporter.buildPreview(
                fileName = parsed.fileName,
                fileType = parsed.fileType,
                availableSheets = parsed.availableSections,
                selectedSheet = parsed.selectedSection,
                columns = parsed.columns,
                rawRows = parsed.rows,
                columnMapping = mapping,
                existingProducts = emptyList()
            )
            assertEquals(2, preview.validCount)
            assertEquals(1, preview.invalidCount)

            val report = repo.importProductsBatch(
                preview = preview,
                duplicateAction = DuplicateAction.SKIP,
                defaultSupplierId = null,
                autoCreateSuppliers = true
            )
            assertEquals(2, report.importedCount)
            assertEquals(1, report.createdSuppliers)
            assertEquals(1, report.invalidRows)

            val savedSuppliers = repo.allSuppliersFlow.first()
            assertEquals(1, savedSuppliers.size)
            assertEquals("شركة النور للتوريد", savedSuppliers.first().name)

            val savedProducts = repo.allProductsFlow.first()
            assertEquals(2, savedProducts.size)
            val tea = savedProducts.first { it.sku == "SKU-201" }
            assertEquals("شاي أحمد 500جم", tea.name)
            assertEquals(18.5, tea.sellPrice, 0.01)
            assertEquals(savedSuppliers.first().id, tea.supplierId)
            assertEquals("شركة النور للتوريد", tea.supplierName)

            val updateBaos = ByteArrayOutputStream()
            codec.writeXlsx(
                output = updateBaos,
                sheetName = "Items",
                headers = listOf("name", "sku", "sellPrice", "stockQuantity"),
                rows = listOf(listOf("شاي أحمد 500جم", "SKU-201", "21.0", "50"))
            )
            val parsedUpdate = codec.parseXlsx(updateBaos.toByteArray(), "items_update.xlsx").getOrThrow()
            val updatePreview = itemsImporter.buildPreview(
                fileName = parsedUpdate.fileName,
                fileType = parsedUpdate.fileType,
                availableSheets = parsedUpdate.availableSections,
                selectedSheet = parsedUpdate.selectedSection,
                columns = parsedUpdate.columns,
                rawRows = parsedUpdate.rows,
                columnMapping = itemsImporter.autoMapColumns(parsedUpdate.columns),
                existingProducts = savedProducts
            )
            assertEquals(1, updatePreview.duplicateCount)
            val updateReport = repo.importProductsBatch(
                preview = updatePreview,
                duplicateAction = DuplicateAction.UPDATE_EXISTING
            )
            assertEquals(1, updateReport.updatedCount)

            val updatedTea = repo.allProductsFlow.first().first { it.sku == "SKU-201" }
            assertEquals(21.0, updatedTea.sellPrice, 0.01)
            assertEquals(50.0, updatedTea.stockQuantity, 0.01)
        } finally {
            db.close()
        }
    }

    @Test
    fun `supplier interface adds supplier, enters linked item, and opens Excel items import screen`() {
        val verticalScroller = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        fun waitForTag(tag: String) {
            try {
                composeRule.waitUntil(timeoutMillis = 3_000) {
                    shadowOf(Looper.getMainLooper()).idle()
                    composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
                }
            } catch (t: Throwable) {
                throw AssertionError("Timed out waiting for tag '$tag'. Tree:\n" + composeRule.onRoot().printToString(), t)
            }
        }

        val vm = androidx.lifecycle.ViewModelProvider(composeRule.activity)[com.example.ui.MainViewModel::class.java]
        vm.unlockWithBiometric()
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()

        composeRule.onNodeWithTag("nav_operations").performClick()
        composeRule.waitForIdle()
        try {
            composeRule.waitUntil(timeoutMillis = 3_000) {
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.onAllNodes(verticalScroller).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (t: Throwable) {
            throw AssertionError("Timed out waiting for verticalScroller after nav_operations. Tree:\n" + composeRule.onRoot().printToString(), t)
        }
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("op_suppliers"))
        composeRule.onNodeWithTag("op_suppliers").performScrollTo().performClick()
        composeRule.waitForIdle()
        waitForTag("supplier_name_input")

        composeRule.onNodeWithTag("supplier_name_input").performScrollTo().performTextInput("مؤسسة الأفق")
        composeRule.onNodeWithTag("supplier_phone_input").performScrollTo().performTextInput("0559988776")
        composeRule.onNodeWithTag("supplier_company_input").performScrollTo().performTextInput("الأفق التجارية")
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("save_supplier_button"))
        composeRule.onNodeWithTag("save_supplier_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            vm.suppliers.value.any { it.name == "مؤسسة الأفق" }
        }
        composeRule.onNode(verticalScroller).performScrollToNode(hasText("مؤسسة الأفق", substring = true))
        composeRule.onNodeWithText("مؤسسة الأفق").performScrollTo().assertIsDisplayed()

        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("suppliers_enter_items_btn"))
        composeRule.onNodeWithTag("suppliers_enter_items_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        waitForTag("product_name_input")

        composeRule.onNodeWithTag("product_name_input").performScrollTo().performTextInput("سكر ناعم 2كجم")
        composeRule.onNodeWithTag("product_sku_input").performScrollTo().performTextInput("SUG-200")
        composeRule.onNodeWithTag("product_cost_input").performScrollTo().performTextInput("9.5")
        composeRule.onNodeWithTag("product_sell_input").performScrollTo().performTextInput("14.0")
        composeRule.onNodeWithTag("product_stock_input").performScrollTo().performTextInput("25")
        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("save_product_button"))
        composeRule.onNodeWithTag("save_product_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            Thread.sleep(25)
            shadowOf(Looper.getMainLooper()).idle()
            vm.products.value.any { it.sku == "SUG-200" }
        }
        composeRule.onNode(verticalScroller).performScrollToNode(hasText("سكر ناعم 2كجم", substring = true))
        composeRule.onNodeWithText("سكر ناعم 2كجم").performScrollTo().assertIsDisplayed()

        composeRule.onNode(verticalScroller).performScrollToNode(hasTestTag("products_excel_import_btn"))
        composeRule.onNodeWithTag("products_excel_import_btn").performScrollTo().performClick()
        composeRule.waitForIdle()
        waitForTag("pick_items_excel_btn")
        composeRule.onNodeWithTag("download_items_template_btn").performScrollTo().assertIsDisplayed()

        val app = ApplicationProvider.getApplicationContext<SmartLedgerApplication>()
        val dbProducts = runBlocking { app.repository.allProductsFlow.first() }
        val savedItem = dbProducts.firstOrNull { it.sku == "SUG-200" }
        assertNotNull(savedItem)
        assertEquals("سكر ناعم 2كجم", savedItem?.name)
    }

    @Test
    fun `safe re-import replaces prior entries from same file while preserving manual entries and other files`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AppDatabase.seedDefaults(db)
            val repo = LedgerRepository(db)
            val codec = TabularCodec(context)
            val engine = ImportEngine(db, repo)
            val validator = DatabaseSchemaValidator(db)

            // 1. Create manual customer & manual debt
            val manualCustId = repo.addCustomer(
                CustomerEntity(fullName = "Ali Manual", phone = "0501111111"),
                openingBalance = 0.0
            ).getOrThrow()
            repo.recordDebt(
                customerId = manualCustId,
                amount = 500.0,
                dateMillis = 1_700_000_000_000L,
                dueDateMillis = null,
                description = "Manual Debt",
                notes = "",
                currencyCode = "SAR"
            ).getOrThrow()

            // 2. Import File A ("january_ledger.csv"): appends 200 to Ali Manual, creates Sara (300) and Omar (150)
            val fileACsvV1 = """
                customer_name,phone,amount,transaction_type
                Ali Manual,0501111111,200,DEBT
                Sara FileA,0502222222,300,DEBT
                Omar OnlyA,0503333333,150,DEBT
            """.trimIndent().toByteArray(Charsets.UTF_8)
            val parsedA1 = codec.parseCsv(fileACsvV1, "january_ledger.csv").getOrThrow()
            val previewA1 = engine.buildPreview(
                fileName = parsedA1.fileName,
                fileType = parsedA1.fileType,
                availableTables = emptyList(),
                selectedTable = "",
                columns = parsedA1.columns,
                rawRows = parsedA1.rows,
                columnMapping = engine.autoMapColumns(parsedA1.columns)
            )
            val repA1 = engine.executeImport(previewA1, "SAR", DuplicateAction.SKIP) {
                validator.verifyPostMergeRoomIntegrity()
            }
            assertTrue(repA1.success)

            // 3. Import File B ("february_ledger.csv"): adds Khalid (400 debt) and appends payment (100) to Sara FileA
            val fileBCsv = """
                customer_name,phone,amount,transaction_type
                Khalid FileB,0504444444,400,DEBT
                Sara FileA,0502222222,100,PAYMENT
            """.trimIndent().toByteArray(Charsets.UTF_8)
            val parsedB = codec.parseCsv(fileBCsv, "february_ledger.csv").getOrThrow()
            val previewB = engine.buildPreview(
                fileName = parsedB.fileName,
                fileType = parsedB.fileType,
                availableTables = emptyList(),
                selectedTable = "",
                columns = parsedB.columns,
                rawRows = parsedB.rows,
                columnMapping = engine.autoMapColumns(parsedB.columns)
            )
            val repB = engine.executeImport(previewB, "SAR", DuplicateAction.SKIP) {
                validator.verifyPostMergeRoomIntegrity()
            }
            assertTrue(repB.success)

            // Baseline checks before re-import
            assertEquals(700.0, repo.computeCurrentBalanceInternal(manualCustId), 0.01)
            val saraBefore = db.customerDao().getAllCustomersOnce().first { it.fullName == "Sara FileA" }
            assertEquals(200.0, repo.computeCurrentBalanceInternal(saraBefore.id), 0.01)

            // 4. Re-import File A ("january_ledger.csv") with updated rows:
            //    - Ali Manual debt changes 200 -> 350
            //    - Sara FileA debt changes 300 -> 600
            //    - Omar OnlyA removed from File A
            //    - Zaid NewA added (250)
            val fileACsvV2 = """
                customer_name,phone,amount,transaction_type
                Ali Manual,0501111111,350,DEBT
                Sara FileA,0502222222,600,DEBT
                Zaid NewA,0505555555,250,DEBT
            """.trimIndent().toByteArray(Charsets.UTF_8)
            val parsedA2 = codec.parseCsv(fileACsvV2, "january_ledger.csv").getOrThrow()
            val previewA2 = engine.buildPreview(
                fileName = parsedA2.fileName,
                fileType = parsedA2.fileType,
                availableTables = emptyList(),
                selectedTable = "",
                columns = parsedA2.columns,
                rawRows = parsedA2.rows,
                columnMapping = engine.autoMapColumns(parsedA2.columns)
            )
            val repA2 = engine.executeImport(previewA2, "SAR", DuplicateAction.SKIP) {
                validator.verifyPostMergeRoomIntegrity()
            }
            assertTrue(repA2.success)

            val allCustomers = db.customerDao().getAllCustomersOnce()
            // Omar OnlyA (exclusive to File A) was removed cleanly
            assertFalse(allCustomers.any { it.fullName == "Omar OnlyA" })
            // Zaid NewA was added
            val zaid = allCustomers.firstOrNull { it.fullName == "Zaid NewA" }
            assertNotNull(zaid)
            assertEquals(250.0, repo.computeCurrentBalanceInternal(zaid!!.id), 0.01)

            // Ali Manual keeps manual 500 + replaced File A 350 = 850
            assertEquals(850.0, repo.computeCurrentBalanceInternal(manualCustId), 0.01)

            // Sara FileA keeps File B 100 payment + replaced File A 600 debt = 500
            val saraAfter = allCustomers.first { it.fullName == "Sara FileA" }
            assertEquals(500.0, repo.computeCurrentBalanceInternal(saraAfter.id), 0.01)

            // Khalid FileB untouched = 400
            val khalid = allCustomers.first { it.fullName == "Khalid FileB" }
            assertEquals(400.0, repo.computeCurrentBalanceInternal(khalid.id), 0.01)
        } finally {
            db.close()
        }
    }

    @Test
    fun `safe re-import for excel items replaces prior items from same file while preserving manual and other file items`(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            AppDatabase.seedDefaults(db)
            val repo = LedgerRepository(db)
            val codec = TabularCodec(context)
            val itemsImporter = ItemsExcelImporter()

            // Manual item
            repo.saveProduct(ProductEntity(name = "Manual Item", sku = "MAN-1", sellPrice = 10.0))

            // File A v1
            val baosA1 = ByteArrayOutputStream()
            codec.writeXlsx(
                output = baosA1,
                sheetName = "Items",
                headers = listOf("name", "sku", "sellPrice"),
                rows = listOf(
                    listOf("Item A1", "CAT-1", "30.0"),
                    listOf("Item A2 Removed", "CAT-2", "40.0")
                )
            )
            val parsedA1 = codec.parseXlsx(baosA1.toByteArray(), "catalog.xlsx").getOrThrow()
            val prevA1 = itemsImporter.buildPreview(
                parsedA1.fileName,
                parsedA1.fileType,
                parsedA1.availableSections,
                parsedA1.selectedSection,
                parsedA1.columns,
                parsedA1.rows,
                itemsImporter.autoMapColumns(parsedA1.columns),
                repo.allProductsFlow.first()
            )
            repo.importProductsBatch(prevA1, DuplicateAction.SKIP)

            // File B
            val baosB = ByteArrayOutputStream()
            codec.writeXlsx(
                output = baosB,
                sheetName = "Items",
                headers = listOf("name", "sku", "sellPrice"),
                rows = listOf(listOf("Other File Item", "OTH-1", "20.0"))
            )
            val parsedB = codec.parseXlsx(baosB.toByteArray(), "other_catalog.xlsx").getOrThrow()
            val prevB = itemsImporter.buildPreview(
                parsedB.fileName,
                parsedB.fileType,
                parsedB.availableSections,
                parsedB.selectedSection,
                parsedB.columns,
                parsedB.rows,
                itemsImporter.autoMapColumns(parsedB.columns),
                repo.allProductsFlow.first()
            )
            repo.importProductsBatch(prevB, DuplicateAction.SKIP)

            // Re-import File A v2: CAT-1 updated to 35, CAT-2 removed, CAT-3 added
            val baosA2 = ByteArrayOutputStream()
            codec.writeXlsx(
                output = baosA2,
                sheetName = "Items",
                headers = listOf("name", "sku", "sellPrice"),
                rows = listOf(
                    listOf("Item A1", "CAT-1", "35.0"),
                    listOf("Item A3 New", "CAT-3", "50.0")
                )
            )
            val parsedA2 = codec.parseXlsx(baosA2.toByteArray(), "catalog.xlsx").getOrThrow()
            val prevA2 = itemsImporter.buildPreview(
                parsedA2.fileName,
                parsedA2.fileType,
                parsedA2.availableSections,
                parsedA2.selectedSection,
                parsedA2.columns,
                parsedA2.rows,
                itemsImporter.autoMapColumns(parsedA2.columns),
                repo.allProductsFlow.first()
            )
            assertEquals(0, prevA2.duplicateCount)
            repo.importProductsBatch(prevA2, DuplicateAction.SKIP)

            val allProducts = repo.allProductsFlow.first()
            val bySku = allProducts.associateBy { it.sku }
            assertTrue(bySku.containsKey("MAN-1"))
            assertTrue(bySku.containsKey("OTH-1"))
            assertFalse(bySku.containsKey("CAT-2"))
            assertEquals(35.0, bySku.getValue("CAT-1").sellPrice, 0.01)
            assertEquals(50.0, bySku.getValue("CAT-3").sellPrice, 0.01)
        } finally {
            db.close()
        }
    }
}
