package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cloud.findActivity
import com.example.ocr.OcrDocumentKind
import com.example.permissions.AndroidSettingsManager
import com.example.permissions.AppPermissionId
import com.example.permissions.PermissionGrantStatus
import com.example.ui.MainViewModel
import com.example.ui.components.DatePickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.InvoicesRoute
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings

@Composable
fun OcrScannerScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit = {}
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val ocrResult by vm.ocrStructuredResult.collectAsStateWithLifecycle()
    val validation by vm.schemaValidationReport.collectAsStateWithLifecycle()
    val importReport by vm.lastImportReport.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val permState by vm.permissionUiState.collectAsStateWithLifecycle()
    val cameraPermState = permState.stateFor(AppPermissionId.CAMERA)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshPermissions(activity)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = pendingCameraUri
        if (captured && uri != null) {
            vm.scanPaperDocumentUri(uri, "camera_invoice_${System.currentTimeMillis()}.jpg")
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val item = vm.onPermissionResult(Manifest.permission.CAMERA, granted, activity)
        if (granted) {
            vm.suppressNextBackgroundLock()
            val uri = vm.createOcrCameraCaptureUri()
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            val permDenied = item?.status == PermissionGrantStatus.PERMANENTLY_DENIED
            vm.postMessage(
                if (strings.isArabic) {
                    if (permDenied) "تم رفض صلاحية الكاميرا نهائياً؛ يمكنك اختيار صورة من المعرض أو فتح الإعدادات."
                    else "تم رفض صلاحية الكاميرا؛ استخدم المعرض أو الإدخال اليدوي."
                } else {
                    if (permDenied) "Camera permanently denied; use Photo Picker, manual invoice entry, or App Settings."
                    else "Camera permission denied; use Gallery Photo Picker or Manual Invoice entry."
                }
            )
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            vm.scanPaperDocumentUri(uri)
        }
    }

    // Editable invoice review state synced when a new OCR result arrives
    var merchantName by remember(ocrResult) { mutableStateOf(ocrResult?.invoice?.merchantName.orEmpty()) }
    var partyName by remember(ocrResult) { mutableStateOf(ocrResult?.invoice?.partyName.orEmpty()) }
    var phone by remember(ocrResult) { mutableStateOf(ocrResult?.invoice?.phone.orEmpty()) }
    var invoiceNumber by remember(ocrResult) { mutableStateOf(ocrResult?.invoice?.invoiceNumber.orEmpty()) }
    var dateMillis by remember(ocrResult) { mutableStateOf(ocrResult?.invoice?.dateMillis) }
    var totalStr by remember(ocrResult) {
        val v = ocrResult?.invoice?.totalAmount ?: 0.0
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }
    var paidStr by remember(ocrResult) {
        val v = ocrResult?.invoice?.paidAmount ?: 0.0
        mutableStateOf(if (v > 0.0) v.toString() else "")
    }

    LaunchedEffect(ocrResult) {
        ocrResult?.invoice?.let { inv ->
            merchantName = inv.merchantName.ifBlank { inv.partyName }
            partyName = inv.partyName
            phone = inv.phone
            invoiceNumber = inv.invoiceNumber
            dateMillis = inv.dateMillis
            totalStr = if (inv.totalAmount > 0.0) inv.totalAmount.toString() else ""
            paidStr = if (inv.paidAmount > 0.0) inv.paidAmount.toString() else ""
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.ocrScanner, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (strings.isArabic)
                    "التقط صورة فاتورة ورقية أو دفتر حسابات لاستخراج البنود والمبالغ وتحويلها إلى فاتورة أو قيود محاسبية داخل قاعدة البيانات."
                else
                    "Capture or pick paper invoices and accounting records with Google ML Kit Text Recognition to extract structured invoices and ledger entries.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val hasCamHardware = cameraPermState?.isHardwareSupported != false
                    PrimaryActionButton(
                        text = if (strings.isArabic) "التقاط صورة بالكاميرا (OCR)" else "Capture Paper Invoice (Camera)",
                        icon = Icons.Default.CameraAlt,
                        enabled = hasCamHardware,
                        onClick = {
                            when {
                                !vm.permissionManager.hasCameraHardware() -> {
                                    vm.postMessage(if (strings.isArabic) "لا توجد كاميرا متاحة على هذا الجهاز" else "No camera hardware available on this device")
                                }
                                vm.permissionManager.hasCameraPermission() -> {
                                    vm.suppressNextBackgroundLock()
                                    val uri = vm.createOcrCameraCaptureUri()
                                    pendingCameraUri = uri
                                    cameraLauncher.launch(uri)
                                }
                                cameraPermState?.status == PermissionGrantStatus.PERMANENTLY_DENIED -> {
                                    vm.postMessage(if (strings.isArabic) "صلاحية الكاميرا مرفوضة نهائياً؛ افتح الإعدادات أو أنشئ الفاتورة يدوياً." else "Camera permission permanently denied; open Android Settings or enter invoice manually.")
                                }
                                else -> {
                                    vm.markPermissionRequested(Manifest.permission.CAMERA)
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("ocr_camera_capture_button")
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "اختيار صورة من المعرض" else "Select Invoice Photo from Gallery",
                        icon = Icons.Default.PhotoLibrary,
                        onClick = {
                            vm.suppressNextBackgroundLock()
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("ocr_gallery_pick_button")
                    )
                    if (!hasCamHardware || cameraPermState?.status == PermissionGrantStatus.PERMANENTLY_DENIED) {
                        StatusPill(
                            text = if (!hasCamHardware) {
                                if (strings.isArabic) "الكاميرا غير متوفرة — استخدم المعرض أو الإدخال اليدوي" else "No camera hardware — use Photo Picker or Manual Entry"
                            } else {
                                if (strings.isArabic) "صلاحية الكاميرا مرفوضة نهائياً" else "Camera permission permanently denied"
                            },
                            textColor = semantic.warning,
                            backgroundColor = semantic.warningContainer
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (cameraPermState?.status == PermissionGrantStatus.PERMANENTLY_DENIED) {
                                OutlinedButton(
                                    onClick = { AndroidSettingsManager.openAppSettings(context) },
                                    modifier = Modifier.weight(1f).testTag("ocr_camera_settings_btn")
                                ) {
                                    Text(if (strings.isArabic) "فتح الإعدادات" else "Open Settings")
                                }
                            }
                            OutlinedButton(
                                onClick = { onNavigate(InvoicesRoute(openNewForm = true)) },
                                modifier = Modifier.weight(1f).testTag("ocr_manual_invoice_fallback_btn")
                            ) {
                                Text(if (strings.isArabic) "إدخال فاتورة يدوياً" else "Manual Invoice")
                            }
                        }
                    }
                }
            }
        }

        if (isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        val currentOcr = ocrResult
        if (currentOcr == null) {
            item {
                EmptyStateCard(
                    title = if (strings.isArabic) "جاهز لمسح الفواتير والسجلات" else "Ready to Scan Paper Records",
                    subtitle = if (strings.isArabic)
                        "استخدم الكاميرا أو اختر صورة فاتورة ليتم تحليلها فورياً دون إنترنت عبر ML Kit."
                    else
                        "Capture an invoice or select a photo to recognize text offline using ML Kit and structure it for the Room ledger.",
                    icon = Icons.Default.DocumentScanner
                )
            }
        } else {
            currentOcr.previewBitmap?.let { bmp ->
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(currentOcr.sourceName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(
                                    text = if (strings.isArabic) currentOcr.documentKind.labelAr else currentOcr.documentKind.labelEn,
                                    textColor = MaterialTheme.colorScheme.primary,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            }
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = strings.ocrScanner,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 220.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Text(
                                currentOcr.confidenceNotes,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Structured Invoice / Record Form Card
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                if (strings.isArabic) "البيانات المستخرجة المهيكلة" else "Structured Invoice / Record Data",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedTextField(
                            value = merchantName,
                            onValueChange = { merchantName = it },
                            label = { Text(if (strings.isArabic) "التاجر / المتجر" else "Merchant / Store") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("ocr_merchant_field")
                        )
                        OutlinedTextField(
                            value = partyName,
                            onValueChange = { partyName = it },
                            label = { Text(strings.fullName) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("ocr_party_name_field")
                        )
                        DatePickerField(
                            label = strings.date,
                            selectedMillis = dateMillis,
                            onDateSelected = { dateMillis = it },
                            modifier = Modifier.testTag("ocr_date_field")
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = phone,
                                onValueChange = { phone = it },
                                label = { Text(strings.phoneNumber) },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("ocr_phone_field")
                            )
                            OutlinedTextField(
                                value = invoiceNumber,
                                onValueChange = { invoiceNumber = it },
                                label = { Text(if (strings.isArabic) "رقم الفاتورة" else "Invoice #") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("ocr_invoice_num_field")
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = totalStr,
                                onValueChange = { totalStr = it },
                                label = { Text(if (strings.isArabic) "الإجمالي" else "Total Amount") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("ocr_total_field")
                            )
                            OutlinedTextField(
                                value = paidStr,
                                onValueChange = { paidStr = it },
                                label = { Text(if (strings.isArabic) "المدفوع" else "Paid Amount") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("ocr_paid_field")
                            )
                        }

                        if (currentOcr.invoice.items.isNotEmpty()) {
                            HorizontalDivider()
                            Text(
                                if (strings.isArabic) "البنود المستخرجة (${currentOcr.invoice.items.size}):" else "Extracted Line Items (${currentOcr.invoice.items.size}):",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge
                            )
                            currentOcr.invoice.items.forEach { item ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${item.name} × ${item.quantity}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                    Text("${item.lineTotal}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }

                        if (currentOcr.documentKind != OcrDocumentKind.LEDGER_TABLE) {
                            fun buildEditedOcrInvoice() = currentOcr.invoice.copy(
                                merchantName = merchantName.trim(),
                                partyName = partyName.trim().ifBlank { merchantName.trim() },
                                phone = phone.trim(),
                                invoiceNumber = invoiceNumber.trim(),
                                dateMillis = dateMillis,
                                totalAmount = Formatters.parseAmount(totalStr) ?: currentOcr.invoice.totalAmount,
                                paidAmount = Formatters.parseAmount(paidStr) ?: currentOcr.invoice.paidAmount
                            )

                            PrimaryActionButton(
                                text = if (strings.isArabic) "تعبئة في فاتورة جديدة" else "Populate in New Invoice",
                                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                                onClick = {
                                    vm.prepareNewInvoiceFromOcr(buildEditedOcrInvoice(), currentOcr.confidenceNotes)
                                    onNavigate(InvoicesRoute(openNewForm = true))
                                },
                                modifier = Modifier.fillMaxWidth().testTag("ocr_populate_invoice_button")
                            )

                            SecondaryActionButton(
                                text = if (strings.isArabic) "حفظ كفاتورة في الدفتر" else "Save as Ledger Invoice",
                                icon = Icons.Default.CheckCircle,
                                onClick = {
                                    vm.saveOcrInvoiceToRoom(buildEditedOcrInvoice(), existingCustomerId = null) {
                                        onNavigate(InvoicesRoute())
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("ocr_save_invoice_button")
                            )
                        }

                        SecondaryActionButton(
                            text = if (strings.isArabic) "تحقق ودمج السجلات في Room" else "Validate & Merge Records to Room",
                            icon = Icons.AutoMirrored.Filled.MergeType,
                            enabled = currentOcr.ledgerRows.isNotEmpty(),
                            onClick = { vm.mergeOcrStructuredRowsToRoom() },
                            modifier = Modifier.fillMaxWidth().testTag("ocr_merge_ledger_button")
                        )
                    }
                }
            }

            validation?.let { v ->
                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                text = v.summary,
                                textColor = if (v.isSafeToMerge) semantic.success else semantic.danger,
                                backgroundColor = if (v.isSafeToMerge) semantic.successContainer else semantic.dangerContainer
                            )
                            v.checks.forEach { chk ->
                                Text(
                                    "${if (chk.passed) "✓" else "✕"} ${chk.checkName}: ${chk.details}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (chk.passed) semantic.success else semantic.danger
                                )
                            }
                        }
                    }
                }
            }

            importReport?.let { rep ->
                item {
                    LedgerCard {
                        Text(
                            if (strings.isArabic)
                                "تم الدمج: +${rep.importedCustomers} عميل، +${rep.importedTransactions} معاملة"
                            else
                                "Merged: +${rep.importedCustomers} customers, +${rep.importedTransactions} transactions",
                            fontWeight = FontWeight.Bold,
                            color = if (rep.success) semantic.success else semantic.danger
                        )
                    }
                }
            }

            if (currentOcr.ledgerRows.isNotEmpty()) {
                item {
                    Text(
                        if (strings.isArabic) "معاينة سجلات الدفتر المستخرجة (${currentOcr.ledgerRows.size})" else "Extracted Ledger Rows (${currentOcr.ledgerRows.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                items(currentOcr.ledgerRows.take(20)) { row ->
                    LedgerCard {
                        Text(
                            row.entries.filter { it.value.isNotBlank() }.joinToString(" | ") { "${it.key}: ${it.value}" },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (strings.isArabic) "النص الخام المعرف عبر ML Kit:" else "Raw Recognized Text (ML Kit):",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            currentOcr.rawText.ifBlank { "(No text detected)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
