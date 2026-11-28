package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.ScheduleSend
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.models.BatchItemStatus
import com.example.models.BatchStatus
import com.example.models.CustomerStatus
import com.example.models.SmsLogStatus
import com.example.models.SmsMethod
import com.example.models.SmsTemplateEntity
import com.example.sms.SmsTemplateEngine
import com.example.ui.MainViewModel
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.CustomerSelectorField
import com.example.ui.components.DatePickerField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.BatchSmsRoute
import com.example.ui.navigation.CustomerGroupsRoute
import com.example.ui.navigation.SmsBulkRoute
import com.example.ui.navigation.SmsHubRoute
import com.example.ui.navigation.SmsTemplatesRoute
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import java.util.concurrent.TimeUnit

@Composable
fun SmsSingleScreen(
    vm: MainViewModel,
    preselectedCustomerId: Long? = null,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val templates by vm.smsTemplates.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val smsLogs by vm.smsLogs.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    val activeCustomers = remember(customers) { customers.filter { it.customer.status == CustomerStatus.ACTIVE.name } }
    var selectedCustomerId by remember(preselectedCustomerId) { mutableStateOf(preselectedCustomerId?.takeIf { it > 0 }) }
    val defaultTemplate = templates.firstOrNull { it.isDefault } ?: templates.firstOrNull()
    var templateBody by remember(defaultTemplate?.id) {
        mutableStateOf(
            defaultTemplate?.body ?: "مرحبًا {اسم_العميل}، نود تذكيرك بأن رصيدك المستحق هو {الرصيد}. يرجى التواصل معنا لتسوية الحساب. شكرًا لك."
        )
    }
    var scheduleDateMillis by remember { mutableLongStateOf(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1)) }
    var showScheduleDialog by remember { mutableStateOf(false) }

    val selectedSummary = activeCustomers.firstOrNull { it.customer.id == selectedCustomerId }
    val previewMessage = remember(selectedSummary, templateBody, settings, currency) {
        if (selectedSummary != null) {
            SmsTemplateEngine.renderMessage(templateBody, selectedSummary, settings, currency)
        } else {
            templateBody
        }
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && selectedSummary != null) {
            vm.sendSmsToCustomer(selectedSummary, previewMessage, SmsMethod.DIRECT_SMS, templateToRenderFresh = templateBody)
        } else if (!granted) {
            vm.postMessage(if (strings.isArabic) "صلاحية SEND_SMS مرفوضة، استخدم تطبيق الرسائل" else "SEND_SMS denied; use Messaging App method")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.sendSms, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Row {
                    TextButton(onClick = { onNavigate(SmsHubRoute) }) { Text(strings.smsHub) }
                    TextButton(onClick = { onNavigate(SmsTemplatesRoute) }) { Text(strings.smsTemplates) }
                }
            }
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomerSelectorField(
                        customers = activeCustomers,
                        selectedCustomerId = selectedCustomerId,
                        onSelected = { selectedCustomerId = it.customer.id },
                        label = if (strings.isArabic) "اختر العميل *" else "Select Customer *"
                    )

                    if (templates.isNotEmpty()) {
                        Text(strings.smsTemplates, style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            templates.forEach { tpl ->
                                FilterChip(
                                    selected = templateBody == tpl.body,
                                    onClick = { templateBody = tpl.body },
                                    label = { Text(tpl.name) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = templateBody,
                        onValueChange = { templateBody = it },
                        label = { Text(if (strings.isArabic) "نص القالب" else "Message Template") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth().testTag("sms_template_input")
                    )

                    Text(if (strings.isArabic) "معاينة الرسالة (رصيد مباشر من قاعدة البيانات):" else "Message Preview (Live DB Balance):", style = MaterialTheme.typography.labelLarge)
                    LedgerCard {
                        Text(previewMessage, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("sms_preview_text"))
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryActionButton(
                            text = if (strings.isArabic) "تطبيق الرسائل" else "Messaging App",
                            icon = Icons.Default.Sms,
                            onClick = {
                                val cs = selectedSummary
                                if (cs == null) {
                                    vm.postMessage(if (strings.isArabic) "اختر عميلاً أولاً" else "Select a customer first")
                                } else {
                                    vm.sendSmsToCustomer(cs, previewMessage, SmsMethod.INTENT_APP, templateToRenderFresh = templateBody)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("sms_send_app_button")
                        )
                        SecondaryActionButton(
                            text = if (strings.isArabic) "إرسال مباشر" else "Direct SMS",
                            icon = Icons.AutoMirrored.Filled.Send,
                            onClick = {
                                val cs = selectedSummary
                                if (cs == null) {
                                    vm.postMessage(if (strings.isArabic) "اختر عميلاً أولاً" else "Select a customer first")
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        vm.sendSmsToCustomer(cs, previewMessage, SmsMethod.DIRECT_SMS, templateToRenderFresh = templateBody)
                                    } else {
                                        smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("sms_send_direct_button")
                        )
                    }
                    SecondaryActionButton(
                        text = if (strings.isArabic) "جدولة الرسالة لوقت لاحق" else "Schedule SMS",
                        icon = Icons.AutoMirrored.Filled.ScheduleSend,
                        onClick = {
                            if (selectedSummary == null) vm.postMessage(if (strings.isArabic) "اختر عميلاً أولاً" else "Select a customer first")
                            else showScheduleDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            Text(if (strings.isArabic) "سجل محاولات الإرسال" else "SMS Attempt Logs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        if (smsLogs.isEmpty()) {
            item { EmptyStateCard(strings.noDataYet, "") }
        } else {
            items(smsLogs.take(25), key = { it.id }) { log ->
                val statusColor = when (log.status) {
                    SmsLogStatus.DELIVERED.name -> semantic.success
                    SmsLogStatus.FAILED.name, SmsLogStatus.SKIPPED_INVALID.name -> semantic.danger
                    else -> MaterialTheme.colorScheme.primary
                }
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${log.customerName} (${log.phoneNumber})", fontWeight = FontWeight.Bold)
                            Text(log.messageBody, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            Text("${log.direction} • ${log.method} • ${Formatters.formatDateTime(log.sentAtMillis, strings.isArabic)}", style = MaterialTheme.typography.labelSmall)
                        }
                        StatusPill(log.status, statusColor, statusColor.copy(alpha = 0.12f))
                    }
                }
            }
        }
    }

    if (showScheduleDialog && selectedSummary != null) {
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text(if (strings.isArabic) "جدولة رسالة" else "Schedule SMS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${selectedSummary.customer.fullName}")
                    DatePickerField(label = strings.date, selectedMillis = scheduleDateMillis, onDateSelected = { scheduleDateMillis = it })
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.scheduleSmsMessage(selectedSummary, templateBody, scheduleDateMillis)
                    showScheduleDialog = false
                }) { Text(strings.confirm) }
            },
            dismissButton = { TextButton(onClick = { showScheduleDialog = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun SmsBulkScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val preselected by vm.selectedCustomerIds.collectAsStateWithLifecycle()
    val groups by vm.customerGroups.collectAsStateWithLifecycle()
    val templates by vm.smsTemplates.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var audienceMode by remember { mutableStateOf(if (preselected.isNotEmpty()) "SELECTED" else "OUTSTANDING") }
    var manualSelectedIds by remember(preselected) { mutableStateOf(preselected) }
    var selectedCategory by remember { mutableStateOf("ALL") }
    var minBalanceFilter by remember { mutableStateOf("") }
    var batchName by remember { mutableStateOf("") }
    val defaultTemplate = templates.firstOrNull { it.isDefault } ?: templates.firstOrNull()
    var templateBody by remember(defaultTemplate?.id) {
        mutableStateOf(
            defaultTemplate?.body ?: "مرحبًا {اسم_العميل}، نود تذكيرك بأن رصيدك المستحق هو {الرصيد}. يرجى التواصل معنا لتسوية الحساب. شكرًا لك."
        )
    }

    val categories = remember(customers) { listOf("ALL") + customers.map { it.customer.category.ifBlank { "General" } }.distinct() }

    val candidateCustomers = remember(customers, audienceMode, manualSelectedIds, selectedCategory, minBalanceFilter) {
        val minBal = Formatters.parseAmount(minBalanceFilter)
        when (audienceMode) {
            "ALL" -> customers
            "OUTSTANDING" -> customers.filter { it.currentBalance > 0.005 }
            "OVERDUE" -> customers.filter { it.isOverdue }
            "SELECTED" -> customers.filter { manualSelectedIds.contains(it.customer.id) }
            "CATEGORY" -> customers.filter { selectedCategory == "ALL" || it.customer.category.equals(selectedCategory, true) }
            else -> customers
        }.let { list ->
            if (minBal != null) list.filter { it.currentBalance >= minBal } else list
        }
    }

    val validations = remember(candidateCustomers, templateBody, settings, currency) {
        SmsTemplateEngine.validateRecipients(candidateCustomers, templateBody, settings, currency)
    }
    val eligible = remember(validations) { validations.filter { it.isEligible } }
    val excluded = remember(validations) { validations.filter { !it.isEligible } }
    val batchDivision = remember(eligible, settings.batchSizeLimit) {
        SmsTemplateEngine.divideIntoBatches(eligible, settings.batchSizeLimit)
    }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.createSmsBatch(
                name = batchName,
                recipientIds = eligible.map { it.customer.customer.id },
                templateBody = templateBody,
                method = SmsMethod.DIRECT_SMS
            ) { newBatchId ->
                onNavigate(BatchSmsRoute(newBatchId))
            }
        } else {
            vm.postMessage(if (strings.isArabic) "صلاحية SEND_SMS مطلوبة للإرسال المباشر" else "SEND_SMS permission required for bulk direct SMS")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.bulkSms, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Row {
                    TextButton(onClick = { onNavigate(CustomerGroupsRoute) }) { Text(strings.customerGroups) }
                    TextButton(onClick = { onNavigate(BatchSmsRoute(-1L)) }) { Text(if (strings.isArabic) "سجل الدفعات" else "Batches") }
                }
            }
        }

        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "اختيار الفئة والمجموعات" else "Audience & Reusable Groups", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = audienceMode == "OUTSTANDING", onClick = { audienceMode = "OUTSTANDING" }, label = { Text(strings.customersWithDebts) })
                        FilterChip(selected = audienceMode == "OVERDUE", onClick = { audienceMode = "OVERDUE" }, label = { Text(strings.overdueCustomers) })
                        FilterChip(selected = audienceMode == "ALL", onClick = { audienceMode = "ALL" }, label = { Text(strings.totalCustomers) })
                        FilterChip(selected = audienceMode == "CATEGORY", onClick = { audienceMode = "CATEGORY" }, label = { Text(strings.category) })
                        FilterChip(selected = audienceMode == "SELECTED", onClick = { audienceMode = "SELECTED" }, label = { Text("${if (strings.isArabic) "محدد" else "Selected"} (${manualSelectedIds.size})") })
                    }

                    if (groups.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            groups.forEach { grp ->
                                AssistChip(
                                    onClick = {
                                        manualSelectedIds = grp.memberIds()
                                        audienceMode = "SELECTED"
                                    },
                                    label = { Text("${grp.name} (${grp.memberIds().size})") }
                                )
                            }
                        }
                    }

                    if (audienceMode == "CATEGORY") {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            categories.forEach { cat ->
                                FilterChip(selected = selectedCategory == cat, onClick = { selectedCategory = cat }, label = { Text(cat) })
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = batchName,
                            onValueChange = { batchName = it },
                            label = { Text(if (strings.isArabic) "اسم الحملة (اختياري)" else "Campaign Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minBalanceFilter,
                            onValueChange = { minBalanceFilter = it },
                            label = { Text(if (strings.isArabic) "أقل رصيد" else "Min Bal") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.width(120.dp)
                        )
                    }

                    OutlinedTextField(
                        value = templateBody,
                        onValueChange = { templateBody = it },
                        label = { Text(if (strings.isArabic) "نص الرسالة" else "Message Template") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatusPill("${if (strings.isArabic) "مؤهل" else "Eligible"}: ${eligible.size}", semantic.success, semantic.successContainer)
                        StatusPill("${if (strings.isArabic) "الدفعات (≤20)" else "Batches (≤20)"}: ${batchDivision.totalBatches}", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        StatusPill("${if (strings.isArabic) "مستبعد" else "Excluded"}: ${excluded.size}", semantic.warning, semantic.warningContainer)
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryActionButton(
                            text = if (strings.isArabic) "تجهيز وإرسال بالدفعات (${batchDivision.totalBatches})" else "Prepare & Batch Send (${batchDivision.totalBatches})",
                            icon = Icons.AutoMirrored.Filled.Send,
                            enabled = eligible.isNotEmpty(),
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    vm.createSmsBatch(
                                        name = batchName,
                                        recipientIds = eligible.map { it.customer.customer.id },
                                        templateBody = templateBody,
                                        method = SmsMethod.DIRECT_SMS
                                    ) { newBatchId ->
                                        onNavigate(BatchSmsRoute(newBatchId))
                                    }
                                } else {
                                    smsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("bulk_direct_send_button")
                        )
                        SecondaryActionButton(
                            text = if (strings.isArabic) "تجهيز بتطبيق SMS" else "Batch (SMS App)",
                            icon = Icons.Default.Sms,
                            enabled = eligible.isNotEmpty(),
                            onClick = {
                                vm.createSmsBatch(
                                    name = batchName,
                                    recipientIds = eligible.map { it.customer.customer.id },
                                    templateBody = templateBody,
                                    method = SmsMethod.INTENT_APP
                                ) { newBatchId ->
                                    onNavigate(BatchSmsRoute(newBatchId))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (audienceMode == "SELECTED") {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { manualSelectedIds = customers.map { it.customer.id }.toSet() }) { Text(strings.selectAll) }
                    TextButton(onClick = { manualSelectedIds = emptySet() }) { Text(strings.clearSelection) }
                }
            }
            items(customers, key = { "sel_${it.customer.id}" }) { cs ->
                val checked = manualSelectedIds.contains(cs.customer.id)
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = {
                            manualSelectedIds = if (checked) manualSelectedIds - cs.customer.id else manualSelectedIds + cs.customer.id
                        })
                        Column(Modifier.weight(1f)) {
                            Text(cs.customer.fullName, fontWeight = FontWeight.Bold)
                            Text("${cs.customer.phone} • ${Formatters.formatAmount(cs.currentBalance, currency)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Batch breakdown preview (max 20 per batch)
        batchDivision.batches.forEachIndexed { batchIdx, chunk ->
            item(key = "batch_hdr_$batchIdx") {
                Text(
                    text = if (strings.isArabic) "الدفعة ${batchIdx + 1} (${chunk.size} عميل)" else "Batch ${batchIdx + 1} (${chunk.size} customers)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(chunk, key = { "b_${batchIdx}_${it.customer.customer.id}" }) { v ->
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(v.customer.customer.fullName, fontWeight = FontWeight.Bold)
                            StatusPill(if (strings.isArabic) "دفعة ${batchIdx + 1}" else "Batch ${batchIdx + 1}", semantic.success, semantic.successContainer)
                        }
                        Text(v.renderedMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (excluded.isNotEmpty()) {
            item { Text(if (strings.isArabic) "العملاء المستبعدون (${excluded.size})" else "Excluded Recipients (${excluded.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            items(excluded, key = { "ex_${it.customer.customer.id}" }) { v ->
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(v.customer.customer.fullName)
                        StatusPill(v.skipReason ?: "Excluded", semantic.danger, semantic.dangerContainer)
                    }
                }
            }
        }
    }
}

@Composable
fun BatchSmsScreen(
    vm: MainViewModel,
    initialBatchId: Long = -1L,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val batches by vm.smsBatches.collectAsStateWithLifecycle()
    val activeSendingId by vm.activeSendingBatchId.collectAsStateWithLifecycle()

    var selectedBatchId by remember(initialBatchId, batches) {
        mutableLongStateOf(if (initialBatchId > 0) initialBatchId else batches.firstOrNull()?.id ?: -1L)
    }
    val currentBatch = batches.firstOrNull { it.id == selectedBatchId }
    val items by vm.observeBatchItems(selectedBatchId).collectAsStateWithLifecycle(initialValue = emptyList())
    var showResendConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.batchSms, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onNavigate(SmsBulkRoute) }) { Text(if (strings.isArabic) "+ دفعة جديدة" else "+ New Batch") }
            }
        }
        if (batches.isEmpty()) {
            item {
                EmptyStateCard(
                    title = if (strings.isArabic) "لا توجد دفعات رسائل بعد" else "No SMS Batches Yet",
                    subtitle = if (strings.isArabic) "اختر العملاء وجهز دفعة جديدة (بحد أقصى 20 عميل لكل دفعة)" else "Prepare a batch campaign (max 20 customers per batch)",
                    actionLabel = strings.bulkSms,
                    onAction = { onNavigate(SmsBulkRoute) }
                )
            }
        } else {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    batches.forEach { b ->
                        FilterChip(
                            selected = b.id == selectedBatchId,
                            onClick = { selectedBatchId = b.id },
                            label = { Text("${b.name} (${b.totalRecipients})") }
                        )
                    }
                }
            }

            if (currentBatch != null) {
                val processedCount = items.count { it.status != BatchItemStatus.PENDING.name }
                val progress = if (items.isNotEmpty()) processedCount.toFloat() / items.size.toFloat() else 0f
                val remainingBatches = items.filter { it.status == BatchItemStatus.PENDING.name }.map { it.batchNumber }.distinct().size
                val isRunning = activeSendingId == currentBatch.id

                item {
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(currentBatch.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                StatusPill(currentBatch.status, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            }
                            Text(
                                if (strings.isArabic)
                                    "إجمالي العملاء: ${currentBatch.totalRecipients} | الدفعات: ${currentBatch.totalBatches} (≤ ${currentBatch.batchSize}) | المتبقي: $remainingBatches"
                                else
                                    "Recipients: ${currentBatch.totalRecipients} | Total Batches: ${currentBatch.totalBatches} (≤ ${currentBatch.batchSize}) | Remaining: $remainingBatches",
                                style = MaterialTheme.typography.bodySmall
                            )
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatusPill("Sent: ${currentBatch.sentCount}", semantic.success, semantic.successContainer)
                                StatusPill("Failed: ${currentBatch.failedCount}", semantic.danger, semantic.dangerContainer)
                                StatusPill("Pending: ${items.count { it.status == BatchItemStatus.PENDING.name }}", semantic.warning, semantic.warningContainer)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isRunning) {
                                    PrimaryActionButton(
                                        text = if (strings.isArabic) "إيقاف مؤقت" else "Pause",
                                        icon = Icons.Default.Pause,
                                        containerColor = semantic.warning,
                                        onClick = { vm.pauseBatchSending(currentBatch.id) },
                                        modifier = Modifier.weight(1f).testTag("pause_batch_button")
                                    )
                                } else {
                                    PrimaryActionButton(
                                        text = if (currentBatch.status == BatchStatus.PAUSED.name) (if (strings.isArabic) "استئناف الإرسال" else "Resume") else (if (strings.isArabic) "بدء الإرسال" else "Start Sending"),
                                        icon = Icons.Default.PlayArrow,
                                        enabled = items.any { it.status == BatchItemStatus.PENDING.name },
                                        onClick = { vm.startOrResumeBatch(currentBatch.id) },
                                        modifier = Modifier.weight(1f).testTag("start_resume_batch_button")
                                    )
                                }
                                if (currentBatch.failedCount > 0) {
                                    SecondaryActionButton(
                                        text = if (strings.isArabic) "إعادة الفاشلة" else "Retry Failed",
                                        icon = Icons.Default.Refresh,
                                        onClick = { vm.retryFailedBatchItems(currentBatch.id) },
                                        modifier = Modifier.weight(1f).testTag("retry_failed_batch_button")
                                    )
                                }
                            }
                            if (processedCount > 0) {
                                OutlinedButton(
                                    onClick = { showResendConfirm = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (strings.isArabic) "إعادة إرسال المرسلة مسبقاً (يتطلب تفويضاً)" else "Re-send Processed Messages (Requires Authorization)")
                                }
                            }
                        }
                    }
                }

                items(items, key = { it.id }) { item ->
                    val statusColor = when (item.status) {
                        BatchItemStatus.SENT_REQUESTED.name, BatchItemStatus.DELIVERED.name, BatchItemStatus.OPENED_APP.name -> semantic.success
                        BatchItemStatus.FAILED.name -> semantic.danger
                        else -> semantic.warning
                    }
                    LedgerCard {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("B${item.batchNumber} • ${item.customerName} (${item.phoneNumber})", fontWeight = FontWeight.Bold)
                                StatusPill(item.status, statusColor, statusColor.copy(alpha = 0.14f))
                            }
                            Text(item.renderedMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (item.errorMessage.isNotBlank()) {
                                Text(item.errorMessage, style = MaterialTheme.typography.labelSmall, color = semantic.danger)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showResendConfirm && currentBatch != null) {
        ConfirmActionDialog(
            title = if (strings.isArabic) "تفويض إعادة الإرسال" else "Authorize Resend",
            message = if (strings.isArabic) "هذه الرسائل تم إرسالها أو فتحها مسبقاً. هل أنت متأكد من إعادة إرسالها؟" else "These messages were already processed. Explicitly authorize resending?",
            confirmText = strings.confirm,
            dismissText = strings.cancel,
            onConfirm = {
                showResendConfirm = false
                vm.startOrResumeBatch(currentBatch.id, allowResendProcessed = true)
            },
            onDismiss = { showResendConfirm = false }
        )
    }
}

@Composable
fun SmsHubScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val smsLogs by vm.smsLogs.collectAsStateWithLifecycle()
    val scheduled by vm.scheduledMessages.collectAsStateWithLifecycle()
    val stats by vm.smsPerformanceStats.collectAsStateWithLifecycle()
    val batches by vm.smsBatches.collectAsStateWithLifecycle()

    var tab by remember { mutableStateOf("OUTGOING") }
    var search by remember { mutableStateOf("") }
    var catFilter by remember { mutableStateOf("ALL") }
    var showIncomingDialog by remember { mutableStateOf(false) }
    var inPhone by remember { mutableStateOf("") }
    var inName by remember { mutableStateOf("") }
    var inBody by remember { mutableStateOf("") }
    var pendingScheduledDirect by remember { mutableStateOf<com.example.models.ScheduledMessageEntity?>(null) }
    val context = LocalContext.current
    val isDefaultSms = remember { vm.smsService.isDefaultSmsApp() }

    val scheduledSmsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val target = pendingScheduledDirect
        pendingScheduledDirect = null
        if (granted && target != null) {
            vm.dispatchScheduledMessage(target, SmsMethod.DIRECT_SMS)
        } else if (!granted) {
            vm.postMessage(if (strings.isArabic) "صلاحية SEND_SMS مرفوضة، استخدم تطبيق الرسائل" else "SEND_SMS denied; use Messaging App method")
        }
    }

    val filteredLogs = remember(smsLogs, tab, search, catFilter) {
        smsLogs.filter { log ->
            val dirMatch = when (tab) {
                "INCOMING" -> log.direction == "INCOMING"
                "FAILED" -> log.status == SmsLogStatus.FAILED.name
                else -> log.direction != "INCOMING"
            }
            val q = search.trim()
            val qMatch = q.isBlank() || log.customerName.contains(q, true) || log.phoneNumber.contains(q, true) || log.messageBody.contains(q, true)
            val cMatch = catFilter == "ALL" || log.category == catFilter
            dirMatch && qMatch && cMatch
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.smsHub, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        // Performance Summary + Quick Actions
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "إحصائيات أداء الرسائل" else "SMS Performance Stats", fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatusPill("${if (strings.isArabic) "إجمالي" else "Total"}: ${stats.totalAttempts}", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        StatusPill("${if (strings.isArabic) "ناجح" else "Success"}: ${stats.deliveredOrOpened}", semantic.success, semantic.successContainer)
                        StatusPill("${if (strings.isArabic) "فشل" else "Failed"}: ${stats.failed}", semantic.danger, semantic.dangerContainer)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryActionButton(strings.bulkSms, icon = Icons.AutoMirrored.Filled.Send, onClick = { onNavigate(SmsBulkRoute) }, modifier = Modifier.weight(1f))
                        SecondaryActionButton(strings.batchSms, onClick = { onNavigate(BatchSmsRoute(-1L)) }, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(strings.smsTemplates, onClick = { onNavigate(SmsTemplatesRoute) }, modifier = Modifier.weight(1f))
                        SecondaryActionButton(if (strings.isArabic) "+ رسالة واردة" else "+ Log Incoming", onClick = { showIncomingDialog = true }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        // Default SMS App Role Evaluation Card
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (strings.isArabic) "تقييم وضع تطبيق SMS الافتراضي" else "Default SMS Role Evaluation", fontWeight = FontWeight.Bold)
                        StatusPill(
                            if (isDefaultSms) "ROLE_SMS Held" else "App Intent + SEND_SMS",
                            if (isDefaultSms) semantic.success else MaterialTheme.colorScheme.primary,
                            (if (isDefaultSms) semantic.success else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f)
                        )
                    }
                    Text(
                        text = if (strings.isArabic)
                            "تتطلب صلاحية تطبيق الرسائل الافتراضي (RoleManager.ROLE_SMS) استقبال SMS_DELIVER و WAP_PUSH_DELIVER ومراجعة Google Play الصارمة. يعتمد التطبيق آمنين متوافقين: تطبيق الرسائل الرسمي (ACTION_SENDTO) والإرسال المباشر بالدفعات (≤20) بصلاحية SEND_SMS."
                        else
                            "Becoming the device's Default SMS App (RoleManager.ROLE_SMS) requires full carrier SMS_DELIVER/MMS replacement and strict Play Store policy approval. Smart Ledger uses compliant ACTION_SENDTO + SEND_SMS batch sending (≤20 per batch).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(strings.search) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == "OUTGOING", onClick = { tab = "OUTGOING" }, label = { Text(if (strings.isArabic) "الصادرة" else "Outgoing") })
                FilterChip(selected = tab == "INCOMING", onClick = { tab = "INCOMING" }, label = { Text(if (strings.isArabic) "الواردة" else "Incoming") })
                FilterChip(selected = tab == "SCHEDULED", onClick = { tab = "SCHEDULED" }, label = { Text(if (strings.isArabic) "المجدولة (${scheduled.size})" else "Scheduled (${scheduled.size})") })
                FilterChip(selected = tab == "FAILED", onClick = { tab = "FAILED" }, label = { Text(if (strings.isArabic) "الفاشلة" else "Failed") })
                FilterChip(selected = tab == "BATCHES", onClick = { tab = "BATCHES" }, label = { Text(if (strings.isArabic) "الدفعات (${batches.size})" else "Batches (${batches.size})") })
            }
        }

        if (tab == "SCHEDULED") {
            if (scheduled.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
            else items(scheduled, key = { it.id }) { m ->
                val statusColor = when (m.status) {
                    "READY_FOR_USER" -> semantic.warning
                    "SENT_REQUESTED", "OPENED_APP", "SENT" -> semantic.success
                    "FAILED" -> semantic.danger
                    else -> MaterialTheme.colorScheme.primary
                }
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${m.customerName} (${m.phoneNumber})", fontWeight = FontWeight.Bold)
                                Text(m.messageBody, style = MaterialTheme.typography.bodySmall)
                                Text(Formatters.formatDateTime(m.scheduledAtMillis, strings.isArabic), style = MaterialTheme.typography.labelSmall)
                            }
                            StatusPill(m.status, statusColor, statusColor.copy(alpha = 0.14f))
                            IconButton(
                                onClick = { vm.deleteScheduledMessage(m) },
                                modifier = Modifier.testTag("delete_scheduled_${m.id}")
                            ) {
                                Icon(Icons.Default.Delete, strings.delete, tint = semantic.danger)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { vm.dispatchScheduledMessage(m, SmsMethod.INTENT_APP) },
                                modifier = Modifier.weight(1f).testTag("send_scheduled_app_${m.id}")
                            ) {
                                Icon(Icons.Default.Sms, null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "تطبيق الرسائل" else "Messaging App")
                            }
                            Button(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        vm.dispatchScheduledMessage(m, SmsMethod.DIRECT_SMS)
                                    } else {
                                        pendingScheduledDirect = m
                                        scheduledSmsPermissionLauncher.launch(Manifest.permission.SEND_SMS)
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("send_scheduled_direct_${m.id}")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, null)
                                Spacer(Modifier.width(4.dp))
                                Text(if (strings.isArabic) "إرسال مباشر" else "Direct SMS")
                            }
                        }
                    }
                }
            }
        } else if (tab == "BATCHES") {
            if (batches.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
            else items(batches, key = { it.id }) { b ->
                LedgerCard(onClick = { onNavigate(BatchSmsRoute(b.id)) }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(b.name, fontWeight = FontWeight.Bold)
                            Text("Sent: ${b.sentCount}/${b.totalRecipients} | Batches: ${b.totalBatches}", style = MaterialTheme.typography.bodySmall)
                        }
                        StatusPill(b.status, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    }
                }
            }
        } else {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ALL", "REMINDER", "BULK", "GENERAL").forEach { cat ->
                        FilterChip(selected = catFilter == cat, onClick = { catFilter = cat }, label = { Text(cat) })
                    }
                }
            }
            if (filteredLogs.isEmpty()) item { EmptyStateCard(strings.noDataYet, "") }
            else items(filteredLogs, key = { it.id }) { log ->
                val statusColor = when (log.status) {
                    SmsLogStatus.DELIVERED.name -> semantic.success
                    SmsLogStatus.FAILED.name, SmsLogStatus.SKIPPED_INVALID.name -> semantic.danger
                    else -> MaterialTheme.colorScheme.primary
                }
                LedgerCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${log.customerName} (${log.phoneNumber})", fontWeight = FontWeight.Bold)
                            Text(log.messageBody, style = MaterialTheme.typography.bodySmall)
                            Text("${log.category} • ${Formatters.formatDateTime(log.sentAtMillis, strings.isArabic)}", style = MaterialTheme.typography.labelSmall)
                        }
                        StatusPill(log.status, statusColor, statusColor.copy(alpha = 0.14f))
                    }
                }
            }
        }
    }

    if (showIncomingDialog) {
        AlertDialog(
            onDismissRequest = { showIncomingDialog = false },
            title = { Text(if (strings.isArabic) "تسجيل رسالة SMS واردة" else "Log Incoming SMS") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(inPhone, { inPhone = it }, label = { Text(strings.phoneNumber) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(inName, { inName = it }, label = { Text(strings.fullName) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(inBody, { inBody = it }, label = { Text(if (strings.isArabic) "نص الرسالة" else "Message") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.logIncomingSms(inPhone, inName, inBody)
                    inPhone = ""; inName = ""; inBody = ""; showIncomingDialog = false
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showIncomingDialog = false }) { Text(strings.cancel) } }
        )
    }
}

@Composable
fun SmsTemplatesScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val templates by vm.smsTemplates.collectAsStateWithLifecycle()

    var editingId by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("REMINDER") }
    var isDefault by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.smsTemplates, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(if (strings.isArabic) "اسم القالب" else "Template Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text(if (strings.isArabic) "نص الرسالة" else "Template Body") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("REMINDER", "BEFORE_DUE", "AFTER_DUE", "PAYMENT_THANKS", "GENERAL").forEach { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    Text(if (strings.isArabic) "إدراج متغير:" else "Insert Variable:", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmsTemplateEngine.supportedVariables.forEach { variable ->
                            AssistChip(
                                onClick = { body = "$body $variable".trimStart() },
                                label = { Text(variable) }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isDefault, onCheckedChange = { isDefault = it })
                            Text(if (strings.isArabic) "تعيين كافتراضي" else "Set as default")
                        }
                        PrimaryActionButton(
                            text = strings.save,
                            icon = Icons.Default.Add,
                            onClick = {
                                if (name.isBlank() || body.isBlank()) {
                                    vm.postMessage(if (strings.isArabic) "أدخل الاسم والنص" else "Enter name and body")
                                } else {
                                    vm.saveSmsTemplate(
                                        SmsTemplateEntity(
                                            id = editingId ?: 0L,
                                            name = name.trim(),
                                            body = body.trim(),
                                            isDefault = isDefault,
                                            category = category
                                        )
                                    )
                                    editingId = null; name = ""; body = ""; isDefault = false
                                }
                            }
                        )
                    }
                }
            }
        }
        items(templates, key = { it.id }) { tpl ->
            LedgerCard(onClick = {
                editingId = tpl.id; name = tpl.name; body = tpl.body; isDefault = tpl.isDefault; category = tpl.category
            }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tpl.name, fontWeight = FontWeight.Bold)
                            if (tpl.isDefault) {
                                StatusPill(if (strings.isArabic) "افتراضي" else "Default", semantic.success, semantic.successContainer)
                            }
                            StatusPill(tpl.category, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(tpl.body, style = MaterialTheme.typography.bodySmall)
                    }
                    Row {
                        IconButton(onClick = { vm.setDefaultSmsTemplate(tpl.id) }) {
                            Icon(Icons.Default.Star, contentDescription = "Default", tint = if (tpl.isDefault) semantic.balanceHighlight else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.deleteSmsTemplate(tpl) }) {
                            Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                        }
                    }
                }
            }
        }
    }
}
