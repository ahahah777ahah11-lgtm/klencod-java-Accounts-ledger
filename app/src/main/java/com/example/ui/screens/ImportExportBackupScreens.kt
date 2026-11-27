package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.backup.BackupManager
import com.example.importexport.ImportFieldKeys
import com.example.importexport.SchemaValidationReport
import com.example.importexport.SqliteInspection
import com.example.models.AiImportUiState
import com.example.models.DuplicateAction
import com.example.models.ImportPreviewResult
import com.example.models.ImportReport
import com.example.models.SqliteTableRole
import com.example.ui.MainViewModel
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import java.io.FileOutputStream

@Composable
fun DbImportScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val preview by vm.importPreview.collectAsStateWithLifecycle()
    val inspection by vm.sqliteInspection.collectAsStateWithLifecycle()
    val validation by vm.schemaValidationReport.collectAsStateWithLifecycle()
    val report by vm.lastImportReport.collectAsStateWithLifecycle()
    val aiState by vm.aiImportState.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.inspectSqliteFile(uri)
    }

    ImportFlowScaffold(
        title = strings.dbImport,
        subtitle = if (strings.isArabic)
            "استيراد آمن للقراءة فقط لملفات .db و .sqlite و .sqlite3 مع فحص السلامة وتصنيف الجداول (عملاء، ديون، مدفوعات، معاملات) ومعاينة العينات والربط الذكي."
        else
            "Read-only inspection of .db, .sqlite, and .sqlite3 files with PRAGMA integrity_check, automatic table role identification, column detection, and relational linking.",
        primaryButtonLabel = if (strings.isArabic) "اختيار قاعدة بيانات (.db / .sqlite / .sqlite3)" else "Select SQLite (.db / .sqlite / .sqlite3)",
        onPickPrimary = {
            vm.suppressNextBackgroundLock()
            picker.launch(arrayOf("*/*"))
        },
        isBusy = isBusy,
        sqliteInspection = inspection,
        preview = preview?.takeIf { it.fileType == "SQLITE" },
        validation = validation?.takeIf { preview?.fileType == "SQLITE" },
        report = report?.takeIf { it.fileType == "SQLITE" },
        aiState = aiState,
        onSelectTable = { vm.selectSqliteTable(it) },
        onRelationalImport = { vm.importRelationalSqliteCombined() },
        onAiAutoMap = { vm.runAiAutoMapAndClassify() },
        onAiFixErrors = { vm.runAiErrorCorrection() },
        onDismissAi = { vm.dismissAiState() },
        onUpdateMapping = { field, col -> vm.updateImportMapping(field, col) },
        onConfirmImport = { action -> vm.confirmExecuteImport(action) },
        onCancel = { vm.clearImportState() }
    )
}

@Composable
fun ExcelCsvImportScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val preview by vm.importPreview.collectAsStateWithLifecycle()
    val validation by vm.schemaValidationReport.collectAsStateWithLifecycle()
    val report by vm.lastImportReport.collectAsStateWithLifecycle()
    val aiState by vm.aiImportState.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val dataFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.inspectTabularFile(uri)
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.inspectPdfFile(uri)
    }

    // Play-policy compliant zero-permission Photo Picker for OCR images
    val ocrPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) vm.inspectOcrImageFile(uri)
    }

    val ocrCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = pendingCameraUri
        if (captured && uri != null) {
            vm.inspectOcrImageFile(uri, "camera_ocr_${System.currentTimeMillis()}.jpg")
        }
    }

    ImportFlowScaffold(
        title = strings.excelCsvImport,
        subtitle = if (strings.isArabic)
            "استيراد متكامل لملفات CSV و XLSX و XLS و JSON و PDF (استخراج نصي + OCR) وصور الفواتير والدفاتر عبر محرك ML Kit OCR والذكاء الاصطناعي."
        else
            "Unified import for CSV, XLSX, XLS, JSON, PDF (text + OCR), and image OCR via ML Kit Text Recognition & Gemini AI.",
        primaryButtonLabel = if (strings.isArabic) "اختيار ملف (CSV / Excel / JSON)" else "Select Data File (CSV / XLSX / XLS / JSON)",
        onPickPrimary = {
            vm.suppressNextBackgroundLock()
            dataFilePicker.launch(
                arrayOf(
                    "text/csv",
                    "text/comma-separated-values",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.ms-excel",
                    "application/json",
                    "application/pdf",
                    "*/*"
                )
            )
        },
        secondaryPdfLabel = if (strings.isArabic) "استيراد ملف PDF" else "Import PDF Document",
        onPickPdf = {
            vm.suppressNextBackgroundLock()
            pdfPicker.launch(arrayOf("application/pdf", "*/*"))
        },
        secondaryOcrLabel = if (strings.isArabic) "مسح صورة (OCR)" else "Scan Image (OCR)",
        onPickOcrImage = {
            vm.suppressNextBackgroundLock()
            ocrPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        secondaryCameraLabel = if (strings.isArabic) "تصوير فاتورة بالكاميرا (OCR)" else "Capture Paper Record (Camera)",
        onPickOcrCamera = {
            vm.suppressNextBackgroundLock()
            val uri = vm.createOcrCameraCaptureUri()
            pendingCameraUri = uri
            ocrCameraLauncher.launch(uri)
        },
        isBusy = isBusy,
        sqliteInspection = null,
        preview = preview?.takeIf { it.fileType != "SQLITE" },
        validation = validation?.takeIf { preview?.fileType != "SQLITE" },
        report = report?.takeIf { it.fileType != "SQLITE" },
        aiState = aiState,
        onSelectTable = { vm.selectTabularSection(it) },
        onRelationalImport = null,
        onAiAutoMap = { vm.runAiAutoMapAndClassify() },
        onAiFixErrors = { vm.runAiErrorCorrection() },
        onDismissAi = { vm.dismissAiState() },
        onUpdateMapping = { field, col -> vm.updateImportMapping(field, col) },
        onConfirmImport = { action -> vm.confirmExecuteImport(action) },
        onCancel = { vm.clearImportState() }
    )
}

@Composable
private fun ImportFlowScaffold(
    title: String,
    subtitle: String,
    primaryButtonLabel: String,
    onPickPrimary: () -> Unit,
    secondaryPdfLabel: String? = null,
    onPickPdf: (() -> Unit)? = null,
    secondaryOcrLabel: String? = null,
    onPickOcrImage: (() -> Unit)? = null,
    secondaryCameraLabel: String? = null,
    onPickOcrCamera: (() -> Unit)? = null,
    isBusy: Boolean,
    sqliteInspection: SqliteInspection?,
    preview: ImportPreviewResult?,
    validation: SchemaValidationReport?,
    report: ImportReport?,
    aiState: AiImportUiState,
    onSelectTable: (String) -> Unit,
    onRelationalImport: (() -> Unit)?,
    onAiAutoMap: () -> Unit,
    onAiFixErrors: () -> Unit,
    onDismissAi: () -> Unit,
    onUpdateMapping: (String, String?) -> Unit,
    onConfirmImport: (DuplicateAction) -> Unit,
    onCancel: () -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    var dupAction by remember { mutableStateOf(DuplicateAction.SKIP) }
    var showRawText by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryActionButton(
                    text = primaryButtonLabel,
                    icon = Icons.Default.FileDownload,
                    onClick = onPickPrimary,
                    modifier = Modifier.fillMaxWidth().testTag("pick_import_file_button")
                )
                if (onPickPdf != null && onPickOcrImage != null && secondaryPdfLabel != null && secondaryOcrLabel != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(
                            text = secondaryPdfLabel,
                            icon = Icons.Default.PictureAsPdf,
                            onClick = onPickPdf,
                            modifier = Modifier.weight(1f).testTag("pick_pdf_import_button")
                        )
                        SecondaryActionButton(
                            text = secondaryOcrLabel,
                            icon = Icons.Default.DocumentScanner,
                            onClick = onPickOcrImage,
                            modifier = Modifier.weight(1f).testTag("pick_ocr_image_button")
                        )
                    }
                }
                if (onPickOcrCamera != null && secondaryCameraLabel != null) {
                    SecondaryActionButton(
                        text = secondaryCameraLabel,
                        icon = Icons.Default.CameraAlt,
                        onClick = onPickOcrCamera,
                        modifier = Modifier.fillMaxWidth().testTag("pick_ocr_camera_button")
                    )
                }
            }
        }

        if (isBusy || aiState is AiImportUiState.Loading) {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        val statusText = when (aiState) {
                            is AiImportUiState.Loading -> aiState.stepLabel
                            else -> strings.loading
                        }
                        Text(statusText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        if (aiState is AiImportUiState.Success) {
            item {
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            StatusPill(
                                text = if (strings.isArabic) "تحليل الذكاء الاصطناعي" else "AI Assistant",
                                textColor = semantic.success,
                                backgroundColor = semantic.successContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(aiState.summary, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = onDismissAi) {
                            Text(if (strings.isArabic) "إخفاء" else "Dismiss")
                        }
                    }
                }
            }
        } else if (aiState is AiImportUiState.Error) {
            item {
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            StatusPill(
                                text = if (strings.isArabic) "تنبيه الذكاء الاصطناعي" else "AI Notice",
                                textColor = semantic.danger,
                                backgroundColor = semantic.dangerContainer
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = semantic.danger)
                        }
                        TextButton(onClick = onDismissAi) {
                            Text(if (strings.isArabic) "إغلاق" else "Close")
                        }
                    }
                }
            }
        }

        if (report != null) {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (strings.isArabic) "تقرير نتيجة الاستيراد" else "Import Report", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${if (strings.isArabic) "الملف" else "File"}: ${report.fileName} (${report.fileType})")
                        Text("${if (strings.isArabic) "إجمالي الصفوف" else "Total Rows"}: ${report.totalRows}")
                        Text("${if (strings.isArabic) "عملاء جدد" else "New Customers"}: ${report.importedCustomers}", color = semantic.success)
                        Text("${if (strings.isArabic) "عملاء محدثون" else "Updated"}: ${report.updatedCustomers}")
                        Text("${if (strings.isArabic) "معاملات مستوردة" else "Transactions"}: ${report.importedTransactions}", color = semantic.success)
                        Text("${if (strings.isArabic) "تكرارات متخطاة" else "Skipped Duplicates"}: ${report.skippedDuplicates}", color = semantic.warning)
                        Text("${if (strings.isArabic) "سجلات غير صالحة" else "Invalid Rows"}: ${report.invalidRows}", color = semantic.danger)
                    }
                }
            }
        }

        if (sqliteInspection != null) {
            item {
                SqliteInspectionCard(
                    inspection = sqliteInspection,
                    selectedTable = preview?.selectedTable.orEmpty(),
                    isArabic = strings.isArabic,
                    onSelectTable = onSelectTable,
                    onRelationalImport = onRelationalImport
                )
            }
        }

        if (preview != null) {
            if (preview.availableTables.isNotEmpty() && sqliteInspection == null) {
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                if (strings.isArabic) "الأقسام / أوراق العمل المكتشفة:" else "Detected Sheets / Sections:",
                                fontWeight = FontWeight.Bold
                            )
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                preview.availableTables.forEach { sec ->
                                    FilterChip(
                                        selected = preview.selectedTable == sec,
                                        onClick = { onSelectTable(sec) },
                                        label = { Text(sec.substringAfterLast("/")) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (preview.rawExtractedText.isNotBlank()) {
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (strings.isArabic) "النص المستخرج (PDF / OCR)" else "Extracted Document Text",
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = { showRawText = !showRawText }) {
                                    Text(
                                        if (showRawText) (if (strings.isArabic) "إخفاء" else "Hide")
                                        else (if (strings.isArabic) "عرض النص" else "Show Text")
                                    )
                                }
                            }
                            if (showRawText) {
                                Text(
                                    preview.rawExtractedText.take(2500),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (strings.isArabic) "تحسين ومطابقة البيانات بالذكاء الاصطناعي" else "AI Smart Mapping & Auto-Repair",
                            fontWeight = FontWeight.Bold
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryActionButton(
                                text = if (strings.isArabic) "مطابقة الأعمدة ذكياً" else "AI Auto-Map",
                                icon = Icons.Default.AutoAwesome,
                                onClick = onAiAutoMap,
                                modifier = Modifier.weight(1f).testTag("ai_automap_button")
                            )
                            SecondaryActionButton(
                                text = if (strings.isArabic) "إصلاح الأخطاء تلقائياً" else "AI Fix Errors",
                                icon = Icons.Default.Build,
                                onClick = onAiFixErrors,
                                modifier = Modifier.weight(1f).testTag("ai_fix_errors_button")
                            )
                        }
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "مطابقة الحقول (Column Mapping)" else "Field Mapping", fontWeight = FontWeight.Bold)
                        ImportFieldKeys.allTargetFields.forEach { fieldKey ->
                            var expanded by remember { mutableStateOf(false) }
                            val mappedCol = preview.columnMapping[fieldKey] ?: "—"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(fieldKey, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                Box {
                                    OutlinedButton(onClick = { expanded = true }) { Text(mappedCol, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                        DropdownMenuItem(text = { Text("— (None)") }, onClick = {
                                            expanded = false; onUpdateMapping(fieldKey, null)
                                        })
                                        preview.columns.forEach { col ->
                                            DropdownMenuItem(text = { Text(col) }, onClick = {
                                                expanded = false; onUpdateMapping(fieldKey, col)
                                            })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (validation != null) {
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    if (strings.isArabic) "التحقق من سلامة المخطط قبل الدمج" else "Pre-Merge Schema & Integrity Check",
                                    fontWeight = FontWeight.Bold
                                )
                                StatusPill(
                                    text = if (validation.isSafeToMerge) (if (strings.isArabic) "آمن للدمج" else "Safe") else (if (strings.isArabic) "محظور" else "Blocked"),
                                    textColor = if (validation.isSafeToMerge) semantic.success else semantic.danger,
                                    backgroundColor = if (validation.isSafeToMerge) semantic.successContainer else semantic.dangerContainer
                                )
                            }
                            Text(
                                validation.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (validation.isSafeToMerge) semantic.success else semantic.danger
                            )
                            validation.checks.forEach { chk ->
                                Text(
                                    "${if (chk.passed) "✓" else "✕"} ${chk.checkName}: ${chk.details}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (chk.passed) MaterialTheme.colorScheme.onSurfaceVariant else semantic.danger
                                )
                            }
                        }
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "ملخص المعاينة ومعالجة التكرار" else "Preview & Duplicate Handling", fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill("${if (strings.isArabic) "صالح" else "Valid"}: ${preview.validCount}", semantic.success, semantic.successContainer)
                            StatusPill("${if (strings.isArabic) "مكرر" else "Dup"}: ${preview.duplicateCount}", semantic.warning, semantic.warningContainer)
                            StatusPill("${if (strings.isArabic) "خطأ" else "Err"}: ${preview.invalidCount}", semantic.danger, semantic.dangerContainer)
                            if (preview.aiCorrectedCount > 0) {
                                StatusPill("AI: ${preview.aiCorrectedCount}", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = dupAction == DuplicateAction.SKIP, onClick = { dupAction = DuplicateAction.SKIP }, label = { Text(if (strings.isArabic) "تخطي المكرر" else "Skip Duplicates") })
                            FilterChip(selected = dupAction == DuplicateAction.UPDATE_EXISTING, onClick = { dupAction = DuplicateAction.UPDATE_EXISTING }, label = { Text(if (strings.isArabic) "تحديث الموجود" else "Update Existing") })
                            FilterChip(selected = dupAction == DuplicateAction.IMPORT_NEW, onClick = { dupAction = DuplicateAction.IMPORT_NEW }, label = { Text(if (strings.isArabic) "استيراد كجديد" else "Import New") })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryActionButton(
                                text = if (strings.isArabic) "تأكيد الاستيراد" else "Confirm Import",
                                icon = Icons.Default.CheckCircle,
                                enabled = preview.validCount > 0 && (validation == null || validation.isSafeToMerge),
                                onClick = { onConfirmImport(dupAction) },
                                modifier = Modifier.weight(1f).testTag("confirm_import_button")
                            )
                            SecondaryActionButton(
                                text = strings.cancel,
                                onClick = onCancel,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            items(preview.parsedRows.take(40), key = { it.rowIndex }) { row ->
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "#${row.rowIndex} • ${row.customerName.ifBlank { "(No Name)" }} (${row.phone.ifBlank { "—" }})",
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (row.aiFixed) {
                                StatusPill(
                                    text = if (strings.isArabic) "مُصحح" else "Fixed",
                                    textColor = MaterialTheme.colorScheme.primary,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                        }
                        Text(
                            "Open: ${row.openingBalance} | Debt: ${row.totalDebt} | Pay: ${row.totalPayments} | Amt: ${row.amount} ${row.transactionType}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (row.aiFixed && row.aiFixNote.isNotBlank()) {
                            Text(row.aiFixNote, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                        }
                        if (!row.isValid) {
                            Text(row.validationError, color = semantic.danger, style = MaterialTheme.typography.labelSmall)
                        }
                        if (row.duplicateReason.isNotBlank()) {
                            Text(
                                row.duplicateReason,
                                color = if (row.isTransactionOnlyForExisting) semantic.success else semantic.warning,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SqliteInspectionCard(
    inspection: SqliteInspection,
    selectedTable: String,
    isArabic: Boolean,
    onSelectTable: (String) -> Unit,
    onRelationalImport: (() -> Unit)?
) {
    val semantic = LocalLedgerColors.current
    val hasLinkedChildren = inspection.customerTables.isNotEmpty() &&
        (inspection.debtTables.isNotEmpty() || inspection.paymentTables.isNotEmpty() || inspection.transactionTables.isNotEmpty())

    LedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    androidx.compose.material3.Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = if (inspection.integrityOk) semantic.success else semantic.danger)
                    Text(
                        if (isArabic) "فحص قاعدة البيانات (للقراءة فقط)" else "Read-Only SQLite Inspection",
                        fontWeight = FontWeight.Bold
                    )
                }
                StatusPill(
                    text = if (inspection.integrityOk) "PRAGMA OK • v${inspection.schemaVersion}" else "Integrity Alert",
                    textColor = if (inspection.integrityOk) semantic.success else semantic.danger,
                    backgroundColor = if (inspection.integrityOk) semantic.successContainer else semantic.dangerContainer
                )
            }

            if (inspection.deletedPreviousFilesCount > 0) {
                StatusPill(
                    text = if (isArabic) {
                        "تم حذف ${inspection.deletedPreviousFilesCount} ملف مستورد سابق"
                    } else {
                        "Cleared ${inspection.deletedPreviousFilesCount} previously imported file(s)"
                    },
                    textColor = semantic.success,
                    backgroundColor = semantic.successContainer
                )
            }

            if (hasLinkedChildren && onRelationalImport != null) {
                PrimaryActionButton(
                    text = if (isArabic) "دمج ذكي للجداول المرتبطة (عملاء + ديون + مدفوعات)" else "Smart Relational Import (Customers + Debts + Payments)",
                    icon = Icons.Default.Hub,
                    onClick = onRelationalImport,
                    modifier = Modifier.fillMaxWidth().testTag("sqlite_relational_import_button")
                )
            }

            Text(if (isArabic) "الجداول المكتشفة وتصنيفاتها:" else "Discovered Tables & Roles:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                inspection.tableProfiles.forEach { profile ->
                    val roleLabel = if (isArabic) profile.role.labelAr else profile.role.labelEn
                    FilterChip(
                        selected = selectedTable == profile.name,
                        onClick = { onSelectTable(profile.name) },
                        label = { Text("${profile.name} (${profile.rowCount}) • $roleLabel") }
                    )
                }
            }

            val activeProfile = inspection.tableProfiles.firstOrNull { it.name == selectedTable }
            if (activeProfile != null) {
                HorizontalDivider()
                Text(
                    "${activeProfile.name}: ${activeProfile.columns.size} ${if (isArabic) "عمود" else "columns"} • ${activeProfile.roleConfidenceReason}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    activeProfile.columns.joinToString(", ") { "${it.name}${if (it.isPrimaryKey) "*" else ""}" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (activeProfile.foreignKeys.isNotEmpty()) {
                    Text(
                        "${if (isArabic) "العلاقات (FK)" else "Foreign Keys"}: " +
                            activeProfile.foreignKeys.joinToString("; ") { "${it.fromColumn} → ${it.targetTable}.${it.toColumn}" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (activeProfile.sampleRows.isNotEmpty()) {
                    Text(
                        if (isArabic) "عينات السجلات (${activeProfile.sampleRows.size}):" else "Sample Records (${activeProfile.sampleRows.size}):",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    activeProfile.sampleRows.take(3).forEachIndexed { idx, sample ->
                        Text(
                            "#${idx + 1}: " + sample.entries.take(5).joinToString(" | ") { "${it.key}=${it.value}" },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (selectedTable == "RELATIONAL_ALL") {
                Text(
                    if (isArabic) "تم ربط جدول العملاء مع الديون والمدفوعات والمعاملات تلقائياً." else "Combined Customers with linked Debts, Payments & Transactions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.success
                )
            }
        }
    }
}

@Composable
fun DataExportScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()
    val customerMap = customers.associateBy { it.customer.id }

    var dataset by remember { mutableStateOf("CUSTOMERS") } // CUSTOMERS, TRANSACTIONS, BALANCES

    fun buildExportData(): Pair<List<String>, List<List<String>>> {
        return when (dataset) {
            "TRANSACTIONS" -> {
                val h = listOf("ID", "Date", "Customer", "Type", "Amount", "Balance After", "Reference", "Description")
                val r = transactions.map { tx ->
                    listOf(
                        "${tx.id}",
                        Formatters.formatDate(tx.dateMillis, strings.isArabic),
                        customerMap[tx.customerId]?.customer?.fullName ?: "#${tx.customerId}",
                        tx.type,
                        "${tx.amount}",
                        "${tx.balanceAfter}",
                        tx.referenceNumber,
                        tx.description
                    )
                }
                h to r
            }
            "BALANCES" -> {
                val h = listOf("Customer", "Phone", "Total Debts", "Total Payments", "Current Balance", "Overdue")
                val r = customers.map { cs ->
                    listOf(
                        cs.customer.fullName,
                        cs.customer.phone,
                        "${cs.totalDebts}",
                        "${cs.totalPayments}",
                        "${cs.currentBalance}",
                        if (cs.isOverdue) "YES (${cs.overdueDays}d)" else "NO"
                    )
                }
                h to r
            }
            else -> {
                val h = listOf("ID", "Name", "Phone", "Company", "Status", "Balance", "Due Date")
                val r = customers.map { cs ->
                    listOf(
                        "${cs.customer.id}",
                        cs.customer.fullName,
                        cs.customer.phone,
                        cs.customer.companyName,
                        cs.customer.status,
                        "${cs.currentBalance}",
                        Formatters.formatDate(cs.customer.dueDateMillis, strings.isArabic)
                    )
                }
                h to r
            }
        }
    }

    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val (h, r) = buildExportData()
            context.contentResolver.openOutputStream(uri)?.use { out -> vm.tabularCodec.writeCsv(out, h, r) }
            vm.postMessage(if (strings.isArabic) "تم تصدير CSV بنجاح" else "CSV exported")
        }
    }
    val saveXlsx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
        if (uri != null) {
            val (h, r) = buildExportData()
            context.contentResolver.openOutputStream(uri)?.use { out -> vm.tabularCodec.writeXlsx(out, dataset, h, r) }
            vm.postMessage(if (strings.isArabic) "تم تصدير Excel بنجاح" else "Excel exported")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.dataExport, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (strings.isArabic) "اختر البيانات المراد تصديرها:" else "Select Dataset:", fontWeight = FontWeight.Bold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = dataset == "CUSTOMERS", onClick = { dataset = "CUSTOMERS" }, label = { Text(strings.customers) })
                        FilterChip(selected = dataset == "BALANCES", onClick = { dataset = "BALANCES" }, label = { Text(strings.customerBalances) })
                        FilterChip(selected = dataset == "TRANSACTIONS", onClick = { dataset = "TRANSACTIONS" }, label = { Text(strings.transactionHistory) })
                    }
                    PrimaryActionButton(
                        text = strings.exportPdf,
                        icon = Icons.Default.FileUpload,
                        onClick = {
                            val (h, r) = buildExportData()
                            val file = vm.pdfGenerator.createTempExportFile("${dataset.lowercase()}_export.pdf")
                            FileOutputStream(file).use { out ->
                                vm.pdfGenerator.generateReportPdf(
                                    output = out,
                                    title = "${strings.dataExport} - $dataset",
                                    subtitle = Formatters.formatDateTime(System.currentTimeMillis(), strings.isArabic),
                                    summaryPairs = listOf(strings.totalCustomers to "${customers.size}", "Rows" to "${r.size}"),
                                    headers = h,
                                    rows = r,
                                    isArabic = strings.isArabic
                                )
                            }
                            vm.pdfGenerator.shareFile(file, "application/pdf", strings.dataExport)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryActionButton(
                        text = strings.exportCsv,
                        icon = Icons.Default.TableChart,
                        onClick = { saveCsv.launch("${dataset.lowercase()}_export.csv") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryActionButton(
                        text = strings.exportExcel,
                        icon = Icons.Default.TableChart,
                        onClick = { saveXlsx.launch("${dataset.lowercase()}_export.xlsx") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun BackupRestoreScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit = {},
    onRequestSensitiveAuth: (String, () -> Unit) -> Unit = { _, action -> action() }
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val preview by vm.backupPreview.collectAsStateWithLifecycle()
    val restoreResult by vm.lastRestoreResult.collectAsStateWithLifecycle()
    val history by vm.backupHistory.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val syncPrefs by vm.syncPreferences.collectAsStateWithLifecycle()
    val firebaseUser by vm.firebaseUser.collectAsStateWithLifecycle()

    var showRestoreConfirm by remember { mutableStateOf(false) }

    val createBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackupToUri(uri)
    }
    val pickRestoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.inspectBackupUri(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.backupRestore, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                text = if (strings.isArabic) "اسم الملف القياسي: ${BackupManager.DEFAULT_BACKUP_FILENAME}" else "Standard filename: ${BackupManager.DEFAULT_BACKUP_FILENAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings.cloudSync, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (strings.isArabic) {
                            "المزامنة السحابية: ${if (firebaseUser != null) "متصل" else "محلي"} | النسخ اليومي التلقائي: ${if (syncPrefs.autoDailyBackupEnabled) "مفعل" else "متوقف"}"
                        } else {
                            "Cloud Account: ${if (firebaseUser != null) "Connected" else "Local"} | Auto Daily Backup: ${if (syncPrefs.autoDailyBackupEnabled) "Enabled" else "Paused"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryActionButton(
                            text = if (strings.isArabic) "السحابة و Google Drive" else "Cloud Sync & Drive",
                            icon = Icons.Default.CloudSync,
                            onClick = { onNavigate(com.example.ui.navigation.CloudSyncRoute) },
                            modifier = Modifier.weight(1f).testTag("open_cloud_sync_button")
                        )
                        SecondaryActionButton(
                            text = if (strings.isArabic) "نسخ يومي الآن" else "Daily Backup Now",
                            icon = Icons.Default.Schedule,
                            onClick = { vm.runDailyBackupAndSyncNow() },
                            modifier = Modifier.weight(1f).testTag("run_daily_backup_now_button")
                        )
                    }
                }
            }
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryActionButton(
                        text = if (strings.isArabic) "إنشاء وحفظ نسخة احتياطية" else "Create & Save Backup",
                        icon = Icons.Default.Backup,
                        onClick = { createBackupLauncher.launch(BackupManager.DEFAULT_BACKUP_FILENAME) },
                        modifier = Modifier.fillMaxWidth().testTag("create_backup_button")
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "استيراد وفحص نسخة احتياطية" else "Select & Inspect Backup File",
                        icon = Icons.Default.Restore,
                        onClick = { pickRestoreLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.fillMaxWidth().testTag("restore_backup_pick_button")
                    )
                }
            }
        }

        preview?.let { p ->
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (strings.isArabic) "معاينة النسخة الاحتياطية" else "Backup Contents Preview", fontWeight = FontWeight.Bold)
                        Text("${if (strings.isArabic) "الملف" else "File"}: ${p.fileName}")
                        Text("${if (strings.isArabic) "التاريخ" else "Exported"}: ${Formatters.formatDateTime(p.exportedAtMillis, strings.isArabic)}")
                        Text("${strings.customers}: ${p.customerCount} | ${strings.transactionHistory}: ${p.transactionCount}")
                        Text("${strings.incomingTransfers}: ${p.transferCount} | ${strings.invoices}: ${p.invoiceCount} | ${strings.products}: ${p.productCount}")
                        StatusPill(
                            text = if (p.isChecksumValid) (if (strings.isArabic) "سلامة الملف مؤكدة" else "Integrity Verified") else "Checksum Invalid",
                            textColor = if (p.isChecksumValid) semantic.success else semantic.danger,
                            backgroundColor = if (p.isChecksumValid) semantic.successContainer else semantic.dangerContainer
                        )
                        if (p.isChecksumValid) {
                            Spacer(Modifier.height(4.dp))
                            PrimaryActionButton(
                                text = if (strings.isArabic) "تأكيد استعادة البيانات" else "Confirm Restore Data",
                                onClick = { showRestoreConfirm = true },
                                containerColor = semantic.warning,
                                modifier = Modifier.fillMaxWidth().testTag("confirm_restore_button")
                            )
                        }
                    }
                }
            }
        }

        restoreResult?.let { res ->
            item {
                LedgerCard {
                    Text(res.message, fontWeight = FontWeight.Bold, color = if (res.success) semantic.success else semantic.danger)
                    if (res.success) {
                        Text("${strings.customers}: ${res.customersRestored} | ${strings.transactionHistory}: ${res.transactionsRestored}")
                    }
                }
            }
        }

        item { Text(if (strings.isArabic) "سجل النسخ الاحتياطي" else "Backup History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (history.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(history, key = { it.id }) { item ->
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("${item.action} • ${item.fileName}", fontWeight = FontWeight.Bold)
                            Text("${item.customerCount} customers • ${Formatters.formatDateTime(item.timestampMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                        }
                        StatusPill(item.status, if (item.status == "SUCCESS") semantic.success else semantic.danger, if (item.status == "SUCCESS") semantic.successContainer else semantic.dangerContainer)
                    }
                }
            }
        }
    }

    if (showRestoreConfirm) {
        ConfirmActionDialog(
            title = if (strings.isArabic) "تأكيد الاستعادة" else "Confirm Restore",
            message = if (strings.isArabic) "سيتم استبدال البيانات الحالية بمحتوى النسخة الاحتياطية المختارة. هل تريد المتابعة؟" else "This will safely replace current data with the verified backup contents. Continue?",
            confirmText = strings.confirm,
            dismissText = strings.cancel,
            onConfirm = {
                showRestoreConfirm = false
                onRequestSensitiveAuth(
                    if (strings.isArabic) "تأكيد البصمة لاستعادة النسخة الاحتياطية" else "Verify biometrics to restore backup"
                ) {
                    vm.confirmRestoreBackup()
                }
            },
            onDismiss = { showRestoreConfirm = false }
        )
    }
}

@Composable
fun ImportLogsScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val importLogs by vm.importHistory.collectAsStateWithLifecycle()
    val backupLogs by vm.backupHistory.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val errorLogs by vm.technicalErrors.collectAsStateWithLifecycle()

    var tab by remember { mutableStateOf("IMPORT") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(strings.importLogs, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == "IMPORT", onClick = { tab = "IMPORT" }, label = { Text(if (strings.isArabic) "سجل الاستيراد" else "Imports") })
                FilterChip(selected = tab == "BACKUP", onClick = { tab = "BACKUP" }, label = { Text(if (strings.isArabic) "النسخ الاحتياطي" else "Backups") })
                FilterChip(selected = tab == "AUDIT", onClick = { tab = "AUDIT" }, label = { Text(if (strings.isArabic) "سجل التدقيق" else "Audit Log") })
                FilterChip(selected = tab == "ERRORS", onClick = { tab = "ERRORS" }, label = { Text("${if (strings.isArabic) "الأخطاء التقنية" else "Tech Errors"} (${errorLogs.size})") })
            }
        }

        when (tab) {
            "IMPORT" -> {
                if (importLogs.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
                else items(importLogs, key = { it.id }) { imp ->
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${imp.fileName} (${imp.fileType})", fontWeight = FontWeight.Bold)
                                StatusPill(imp.status, if (imp.status == "SUCCESS") semantic.success else semantic.warning, if (imp.status == "SUCCESS") semantic.successContainer else semantic.warningContainer)
                            }
                            Text("Rows: ${imp.totalRows} | +Customers: ${imp.importedCustomers} | +Tx: ${imp.importedTransactions} | Dup: ${imp.skippedDuplicates} | Err: ${imp.errorCount}", style = MaterialTheme.typography.bodySmall)
                            if (imp.errorDetails.isNotBlank()) {
                                Text(imp.errorDetails, style = MaterialTheme.typography.labelSmall, color = semantic.danger)
                            }
                        }
                    }
                }
            }
            "BACKUP" -> {
                if (backupLogs.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
                else items(backupLogs, key = { it.id }) { b ->
                    LedgerCard {
                        Text("${b.action} • ${b.fileName} (${b.status})", fontWeight = FontWeight.Bold)
                        Text("${b.message} • ${Formatters.formatDateTime(b.timestampMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            "ERRORS" -> {
                if (errorLogs.isNotEmpty()) {
                    item {
                        SecondaryActionButton(
                            text = if (strings.isArabic) "مسح سجل الأخطاء التقنية" else "Clear Error Logs",
                            onClick = { vm.clearTechnicalErrors() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                if (errorLogs.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
                else items(errorLogs, key = { it.id }) { err ->
                    LedgerCard {
                        Text(err.source, fontWeight = FontWeight.Bold, color = semantic.danger)
                        Text(err.message, style = MaterialTheme.typography.bodySmall)
                        Text(Formatters.formatDateTime(err.timestampMillis, strings.isArabic), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            else -> {
                if (auditLogs.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
                else items(auditLogs, key = { it.id }) { a ->
                    LedgerCard {
                        Text("${a.actionType} • ${a.entityType}", fontWeight = FontWeight.Bold)
                        Text(a.summary, style = MaterialTheme.typography.bodySmall)
                        Text(Formatters.formatDateTime(a.timestampMillis, strings.isArabic), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
