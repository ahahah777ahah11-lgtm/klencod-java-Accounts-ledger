package com.example

import com.example.models.CustomerEntity
import com.example.models.CustomerSummary
import com.example.models.InvoiceEntity
import com.example.models.TransactionEntity
import com.example.models.TransactionType
import com.example.models.VoucherEntity
import com.example.reports.ArabicStatementBuilder
import com.example.reports.MerchantProfileInfo
import com.example.reports.StatementExcelExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class ArabicStatementExcelUnitTest {

    @Test
    fun `arabic statement builder and rtl xlsx exporter include logo, merchant info, invoices, receipts, and balance`() {
        val tempLogo = File.createTempFile("merchant_logo_unit", ".png")
        try {
            // Minimal valid 1x1 transparent PNG
            val pngBytes = byteArrayOf(
                0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
                0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(), 0x89.toByte(),
                0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
                0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
                0x0D, 0x0A, 0x2D, 0xB4.toByte(),
                0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44,
                0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
            )
            tempLogo.writeBytes(pngBytes)

            val now = 1_760_000_000_000L
            val customer = CustomerEntity(
                id = 7L,
                fullName = "شركة الفجر للتجارة",
                phone = "0501234567",
                address = "جدة - حي الروضة",
                accountNumber = "ACC-007"
            )
            val summary = CustomerSummary(
                customer = customer,
                totalDebts = 1000.0,
                totalPayments = 400.0,
                currentBalance = 600.0,
                lastPaymentDateMillis = now,
                transactionCount = 2,
                isOverdue = false,
                overdueDays = 0
            )
            val txs = listOf(
                TransactionEntity(
                    id = 1L,
                    customerId = 7L,
                    type = TransactionType.DEBT.name,
                    amount = 1000.0,
                    balanceAfter = 1000.0,
                    dateMillis = now - 86_400_000L,
                    referenceNumber = "INV-2026-01",
                    description = "فاتورة مبيعات رقم 1"
                ),
                TransactionEntity(
                    id = 2L,
                    customerId = 7L,
                    type = TransactionType.PAYMENT.name,
                    amount = 400.0,
                    balanceAfter = 600.0,
                    dateMillis = now,
                    referenceNumber = "VCH-2026-99",
                    description = "سند قبض نقدي"
                )
            )
            val invoices = listOf(
                InvoiceEntity(
                    id = 11L,
                    invoiceNumber = "INV-2026-01",
                    customerId = 7L,
                    customerName = customer.fullName,
                    dateMillis = now - 86_400_000L,
                    dueDateMillis = now + 7 * 86_400_000L,
                    itemsJson = """[{"name":"طابعة فواتير حرارية","quantity":2.0,"unitPrice":500.0}]""",
                    subtotal = 1000.0,
                    discount = 0.0,
                    tax = 0.0,
                    totalAmount = 1000.0,
                    paidAmount = 400.0,
                    status = "PARTIAL",
                    notes = "تسليم فوري"
                )
            )
            val vouchers = listOf(
                VoucherEntity(
                    id = 21L,
                    voucherNumber = "VCH-2026-99",
                    type = "RECEIPT",
                    partyName = customer.fullName,
                    customerId = 7L,
                    amount = 400.0,
                    paymentMethod = "CASH",
                    dateMillis = now,
                    notes = "دفعة أولى من الفاتورة"
                )
            )

            val data = ArabicStatementBuilder.build(
                merchant = MerchantProfileInfo(
                    storeName = "مؤسسة البدر التجارية",
                    phone = "0119988776",
                    address = "الرياض - طريق الملك فهد",
                    logoPath = tempLogo.absolutePath
                ),
                customer = summary,
                currencySymbol = "SAR",
                allTransactions = txs,
                allInvoices = invoices,
                allVouchers = vouchers,
                fromMillis = null,
                toMillis = null,
                nowMillis = now
            )

            assertEquals("مؤسسة البدر التجارية", data.merchant.storeName)
            assertEquals("الرياض - طريق الملك فهد", data.merchant.address)
            assertEquals(1, data.invoices.size)
            assertEquals(1, data.receipts.size)
            assertEquals(1000.0, data.totalInvoicesAmount, 0.01)
            assertEquals(600.0, data.totalInvoicesRemaining, 0.01)
            assertTrue(data.invoices.first().itemsSummary.contains("طابعة فواتير حرارية"))

            val baos = ByteArrayOutputStream()
            StatementExcelExporter.exportArabicStatementXlsx(baos, data)
            val bytes = baos.toByteArray()
            assertTrue(bytes.isNotEmpty())

            val entries = mutableMapOf<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entries[entry.name] = zis.readBytes()
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            assertTrue(entries.containsKey("xl/media/logo.png"))
            assertTrue(entries.containsKey("xl/drawings/drawing1.xml"))
            val workbookXml = entries.getValue("xl/workbook.xml").toString(Charsets.UTF_8)
            assertTrue(workbookXml.contains("كشف الحساب"))
            assertTrue(workbookXml.contains("الفواتير"))
            assertTrue(workbookXml.contains("سندات القبض والمدفوعات"))
            assertTrue(workbookXml.contains("ملخص الرصيد"))

            val sheet1 = entries.getValue("xl/worksheets/sheet1.xml").toString(Charsets.UTF_8)
            assertTrue(sheet1.contains("rightToLeft=\"1\""))
            assertTrue(sheet1.contains("مؤسسة البدر التجارية"))
            assertTrue(sheet1.contains("الرياض - طريق الملك فهد"))
            assertTrue(sheet1.contains("شركة الفجر للتجارة"))
            assertTrue(sheet1.contains("INV-2026-01"))

            val sheet2 = entries.getValue("xl/worksheets/sheet2.xml").toString(Charsets.UTF_8)
            assertTrue(sheet2.contains("طابعة فواتير حرارية"))

            val sheet3 = entries.getValue("xl/worksheets/sheet3.xml").toString(Charsets.UTF_8)
            assertTrue(sheet3.contains("VCH-2026-99"))
            assertTrue(sheet3.contains("نقداً"))

            val sheet4 = entries.getValue("xl/worksheets/sheet4.xml").toString(Charsets.UTF_8)
            assertTrue(sheet4.contains("600.0"))
        } finally {
            tempLogo.delete()
        }
    }
}
