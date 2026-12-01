package com.example.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.cloud.findActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.AccountEntity
import com.example.models.AccountType
import com.example.models.CustomerStatus
import com.example.models.InvoiceEntity
import com.example.models.InvoiceLineItem
import com.example.models.PaymentMethod
import com.example.models.RecurringInvoiceEntity
import com.example.models.TransferCompany
import com.example.models.TransferEntity
import com.example.models.TransferStatus
import com.example.models.VoucherEntity
import com.example.ui.MainViewModel
import com.example.ui.components.CustomerSelectorField
import com.example.ui.components.DatePickerField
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
fun TransfersScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val transfers by vm.allTransfers.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    val activeCustomers = remember(customers) { customers.filter { it.customer.status == CustomerStatus.ACTIVE.name } }
    var statusFilter by remember { mutableStateOf("ALL") }
    var showAddForm by remember { mutableStateOf(false) }

    var company by remember { mutableStateOf(TransferCompany.AL_NAJM) }
    var refNum by remember { mutableStateOf("") }
    var senderName by remember { mutableStateOf("") }
    var beneficiaryName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var linkedCustomerId by remember { mutableStateOf<Long?>(null) }
    var notes by remember { mutableStateOf("") }

    var confirmTargetTransfer by remember { mutableStateOf<TransferEntity?>(null) }
    var confirmCustomerId by remember { mutableStateOf<Long?>(null) }
    var confirmAccountId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(accounts, confirmTargetTransfer) {
        if (confirmAccountId == null || accounts.none { it.account.id == confirmAccountId }) {
            confirmAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
        }
    }

    val filtered = remember(transfers, statusFilter) {
        if (statusFilter == "ALL") transfers else transfers.filter { it.status == statusFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.incomingTransfers, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                PrimaryActionButton(
                    text = if (showAddForm) strings.cancel else (if (strings.isArabic) "حوالة جديدة" else "New Transfer"),
                    icon = Icons.Default.Add,
                    onClick = { showAddForm = !showAddForm }
                )
            }
        }

        if (showAddForm) {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (strings.isArabic) "شركة التحويل" else "Transfer Company", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TransferCompany.entries.forEach { tc ->
                                FilterChip(
                                    selected = company == tc,
                                    onClick = { company = tc },
                                    label = { Text(if (strings.isArabic) tc.labelAr else tc.labelEn) }
                                )
                            }
                        }
                        OutlinedTextField(refNum, { refNum = it }, label = { Text("${strings.referenceNumber} *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(senderName, { senderName = it }, label = { Text(if (strings.isArabic) "اسم المرسل *" else "Sender Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(beneficiaryName, { beneficiaryName = it }, label = { Text(if (strings.isArabic) "اسم المستفيد" else "Beneficiary Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(phone, { phone = it }, label = { Text(strings.phoneNumber) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(amountText, { amountText = it }, label = { Text("${strings.amount} *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                        DatePickerField(strings.date, dateMillis, { dateMillis = it })
                        CustomerSelectorField(activeCustomers, linkedCustomerId, { linkedCustomerId = it.customer.id }, if (strings.isArabic) "ربط بعميل (اختياري)" else "Link Customer (Optional)")
                        OutlinedTextField(notes, { notes = it }, label = { Text(strings.notes) }, modifier = Modifier.fillMaxWidth())
                        PrimaryActionButton(
                            text = strings.save,
                            onClick = {
                                val amt = Formatters.parseAmount(amountText)
                                when {
                                    refNum.isBlank() || senderName.isBlank() -> vm.postMessage(if (strings.isArabic) "أدخل الرقم المرجعي واسم المرسل" else "Enter reference and sender")
                                    amt == null || amt <= 0.0 -> vm.postMessage(if (strings.isArabic) "المبلغ غير صالح" else "Invalid amount")
                                    else -> vm.addTransfer(
                                        TransferEntity(
                                            company = company.name,
                                            referenceNumber = refNum,
                                            senderName = senderName,
                                            beneficiaryName = beneficiaryName,
                                            phone = phone,
                                            amount = amt,
                                            currencyCode = settings.defaultCurrencyCode,
                                            dateMillis = dateMillis,
                                            linkedCustomerId = linkedCustomerId,
                                            notes = notes
                                        )
                                    ) {
                                        showAddForm = false
                                        refNum = ""; senderName = ""; beneficiaryName = ""; phone = ""; amountText = ""; notes = ""
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("ALL", TransferStatus.PENDING.name, TransferStatus.CONFIRMED.name, TransferStatus.REJECTED.name).forEach { st ->
                    FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                }
            }
        }

        if (filtered.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(filtered, key = { it.id }) { tr ->
                val companyLabel = TransferCompany.entries.firstOrNull { it.name == tr.company }?.let {
                    if (strings.isArabic) it.labelAr else it.labelEn
                } ?: tr.company
                val stColor = when (tr.status) {
                    TransferStatus.CONFIRMED.name -> semantic.success
                    TransferStatus.REJECTED.name -> semantic.danger
                    else -> semantic.warning
                }
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("$companyLabel • #${tr.referenceNumber}", fontWeight = FontWeight.Bold)
                            Text("${tr.senderName} -> ${tr.beneficiaryName.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall)
                            Text(Formatters.formatDate(tr.dateMillis, strings.isArabic), style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.formatAmount(tr.amount, currency), fontWeight = FontWeight.Bold)
                            StatusPill(tr.status, stColor, stColor.copy(alpha = 0.14f))
                        }
                    }
                    if (tr.status == TransferStatus.PENDING.name) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryActionButton(
                                text = if (strings.isArabic) "تأكيد وتحويل لدفعة" else "Confirm to Payment",
                                icon = Icons.Default.CheckCircle,
                                containerColor = semantic.success,
                                onClick = {
                                    confirmTargetTransfer = tr
                                    confirmCustomerId = tr.linkedCustomerId ?: activeCustomers.firstOrNull()?.customer?.id
                                    confirmAccountId = accounts.firstOrNull()?.account?.id
                                },
                                modifier = Modifier.weight(1f)
                            )
                            SecondaryActionButton(
                                text = if (strings.isArabic) "رفض" else "Reject",
                                icon = Icons.Default.Close,
                                onClick = { vm.rejectTransfer(tr) }
                            )
                        }
                    }
                }
            }
        }
    }

    confirmTargetTransfer?.let { transfer ->
        AlertDialog(
            onDismissRequest = { confirmTargetTransfer = null },
            title = { Text(if (strings.isArabic) "تأكيد استلام الحوالة كدفعة" else "Confirm Transfer as Payment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${transfer.company} #${transfer.referenceNumber} (${Formatters.formatAmount(transfer.amount, currency)})", fontWeight = FontWeight.Bold)
                    CustomerSelectorField(activeCustomers, confirmCustomerId, { confirmCustomerId = it.customer.id }, if (strings.isArabic) "العميل المستفيد *" else "Customer *")
                    if (accounts.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            accounts.forEach { acc ->
                                FilterChip(
                                    selected = confirmAccountId == acc.account.id,
                                    onClick = { confirmAccountId = acc.account.id },
                                    label = { Text(acc.account.name) }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cid = confirmCustomerId
                    if (cid != null) {
                        vm.confirmTransferAsPayment(transfer, cid, confirmAccountId)
                        confirmTargetTransfer = null
                    }
                }) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { confirmTargetTransfer = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun InvoicesScreen(
    vm: MainViewModel,
    preselectedCustomerId: Long = -1L,
    initialOpenNewForm: Boolean = false
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val invoices by vm.invoices.collectAsStateWithLifecycle()
    val recurringInvoices by vm.recurringInvoices.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val products by vm.products.collectAsStateWithLifecycle()
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val allTransactions by vm.allTransactions.collectAsStateWithLifecycle()
    val pendingOcrDraft by vm.pendingInvoiceOcrDraft.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val activeCustomers = remember(customers) { customers.filter { it.customer.status == CustomerStatus.ACTIVE.name } }

    var showForm by remember(initialOpenNewForm) { mutableStateOf(initialOpenNewForm) }
    var editingInvoiceId by remember { mutableStateOf<Long?>(null) }
    var selectedCustomerId by remember(preselectedCustomerId) { mutableStateOf(preselectedCustomerId.takeIf { it > 0L }) }
    var merchantNameInput by remember { mutableStateOf("") }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(accounts) {
        if (selectedAccountId == null || accounts.none { it.account.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
        }
    }

    LaunchedEffect(preselectedCustomerId, activeCustomers) {
        if (preselectedCustomerId > 0L && editingInvoiceId == null) {
            selectedCustomerId = preselectedCustomerId
            val matched = activeCustomers.firstOrNull { it.customer.id == preselectedCustomerId }
            if (matched != null && merchantNameInput.isBlank()) {
                merchantNameInput = matched.customer.fullName
            }
        }
    }
    var discountText by remember { mutableStateOf("0") }
    var taxText by remember { mutableStateOf("0") }
    var paidText by remember { mutableStateOf("0") }
    var invoiceDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dueDateMillis by remember { mutableStateOf<Long?>(null) }
    var notes by remember { mutableStateOf("") }
    var sendSmsOnSave by remember { mutableStateOf(true) }
    var ocrPrefillBanner by remember { mutableStateOf<String?>(null) }
    var pendingReceiptCameraUri by remember { mutableStateOf<Uri?>(null) }

    val receiptCameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val uri = pendingReceiptCameraUri
        if (captured && uri != null) {
            vm.scanReceiptForNewInvoice(uri, "receipt_${System.currentTimeMillis()}.jpg")
        }
    }
    val receiptCameraPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val activity = context.findActivity()
        val item = vm.onPermissionResult(Manifest.permission.CAMERA, granted, activity)
        if (granted) {
            vm.suppressNextBackgroundLock()
            val uri = vm.createOcrCameraCaptureUri()
            pendingReceiptCameraUri = uri
            receiptCameraLauncher.launch(uri)
        } else {
            val permDenied = item?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED
            vm.postMessage(
                if (strings.isArabic) {
                    if (permDenied) "صلاحية الكاميرا مرفوضة نهائياً؛ افتح الإعدادات أو أدخل بيانات الفاتورة يدوياً."
                    else "تم رفض صلاحية الكاميرا؛ استخدم المعرض أو الإدخال اليدوي."
                } else {
                    if (permDenied) "Camera permission permanently denied; open App Settings or enter invoice manually."
                    else "Camera permission denied; pick a photo or enter invoice manually."
                }
            )
        }
    }
    val receiptGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            vm.scanReceiptForNewInvoice(uri)
        }
    }

    // Recurring Monthly Invoice Section State
    var showRecurringSection by remember { mutableStateOf(false) }
    var recTitle by remember { mutableStateOf("") }
    var recCustomerId by remember(preselectedCustomerId) { mutableStateOf(preselectedCustomerId.takeIf { it > 0L }) }
    var recDayText by remember { mutableStateOf("1") }
    var recItemName by remember { mutableStateOf("") }
    var recItemQty by remember { mutableStateOf("1") }
    var recItemPrice by remember { mutableStateOf("") }
    var recNotes by remember { mutableStateOf("") }

    var pendingSavePdfInvoice by remember { mutableStateOf<InvoiceEntity?>(null) }
    val saveInvoicePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val inv = pendingSavePdfInvoice
        pendingSavePdfInvoice = null
        if (uri != null && inv != null) {
            val decodedItems = runCatching {
                kotlinx.serialization.json.Json.decodeFromString<List<InvoiceLineItem>>(inv.itemsJson)
            }.getOrDefault(emptyList())
            val custPhone = customers.firstOrNull { it.customer.id == inv.customerId }?.customer?.phone.orEmpty()
            val appSettings = vm.settings.value
            val syncPrefs = vm.syncPreferences.value
            context.contentResolver.openOutputStream(uri)?.use { out ->
                vm.pdfGenerator.exportInvoiceDocumentPdf(
                    output = out,
                    invoice = inv,
                    items = decodedItems,
                    customerPhone = custPhone,
                    storeName = appSettings.storeName.ifBlank { "Smart Ledger" },
                    storePhone = appSettings.contactPhone,
                    currencySymbol = currency,
                    isArabic = strings.isArabic,
                    storeAddress = syncPrefs.merchantAddress,
                    storeLogoPath = syncPrefs.merchantLogoPath
                )
            }
            vm.postMessage(if (strings.isArabic) "تم حفظ الفاتورة بصيغة PDF" else "Invoice PDF saved to device")
        }
    }

    var itemName by remember { mutableStateOf("") }
    var itemQty by remember { mutableStateOf("1") }
    var itemPrice by remember { mutableStateOf("") }
    var selectedProductId by remember { mutableStateOf<Long?>(null) }
    val lineItems = remember { mutableStateListOf<InvoiceLineItem>() }

    fun resetForm() {
        editingInvoiceId = null
        selectedCustomerId = null
        merchantNameInput = ""
        selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
            ?: accounts.firstOrNull()?.account?.id
        discountText = "0"
        taxText = "0"
        paidText = "0"
        invoiceDateMillis = System.currentTimeMillis()
        dueDateMillis = null
        notes = ""
        lineItems.clear()
        itemName = ""
        itemQty = "1"
        itemPrice = ""
        selectedProductId = null
        sendSmsOnSave = true
        ocrPrefillBanner = null
    }

    LaunchedEffect(pendingOcrDraft) {
        val draft = pendingOcrDraft ?: return@LaunchedEffect
        editingInvoiceId = null
        selectedCustomerId = draft.matchedCustomerId
        merchantNameInput = draft.merchantName.ifBlank {
            activeCustomers.firstOrNull { it.customer.id == draft.matchedCustomerId }?.customer?.fullName.orEmpty()
        }
        discountText = if (draft.discount > 0.0) draft.discount.toString() else "0"
        taxText = if (draft.tax > 0.0) draft.tax.toString() else "0"
        paidText = if (draft.paidAmount > 0.0) draft.paidAmount.toString() else "0"
        invoiceDateMillis = draft.dateMillis ?: System.currentTimeMillis()
        dueDateMillis = draft.dueDateMillis
        notes = draft.notes
        lineItems.clear()
        lineItems.addAll(draft.items)
        itemName = ""
        itemQty = "1"
        itemPrice = ""
        selectedProductId = null
        sendSmsOnSave = draft.matchedCustomerId != null
        val merchantLabel = draft.merchantName.ifBlank { "—" }
        val dateLabel = Formatters.formatDate(invoiceDateMillis, strings.isArabic)
        val totalLabel = Formatters.formatAmount(draft.totalAmount, currency)
        ocrPrefillBanner = if (strings.isArabic) {
            "تم مسح الإيصال بـ ML Kit: $merchantLabel • $dateLabel • $totalLabel"
        } else {
            "ML Kit Receipt Parsed: $merchantLabel • $dateLabel • $totalLabel"
        }
        showForm = true
        vm.consumeInvoiceOcrDraft()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.invoices, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    PrimaryActionButton(
                        text = if (showForm) strings.cancel else (if (strings.isArabic) "فاتورة جديدة" else "New Invoice"),
                        icon = Icons.Default.Add,
                        onClick = {
                            if (showForm) {
                                showForm = false
                                resetForm()
                            } else {
                                resetForm()
                                if (preselectedCustomerId > 0L) {
                                    selectedCustomerId = preselectedCustomerId
                                    merchantNameInput = activeCustomers.firstOrNull { it.customer.id == preselectedCustomerId }?.customer?.fullName.orEmpty()
                                }
                                showForm = true
                            }
                        },
                        modifier = Modifier.testTag("invoice_new_toggle_btn")
                    )
                }
                SecondaryActionButton(
                    text = if (strings.isArabic) "الفواتير الدورية الشهرية (${recurringInvoices.size})" else "Monthly Recurring Invoices (${recurringInvoices.size})",
                    icon = Icons.Default.Repeat,
                    onClick = { showRecurringSection = !showRecurringSection },
                    modifier = Modifier.fillMaxWidth().testTag("recurring_invoices_toggle_btn")
                )
            }
        }

        if (showRecurringSection) {
            item {
                LedgerCard(modifier = Modifier.testTag("recurring_invoices_card")) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (strings.isArabic) "جدولة الفواتير الدورية الشهرية (WorkManager)" else "Schedule Monthly Recurring Invoices",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (strings.isArabic) "تُصدر تلقائياً في اليوم المحدد من كل شهر (مع مطابقة الأيام لنهاية الشهر)." else "Automatically generates monthly invoices on your chosen day of month via WorkManager.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = recTitle,
                            onValueChange = { recTitle = it },
                            label = { Text(if (strings.isArabic) "عنوان الاشتراك / الفاتورة *" else "Schedule Title *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("recurring_title_input")
                        )
                        CustomerSelectorField(
                            activeCustomers,
                            recCustomerId,
                            { recCustomerId = it.customer.id },
                            if (strings.isArabic) "العميل *" else "Customer *"
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = recDayText,
                                onValueChange = { recDayText = it },
                                label = { Text(if (strings.isArabic) "يوم الشهر (1-31)" else "Day of Month (1-31)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("recurring_day_input")
                            )
                            OutlinedTextField(
                                value = recItemPrice,
                                onValueChange = { recItemPrice = it },
                                label = { Text(if (strings.isArabic) "المبلغ / السعر *" else "Unit Price *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("recurring_price_input")
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = recItemName,
                                onValueChange = { recItemName = it },
                                label = { Text(if (strings.isArabic) "البند / الخدمة" else "Service / Item") },
                                singleLine = true,
                                modifier = Modifier.weight(2f)
                            )
                            OutlinedTextField(
                                value = recItemQty,
                                onValueChange = { recItemQty = it },
                                label = { Text(if (strings.isArabic) "الكمية" else "Qty") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = recNotes,
                            onValueChange = { recNotes = it },
                            label = { Text(strings.notes) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryActionButton(
                                text = if (strings.isArabic) "حفظ الجدول الشهري" else "Save Monthly Schedule",
                                icon = Icons.Default.Add,
                                onClick = {
                                    val day = recDayText.toIntOrNull()?.coerceIn(1, 31) ?: 1
                                    val price = Formatters.parseAmount(recItemPrice) ?: 0.0
                                    val qty = Formatters.parseAmount(recItemQty) ?: 1.0
                                    val cName = activeCustomers.firstOrNull { it.customer.id == recCustomerId }?.customer?.fullName ?: "Customer"
                                    val itemTitle = recItemName.trim().ifBlank { recTitle.trim() }
                                    when {
                                        recTitle.isBlank() -> vm.postMessage(if (strings.isArabic) "أدخل عنوان الجدول" else "Enter schedule title")
                                        recCustomerId == null -> vm.postMessage(if (strings.isArabic) "اختر العميل" else "Select customer")
                                        price <= 0.0 -> vm.postMessage(if (strings.isArabic) "أدخل مبلغاً أكبر من صفر" else "Enter price > 0")
                                        else -> vm.saveRecurringInvoice(
                                            title = recTitle.trim(),
                                            customerId = recCustomerId,
                                            customerName = cName,
                                            dayOfMonth = day,
                                            items = listOf(InvoiceLineItem(null, itemTitle, qty, price)),
                                            discount = 0.0,
                                            tax = 0.0,
                                            notes = recNotes.trim()
                                        ) {
                                            recTitle = ""; recItemName = ""; recItemPrice = ""; recNotes = ""
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("save_recurring_invoice_btn")
                            )
                            SecondaryActionButton(
                                text = if (strings.isArabic) "فحص وإصدار الآن" else "Run Check Now",
                                onClick = { vm.runRecurringInvoicesNow() },
                                modifier = Modifier.weight(1f).testTag("run_recurring_now_btn")
                            )
                        }

                        if (recurringInvoices.isNotEmpty()) {
                            HorizontalDivider()
                            recurringInvoices.forEach { rec ->
                                val recItems = remember(rec.itemsJson) {
                                    runCatching {
                                        kotlinx.serialization.json.Json.decodeFromString<List<InvoiceLineItem>>(rec.itemsJson)
                                    }.getOrDefault(emptyList())
                                }
                                val recTotal = (recItems.sumOf { it.lineTotal } - rec.discount + rec.tax).coerceAtLeast(0.0)
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${rec.title} • ${rec.customerName}", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${if (strings.isArabic) "يوم" else "Day"} ${rec.dayOfMonth} • ${Formatters.formatAmount(recTotal, currency)}${if (rec.lastGeneratedMonthKey.isNotBlank()) " • ${rec.lastGeneratedMonthKey}" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = rec.enabled,
                                            onCheckedChange = { vm.toggleRecurringInvoice(rec.id, it) }
                                        )
                                        IconButton(onClick = { vm.deleteRecurringInvoice(rec.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showForm && editingInvoiceId == null) {
            item {
                // ML Kit Paper Receipt Auto-Populate Card
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.DocumentScanner,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (strings.isArabic)
                                    "مسح إيصال ورقي بـ ML Kit لتعبئة التاريخ والتاجر والمبلغ"
                                else
                                    "Scan Paper Receipt (ML Kit) to auto-fill Date, Merchant & Total",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecondaryActionButton(
                                text = if (strings.isArabic) "كاميرا" else "Scan Camera",
                                icon = Icons.Default.CameraAlt,
                                onClick = {
                                    val activity = context.findActivity()
                                    val camState = vm.permissionManager.evaluatePermission(com.example.permissions.AppPermissionId.CAMERA, activity)
                                    when {
                                        !vm.permissionManager.hasCameraHardware() -> {
                                            vm.postMessage(if (strings.isArabic) "لا توجد كاميرا في هذا الجهاز" else "No camera hardware available")
                                        }
                                        vm.permissionManager.hasCameraPermission() -> {
                                            vm.suppressNextBackgroundLock()
                                            val uri = vm.createOcrCameraCaptureUri()
                                            pendingReceiptCameraUri = uri
                                            receiptCameraLauncher.launch(uri)
                                        }
                                        camState.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED -> {
                                            com.example.permissions.AndroidSettingsManager.openAppSettings(context)
                                        }
                                        else -> {
                                            vm.markPermissionRequested(Manifest.permission.CAMERA)
                                            receiptCameraPermLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("invoice_scan_receipt_camera_btn")
                            )
                            SecondaryActionButton(
                                text = if (strings.isArabic) "المعرض" else "Pick Photo",
                                icon = Icons.Default.PhotoLibrary,
                                onClick = {
                                    vm.suppressNextBackgroundLock()
                                    receiptGalleryLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.weight(1f).testTag("invoice_scan_receipt_gallery_btn")
                            )
                        }
                        if (isBusy) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().testTag("invoice_ocr_loading")
                            )
                        }
                    }
                }
            }
        }

        if (showForm) {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (editingInvoiceId != null) {
                            Text(
                                if (strings.isArabic) "تعديل الفاتورة #$editingInvoiceId" else "Editing Invoice #$editingInvoiceId",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        ocrPrefillBanner?.let { banner ->
                            Surface(
                                color = semantic.successContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag("invoice_ocr_prefill_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = banner,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = semantic.success,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { ocrPrefillBanner = null }) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = strings.cancel,
                                            tint = semantic.success
                                        )
                                    }
                                }
                            }
                        }

                        CustomerSelectorField(
                            customers = activeCustomers,
                            selectedCustomerId = selectedCustomerId,
                            onSelected = {
                                selectedCustomerId = it.customer.id
                                if (merchantNameInput.isBlank()) {
                                    merchantNameInput = it.customer.fullName
                                }
                            },
                            label = if (strings.isArabic) "العميل" else "Customer"
                        )
                        OutlinedTextField(
                            value = merchantNameInput,
                            onValueChange = { merchantNameInput = it },
                            label = {
                                Text(
                                    if (strings.isArabic) "اسم التاجر / الطرف في الفاتورة"
                                    else "Merchant / Party Name"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("invoice_merchant_name_input")
                        )
                        if (products.isNotEmpty()) {
                            Text(if (strings.isArabic) "اختيار منتج سريع:" else "Quick Pick Product:", style = MaterialTheme.typography.labelMedium)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                products.forEach { p ->
                                    FilterChip(
                                        selected = selectedProductId == p.id,
                                        onClick = {
                                            selectedProductId = p.id
                                            itemName = p.name
                                            itemPrice = p.sellPrice.toString()
                                        },
                                        label = { Text("${p.name} (${p.sellPrice})") }
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(itemName, { itemName = it }, label = { Text(if (strings.isArabic) "الصنف" else "Item") }, modifier = Modifier.weight(2f), singleLine = true)
                            OutlinedTextField(itemQty, { itemQty = it }, label = { Text(if (strings.isArabic) "الكمية" else "Qty") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(itemPrice, { itemPrice = it }, label = { Text(if (strings.isArabic) "السعر" else "Price") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                        }
                        SecondaryActionButton(
                            text = if (strings.isArabic) "إضافة بند للفاتورة" else "Add Line Item",
                            icon = Icons.Default.Add,
                            onClick = {
                                val q = Formatters.parseAmount(itemQty) ?: 0.0
                                val pr = Formatters.parseAmount(itemPrice) ?: 0.0
                                if (itemName.isNotBlank() && q > 0 && pr > 0) {
                                    lineItems.add(InvoiceLineItem(selectedProductId, itemName.trim(), q, pr))
                                    selectedProductId = null; itemName = ""; itemQty = "1"; itemPrice = ""
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        lineItems.forEachIndexed { idx, li ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${li.name} (${li.quantity} × ${li.unitPrice}) = ${Formatters.formatAmount(li.lineTotal, currency)}")
                                TextButton(onClick = { lineItems.removeAt(idx) }) { Text(strings.delete) }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(discountText, { discountText = it }, label = { Text(if (strings.isArabic) "الخصم" else "Discount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(taxText, { taxText = it }, label = { Text(if (strings.isArabic) "الضريبة" else "Tax") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                            OutlinedTextField(paidText, { paidText = it }, label = { Text(if (strings.isArabic) "المدفوع" else "Paid") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                        }
                        if (accounts.isNotEmpty()) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                accounts.forEach { acc ->
                                    FilterChip(
                                        selected = selectedAccountId == acc.account.id,
                                        onClick = { selectedAccountId = acc.account.id },
                                        label = { Text(acc.account.name) }
                                    )
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DatePickerField(
                                label = strings.date,
                                selectedMillis = invoiceDateMillis,
                                onDateSelected = { invoiceDateMillis = it },
                                modifier = Modifier.weight(1f).testTag("invoice_date_field")
                            )
                            DatePickerField(
                                label = strings.dueDate,
                                selectedMillis = dueDateMillis,
                                onDateSelected = { dueDateMillis = it },
                                modifier = Modifier.weight(1f).testTag("invoice_due_date_field")
                            )
                        }
                        OutlinedTextField(notes, { notes = it }, label = { Text(strings.notes) }, modifier = Modifier.fillMaxWidth())

                        val subtotal = lineItems.sumOf { it.lineTotal }
                        val disc = Formatters.parseAmount(discountText) ?: 0.0
                        val tx = Formatters.parseAmount(taxText) ?: 0.0
                        val paidVal = Formatters.parseAmount(paidText) ?: 0.0
                        val grand = (subtotal - disc + tx).coerceAtLeast(0.0)
                        val selectedCustSummary = activeCustomers.firstOrNull { it.customer.id == selectedCustomerId }
                        val previousBal = selectedCustSummary?.currentBalance ?: 0.0
                        val projectedTotalDue = if (editingInvoiceId == null) {
                            previousBal + (grand - paidVal)
                        } else {
                            val prevInv = invoices.firstOrNull { it.id == editingInvoiceId }
                            val prevInvNet = if (prevInv != null && prevInv.customerId == selectedCustomerId) prevInv.totalAmount - prevInv.paidAmount else 0.0
                            previousBal - prevInvNet + (grand - paidVal)
                        }

                        Text("${if (strings.isArabic) "صافي الفاتورة" else "Invoice Total"}: ${Formatters.formatAmount(grand, currency)}", fontWeight = FontWeight.Bold)
                        if (selectedCustSummary != null) {
                            Text(
                                "${if (strings.isArabic) "إجمالي الرصيد المستحق بعد الفاتورة" else "Projected Total Balance Due"}: ${Formatters.formatAmount(projectedTotalDue, currency)}",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (strings.isArabic) "إرسال رسالة SMS بالفاتورة وإجمالي الرصيد المستحق" else "Send SMS with invoice & total balance due",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(checked = sendSmsOnSave, onCheckedChange = { sendSmsOnSave = it })
                            }
                        }

                        PrimaryActionButton(
                            text = if (editingInvoiceId != null) (if (strings.isArabic) "تحديث الفاتورة" else "Update Invoice") else strings.save,
                            onClick = {
                                val cName = merchantNameInput.trim()
                                    .ifBlank { activeCustomers.firstOrNull { it.customer.id == selectedCustomerId }?.customer?.fullName.orEmpty() }
                                    .ifBlank { "Walk-in" }
                                val editId = editingInvoiceId
                                if (editId != null) {
                                    vm.updateInvoice(
                                        invoiceId = editId,
                                        customerId = selectedCustomerId,
                                        customerName = cName,
                                        items = lineItems.toList(),
                                        discount = disc,
                                        tax = tx,
                                        paidAmount = paidVal,
                                        dueDateMillis = dueDateMillis,
                                        notes = notes,
                                        accountId = selectedAccountId,
                                        sendSms = sendSmsOnSave,
                                        dateMillis = invoiceDateMillis
                                    ) {
                                        showForm = false
                                        resetForm()
                                    }
                                } else {
                                    vm.createInvoice(
                                        customerId = selectedCustomerId,
                                        customerName = cName,
                                        items = lineItems.toList(),
                                        discount = disc,
                                        tax = tx,
                                        paidAmount = paidVal,
                                        dueDateMillis = dueDateMillis,
                                        notes = notes,
                                        accountId = selectedAccountId,
                                        sendSms = sendSmsOnSave,
                                        dateMillis = invoiceDateMillis
                                    ) {
                                        showForm = false
                                        resetForm()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("invoice_save_button")
                        )
                    }
                }
            }
        }

        if (invoices.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(invoices, key = { it.id }) { inv ->
                val color = when (inv.status) {
                    "PAID" -> semantic.success
                    "PARTIAL" -> semantic.warning
                    else -> semantic.danger
                }
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${inv.invoiceNumber} • ${inv.customerName}", fontWeight = FontWeight.Bold)
                            Text(Formatters.formatDate(inv.dateMillis, strings.isArabic), style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${if (strings.isArabic) "المدفوع" else "Paid"}: ${Formatters.formatAmount(inv.paidAmount, currency)} | ${if (strings.isArabic) "المتبقي" else "Due"}: ${Formatters.formatAmount((inv.totalAmount - inv.paidAmount).coerceAtLeast(0.0), currency)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.formatAmount(inv.totalAmount, currency), fontWeight = FontWeight.Bold)
                            StatusPill(inv.status, color, color.copy(alpha = 0.14f))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        if (inv.customerId != null) {
                            IconButton(onClick = { vm.sendInvoiceSms(inv.id) }) {
                                Icon(Icons.Default.Sms, contentDescription = strings.sendSms, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = {
                            editingInvoiceId = inv.id
                            selectedCustomerId = inv.customerId
                            merchantNameInput = inv.customerName
                            val matchedTxAccountId = allTransactions.firstOrNull { tx ->
                                (inv.createdDebtId != null && tx.id == inv.createdDebtId) ||
                                    (tx.customerId == inv.customerId &&
                                        (tx.referenceNumber == inv.invoiceNumber || tx.referenceNumber == "${inv.invoiceNumber}-PAY") &&
                                        tx.accountId != null)
                            }?.accountId
                            selectedAccountId = matchedTxAccountId
                                ?: accounts.firstOrNull { it.account.isDefault }?.account?.id
                                ?: accounts.firstOrNull()?.account?.id
                            discountText = inv.discount.toString()
                            taxText = inv.tax.toString()
                            paidText = inv.paidAmount.toString()
                            invoiceDateMillis = inv.dateMillis
                            dueDateMillis = inv.dueDateMillis
                            notes = inv.notes
                            ocrPrefillBanner = null
                            val decoded = runCatching {
                                kotlinx.serialization.json.Json.decodeFromString<List<InvoiceLineItem>>(inv.itemsJson)
                            }.getOrDefault(emptyList())
                            lineItems.clear()
                            lineItems.addAll(decoded)
                            sendSmsOnSave = false
                            showForm = true
                        }) {
                            Icon(Icons.Default.Edit, contentDescription = if (strings.isArabic) "تعديل الفاتورة" else "Edit Invoice", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            pendingSavePdfInvoice = inv
                            saveInvoicePdfLauncher.launch("${inv.invoiceNumber}.pdf")
                        }) {
                            Icon(Icons.Default.SaveAlt, contentDescription = if (strings.isArabic) "حفظ PDF" else "Save PDF", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            val file = vm.pdfGenerator.createTempExportFile("${inv.invoiceNumber}.pdf")
                            val decodedItems = runCatching {
                                kotlinx.serialization.json.Json.decodeFromString<List<InvoiceLineItem>>(inv.itemsJson)
                            }.getOrDefault(emptyList())
                            val custPhone = customers.firstOrNull { it.customer.id == inv.customerId }?.customer?.phone.orEmpty()
                            val appSettings = vm.settings.value
                            val syncPrefs = vm.syncPreferences.value
                            FileOutputStream(file).use { out ->
                                vm.pdfGenerator.exportInvoiceDocumentPdf(
                                    output = out,
                                    invoice = inv,
                                    items = decodedItems,
                                    customerPhone = custPhone,
                                    storeName = appSettings.storeName.ifBlank { "Smart Ledger" },
                                    storePhone = appSettings.contactPhone,
                                    currencySymbol = currency,
                                    isArabic = strings.isArabic,
                                    storeAddress = syncPrefs.merchantAddress,
                                    storeLogoPath = syncPrefs.merchantLogoPath
                                )
                            }
                            vm.pdfGenerator.shareFile(file, "application/pdf", inv.invoiceNumber)
                        }) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = strings.exportPdf, tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { vm.deleteInvoice(inv.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VouchersScreen(
    vm: MainViewModel,
    preselectedCustomerId: Long = -1L,
    initialVoucherType: String = "RECEIPT",
    initialOpenNewForm: Boolean = false
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val vouchers by vm.vouchers.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()
    val activeCustomers = remember(customers) { customers.filter { it.customer.status == CustomerStatus.ACTIVE.name } }

    var showForm by remember(initialOpenNewForm) { mutableStateOf(initialOpenNewForm) }
    var voucherType by remember(initialVoucherType) { mutableStateOf(initialVoucherType) } // RECEIPT or DISBURSEMENT
    var partyName by remember { mutableStateOf("") }
    var selectedCustomerId by remember(preselectedCustomerId) { mutableStateOf(preselectedCustomerId.takeIf { it > 0L }) }
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    var amountText by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var description by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    LaunchedEffect(accounts) {
        if (selectedAccountId == null || accounts.none { it.account.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull { it.account.isDefault }?.account?.id
                ?: accounts.firstOrNull()?.account?.id
        }
    }

    LaunchedEffect(preselectedCustomerId, activeCustomers) {
        if (preselectedCustomerId > 0L) {
            selectedCustomerId = preselectedCustomerId
            val matched = activeCustomers.firstOrNull { it.customer.id == preselectedCustomerId }
            if (matched != null && partyName.isBlank()) {
                partyName = matched.customer.fullName
            }
        }
    }

    var pendingSavePdfVoucher by remember { mutableStateOf<VoucherEntity?>(null) }
    val saveVoucherPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        val v = pendingSavePdfVoucher
        pendingSavePdfVoucher = null
        if (uri != null && v != null) {
            val appSettings = vm.settings.value
            val syncPrefs = vm.syncPreferences.value
            context.contentResolver.openOutputStream(uri)?.use { out ->
                vm.pdfGenerator.generateReportPdf(
                    output = out,
                    title = v.voucherNumber,
                    subtitle = v.partyName,
                    summaryPairs = listOf(
                        "Type" to v.type,
                        strings.amount to Formatters.formatAmount(v.amount, currency),
                        strings.date to Formatters.formatDate(v.dateMillis, strings.isArabic)
                    ),
                    headers = listOf("Voucher", "Party", "Method", "Amount"),
                    rows = listOf(listOf(v.voucherNumber, v.partyName, v.paymentMethod, "${v.amount}")),
                    isArabic = strings.isArabic,
                    storeName = appSettings.storeName.ifBlank { "Smart Ledger" },
                    storeAddress = syncPrefs.merchantAddress,
                    storeLogoPath = syncPrefs.merchantLogoPath
                )
            }
            vm.postMessage(if (strings.isArabic) "تم حفظ السند بصيغة PDF" else "Voucher PDF saved")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.vouchers, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                PrimaryActionButton(
                    text = if (showForm) strings.cancel else (if (strings.isArabic) "سند جديد" else "New Voucher"),
                    icon = Icons.Default.Add,
                    onClick = { showForm = !showForm }
                )
            }
        }

        if (showForm) {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = voucherType == "RECEIPT", onClick = { voucherType = "RECEIPT" }, label = { Text(if (strings.isArabic) "سند قبض" else "Receipt Voucher") })
                            FilterChip(selected = voucherType == "DISBURSEMENT", onClick = { voucherType = "DISBURSEMENT" }, label = { Text(if (strings.isArabic) "سند صرف" else "Disbursement Voucher") })
                        }
                        CustomerSelectorField(activeCustomers, selectedCustomerId, {
                            selectedCustomerId = it.customer.id
                            if (partyName.isBlank()) partyName = it.customer.fullName
                        }, if (strings.isArabic) "ربط بعميل (اختياري)" else "Link Customer (Optional)")
                        OutlinedTextField(partyName, { partyName = it }, label = { Text(if (strings.isArabic) "اسم الجهة / المستفيد *" else "Party Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(amountText, { amountText = it }, label = { Text("${strings.amount} *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text(strings.paymentMethod, style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaymentMethod.entries.forEach { pm ->
                                FilterChip(
                                    selected = method == pm,
                                    onClick = { method = pm },
                                    label = { Text(pm.name) },
                                    modifier = Modifier.testTag("voucher_method_${pm.name.lowercase()}")
                                )
                            }
                        }
                        if (accounts.isNotEmpty()) {
                            Text(strings.accounts, style = MaterialTheme.typography.labelLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                accounts.forEach { acc ->
                                    FilterChip(
                                        selected = selectedAccountId == acc.account.id,
                                        onClick = { selectedAccountId = acc.account.id },
                                        label = { Text(acc.account.name) },
                                        modifier = Modifier.testTag("voucher_account_${acc.account.id}")
                                    )
                                }
                            }
                        }
                        OutlinedTextField(description, { description = it }, label = { Text(strings.description) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(notes, { notes = it }, label = { Text(strings.notes) }, modifier = Modifier.fillMaxWidth())
                        PrimaryActionButton(
                            text = strings.save,
                            onClick = {
                                val amt = Formatters.parseAmount(amountText)
                                when {
                                    partyName.isBlank() -> vm.postMessage(if (strings.isArabic) "أدخل اسم الجهة" else "Enter party name")
                                    amt == null || amt <= 0 -> vm.postMessage(if (strings.isArabic) "المبلغ غير صالح" else "Invalid amount")
                                    else -> vm.createVoucher(voucherType, partyName, selectedCustomerId, selectedAccountId, amt, method.name, description, notes) {
                                        showForm = false; partyName = ""; amountText = ""; description = ""; notes = ""
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (vouchers.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(vouchers, key = { it.id }) { v ->
                val isReceipt = v.type == "RECEIPT"
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${v.voucherNumber} • ${v.partyName}", fontWeight = FontWeight.Bold)
                            Text("${if (isReceipt) (if (strings.isArabic) "سند قبض" else "Receipt") else (if (strings.isArabic) "سند صرف" else "Disbursement")} • ${Formatters.formatDate(v.dateMillis, strings.isArabic)}", style = MaterialTheme.typography.bodySmall)
                            if (v.description.isNotBlank()) Text(v.description, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                Formatters.formatAmount(v.amount, currency),
                                color = if (isReceipt) semantic.success else semantic.danger,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = {
                                pendingSavePdfVoucher = v
                                saveVoucherPdfLauncher.launch("${v.voucherNumber}.pdf")
                            }) {
                                Icon(Icons.Default.SaveAlt, contentDescription = if (strings.isArabic) "حفظ PDF" else "Save PDF", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = {
                                val file = vm.pdfGenerator.createTempExportFile("${v.voucherNumber}.pdf")
                                val appSettings = vm.settings.value
                                val syncPrefs = vm.syncPreferences.value
                                FileOutputStream(file).use { out ->
                                    vm.pdfGenerator.generateReportPdf(
                                        output = out,
                                        title = v.voucherNumber,
                                        subtitle = v.partyName,
                                        summaryPairs = listOf(
                                            "Type" to v.type,
                                            strings.amount to Formatters.formatAmount(v.amount, currency),
                                            strings.date to Formatters.formatDate(v.dateMillis, strings.isArabic)
                                        ),
                                        headers = listOf("Voucher", "Party", "Method", "Amount"),
                                        rows = listOf(listOf(v.voucherNumber, v.partyName, v.paymentMethod, "${v.amount}")),
                                        isArabic = strings.isArabic,
                                        storeName = appSettings.storeName.ifBlank { "Smart Ledger" },
                                        storeAddress = syncPrefs.merchantAddress,
                                        storeLogoPath = syncPrefs.merchantLogoPath
                                    )
                                }
                                vm.pdfGenerator.shareFile(file, "application/pdf", v.voucherNumber)
                            }) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = strings.exportPdf, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccountsScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val accounts by vm.accountsWithBalances.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.CASH) }
    var initialBalText by remember { mutableStateOf("0") }
    var accountNum by remember { mutableStateOf("") }

    var showTransferDialog by remember { mutableStateOf(false) }
    var fromAccId by remember { mutableStateOf<Long?>(null) }
    var toAccId by remember { mutableStateOf<Long?>(null) }
    var transferAmtText by remember { mutableStateOf("") }
    var transferNotes by remember { mutableStateOf("") }

    LaunchedEffect(accounts) {
        if (fromAccId == null || accounts.none { it.account.id == fromAccId }) {
            fromAccId = accounts.firstOrNull()?.account?.id
        }
        if (toAccId == null || accounts.none { it.account.id == toAccId }) {
            toAccId = accounts.firstOrNull { it.account.id != fromAccId }?.account?.id
                ?: accounts.getOrNull(1)?.account?.id
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.accounts, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                if (accounts.size >= 2) {
                    SecondaryActionButton(
                        text = if (strings.isArabic) "تحويل بين الحسابات" else "Transfer",
                        icon = Icons.Default.SwapHoriz,
                        onClick = { showTransferDialog = true }
                    )
                }
            }
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text(if (strings.isArabic) "اسم الحساب / الصندوق *" else "Account Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccountType.entries.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.name) })
                        }
                    }
                    OutlinedTextField(initialBalText, { initialBalText = it }, label = { Text(strings.openingBalance) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(accountNum, { accountNum = it }, label = { Text(if (strings.isArabic) "رقم الحساب" else "Account Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    PrimaryActionButton(
                        text = strings.save,
                        icon = Icons.Default.Add,
                        onClick = {
                            if (name.isBlank()) {
                                vm.postMessage(if (strings.isArabic) "أدخل اسم الحساب" else "Enter account name")
                            } else {
                                vm.saveAccount(
                                    AccountEntity(
                                        name = name.trim(),
                                        type = type.name,
                                        currencyCode = settings.defaultCurrencyCode,
                                        initialBalance = Formatters.parseAmount(initialBalText) ?: 0.0,
                                        accountNumber = accountNum.trim()
                                    )
                                )
                                name = ""; initialBalText = "0"; accountNum = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        items(accounts, key = { it.account.id }) { awb ->
            LedgerCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(awb.account.name, fontWeight = FontWeight.Bold)
                        Text("${awb.account.type} • ${awb.account.currencyCode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        Formatters.formatAmount(awb.currentBalance, currency),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (awb.currentBalance >= 0) semantic.success else semantic.danger
                    )
                }
            }
        }
    }

    if (showTransferDialog) {
        AlertDialog(
            onDismissRequest = { showTransferDialog = false },
            title = { Text(if (strings.isArabic) "تحويل نقدي بين الحسابات" else "Account-to-Account Transfer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "من حساب:" else "From Account:", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        accounts.forEach { acc ->
                            FilterChip(selected = fromAccId == acc.account.id, onClick = { fromAccId = acc.account.id }, label = { Text(acc.account.name) })
                        }
                    }
                    Text(if (strings.isArabic) "إلى حساب:" else "To Account:", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        accounts.forEach { acc ->
                            FilterChip(selected = toAccId == acc.account.id, onClick = { toAccId = acc.account.id }, label = { Text(acc.account.name) })
                        }
                    }
                    OutlinedTextField(
                        value = transferAmtText,
                        onValueChange = { transferAmtText = it },
                        label = { Text("${strings.amount} *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = transferNotes,
                        onValueChange = { transferNotes = it },
                        label = { Text(strings.notes) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val f = fromAccId
                    val t = toAccId
                    val amt = Formatters.parseAmount(transferAmtText)
                    when {
                        f == null || t == null -> vm.postMessage(if (strings.isArabic) "اختر الحسابين" else "Select both accounts")
                        f == t -> vm.postMessage(if (strings.isArabic) "يجب اختيار حسابين مختلفين" else "Accounts must differ")
                        amt == null || amt <= 0 -> vm.postMessage(if (strings.isArabic) "أدخل مبلغاً صحيحاً" else "Enter valid amount")
                        else -> vm.transferBetweenAccounts(f, t, amt, transferNotes) {
                            transferAmtText = ""; transferNotes = ""; showTransferDialog = false
                        }
                    }
                }) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showTransferDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}
