package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cloud.findActivity
import com.example.models.NotificationPreferenceEntity
import com.example.models.NotificationType
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import com.example.ui.MainViewModel
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.*
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings

@Composable
fun PermissionsScreen(vm: MainViewModel) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current

    var refreshTick by remember { mutableIntStateOf(0) }
    val contactsGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    }
    val smsGranted = remember(refreshTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
    }
    val notifGranted = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }
    val isDefaultSms = remember(refreshTick) { vm.smsService.isDefaultSmsApp() }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshTick++
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.permissionsManager, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                text = if (strings.isArabic) "تحكم كامل في صلاحيات النظام مع بدائل آمنة ومتوافقة مع Google Play عند الرفض." else "Manage Android runtime permissions with Google Play compliant fallbacks when denied.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            PermissionDetailCard(
                title = if (strings.isArabic) "جهات الاتصال (READ_CONTACTS)" else "Contacts Access (READ_CONTACTS)",
                rationale = if (strings.isArabic) "يستخدم لاختيار اسم ورقم العميل بسرعة من دفتر الهاتف. البديل: الإدخال اليدوي." else "Used only when tapping the contact picker to prefill customer name/phone. Alternative: manual input.",
                granted = contactsGranted,
                okColor = semantic.success,
                warnColor = semantic.warning,
                onRequest = { launcher.launch(Manifest.permission.READ_CONTACTS) }
            )
        }

        item {
            PermissionDetailCard(
                title = if (strings.isArabic) "إرسال رسائل SMS مباشرة (SEND_SMS)" else "Direct SMS Sending (SEND_SMS)",
                rationale = if (strings.isArabic) "مطلوب فقط للإرسال المباشر بالدفعات (≤20 رسالة). البديل المتاح دائماً بدون صلاحية: فتح تطبيق الرسائل الرسمي." else "Optional: enables in-app batch SMS (≤20 per batch). Always available without permission: Android Messaging App (ACTION_SENDTO).",
                granted = smsGranted,
                okColor = semantic.success,
                warnColor = semantic.warning,
                onRequest = { launcher.launch(Manifest.permission.SEND_SMS) }
            )
        }

        item {
            PermissionDetailCard(
                title = if (strings.isArabic) "الإشعارات (POST_NOTIFICATIONS)" else "Notifications (POST_NOTIFICATIONS)",
                rationale = if (strings.isArabic) "يستخدم لتنبيهات مواعيد الاستحقاق والديون المتأخرة والنسخ الاحتياطي. البديل: مركز الإشعارات الداخلي." else "Used on Android 13+ for due-date, overdue, and backup system notifications. Fallback: In-app Notification Center.",
                granted = notifGranted,
                okColor = semantic.success,
                warnColor = semantic.warning,
                onRequest = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            )
        }

        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (strings.isArabic) "إدارة الملفات والتقارير (SAF)" else "File Access (Storage Access Framework)", fontWeight = FontWeight.Bold)
                        StatusPill("Zero-Permission SAF", semantic.success, semantic.successContainer)
                    }
                    Text(
                        text = if (strings.isArabic)
                            "يستخدم التطبيق إطار الوصول للتخزين (OpenDocument / CreateDocument) لاستيراد Excel/SQLite وحفظ النسخ الاحتياطية وتقارير PDF بدون طلب صلاحيات تخزين واسعة."
                        else
                            "Smart Ledger uses Android's zero-permission Storage Access Framework (SAF) for Excel/CSV/SQLite import, JSON backups, and PDF sharing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (strings.isArabic) "دور تطبيق الرسائل الافتراضي (ROLE_SMS)" else "Default SMS Role (RoleManager)", fontWeight = FontWeight.Bold)
                        StatusPill(if (isDefaultSms) "Active" else "Not Requested", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                    }
                    Text(
                        text = if (strings.isArabic)
                            "غير مطلوب لإرسال تذكيرات الدفعات ولا يُنصح به دون استبدال كامل لتطبيق رسائل النظام وفق سياسة Google Play."
                        else
                            "Not requested unless shipping a full system SMS replacement app; batch reminders work cleanly via ACTION_SENDTO and SEND_SMS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            OutlinedButton(
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (strings.isArabic) "فتح إعدادات صلاحيات النظام" else "Open System App Settings") }
        }
    }
}

@Composable
private fun PermissionDetailCard(
    title: String,
    rationale: String,
    granted: Boolean,
    okColor: androidx.compose.ui.graphics.Color,
    warnColor: androidx.compose.ui.graphics.Color,
    onRequest: () -> Unit
) {
    val strings = LocalAppStrings.current
    LedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusPill(
                    text = if (granted) (if (strings.isArabic) "ممنوحة" else "Granted") else (if (strings.isArabic) "غير ممنوحة" else "Denied"),
                    textColor = if (granted) okColor else warnColor,
                    backgroundColor = (if (granted) okColor else warnColor).copy(alpha = 0.14f)
                )
            }
            Text(rationale, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!granted) {
                PrimaryActionButton(
                    text = if (strings.isArabic) "طلب الصلاحية الآن" else "Request Permission",
                    onClick = onRequest,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun NotificationsCenterScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val notifications by vm.notifications.collectAsStateWithLifecycle()
    val prefs by vm.notificationPreferences.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var tab by remember { mutableStateOf("INBOX") } // INBOX, PREFS
    var dndStart by remember(settings) { mutableStateOf(settings.dndStartHour.toString()) }
    var dndEnd by remember(settings) { mutableStateOf(settings.dndEndHour.toString()) }
    val prefMap = prefs.associateBy { it.type }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(strings.notificationsCenter, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { vm.sendTestNotification() }) {
                    Text(if (strings.isArabic) "إشعار تجريبي" else "Test Alert")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == "INBOX", onClick = { tab = "INBOX" }, label = { Text("${if (strings.isArabic) "صندوق الإشعارات" else "Inbox"} (${notifications.size})") })
                FilterChip(selected = tab == "PREFS", onClick = { tab = "PREFS" }, label = { Text(if (strings.isArabic) "إعدادات الإشعارات (12)" else "Preferences (12)") })
            }
        }

        if (tab == "INBOX") {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryActionButton(if (strings.isArabic) "تحديد الكل كمقروء" else "Mark All Read", icon = Icons.Default.DoneAll, onClick = { vm.markAllNotificationsRead() }, modifier = Modifier.weight(1f))
                    SecondaryActionButton(if (strings.isArabic) "حذف القديم" else "Delete Old", icon = Icons.Default.DeleteSweep, onClick = { vm.deleteOldNotifications(7) }, modifier = Modifier.weight(1f))
                }
            }
            if (notifications.isEmpty()) {
                item { EmptyStateCard(strings.noDataYet, if (strings.isArabic) "لا توجد إشعارات مسجلة" else "Notification inbox is empty") }
            } else {
                items(notifications, key = { it.id }) { item ->
                    LedgerCard(onClick = {
                        vm.markNotificationRead(item.id)
                        when (item.targetRoute) {
                            "CUSTOMER_DETAILS" -> if (item.targetId > 0) onNavigate(CustomerDetailsRoute(item.targetId))
                            "REMINDERS" -> onNavigate(RemindersCenterRoute)
                            "TRANSFERS" -> onNavigate(TransfersRoute)
                            "BATCH_SMS" -> onNavigate(BatchSmsRoute(item.targetId))
                            "BACKUP" -> onNavigate(BackupRestoreRoute)
                            "IMPORT_LOGS" -> onNavigate(ImportLogsRoute)
                        }
                    }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, fontWeight = if (item.isRead) FontWeight.Normal else FontWeight.Bold)
                                Text(item.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(Formatters.formatDateTime(item.createdAtMillis, strings.isArabic), style = MaterialTheme.typography.labelSmall)
                            }
                            if (!item.isRead) {
                                StatusPill(if (strings.isArabic) "جديد" else "New", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (strings.isArabic) "إعدادات الصوت والاهتزاز وعدم الإزعاج (DND)" else "Sound, Vibration & Quiet Hours (DND)", fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (strings.isArabic) "صوت الإشعارات" else "Notification Sound")
                            Switch(checked = settings.notificationSoundEnabled, onCheckedChange = { vm.updateSettings(settings.copy(notificationSoundEnabled = it)) })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (strings.isArabic) "اهتزاز الإشعارات" else "Notification Vibration")
                            Switch(checked = settings.notificationVibrationEnabled, onCheckedChange = { vm.updateSettings(settings.copy(notificationVibrationEnabled = it)) })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(dndStart, { dndStart = it }, label = { Text(if (strings.isArabic) "بداية DND (ساعة)" else "DND Start Hr") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                            OutlinedTextField(dndEnd, { dndEnd = it }, label = { Text(if (strings.isArabic) "نهاية DND (ساعة)" else "DND End Hr") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        }
                        PrimaryActionButton(
                            text = strings.save,
                            onClick = {
                                vm.updateSettings(
                                    settings.copy(
                                        dndStartHour = dndStart.toIntOrNull()?.coerceIn(0, 23) ?: 22,
                                        dndEndHour = dndEnd.toIntOrNull()?.coerceIn(0, 23) ?: 7
                                    )
                                )
                                vm.postMessage(if (strings.isArabic) "تم حفظ إعدادات الإشعارات" else "Notification settings saved")
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            items(NotificationType.entries, key = { it.name }) { type ->
                val pref = prefMap[type.name] ?: NotificationPreferenceEntity(type = type.name)
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(if (strings.isArabic) type.labelAr else type.labelEn, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Switch(
                                checked = pref.enabled,
                                onCheckedChange = { vm.updateNotificationPreference(pref.copy(enabled = it)) }
                            )
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("HIGH", "DEFAULT", "LOW").forEach { imp ->
                                FilterChip(
                                    selected = pref.importance == imp,
                                    onClick = { vm.updateNotificationPreference(pref.copy(importance = imp)) },
                                    label = { Text(imp) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GlobalSearchScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()
    val smsLogs by vm.smsLogs.collectAsStateWithLifecycle()
    val transfers by vm.allTransfers.collectAsStateWithLifecycle()
    val invoices by vm.invoices.collectAsStateWithLifecycle()
    val currency = vm.currentCurrencySymbol()

    var query by remember { mutableStateOf("") }
    val q = query.trim()

    val matchedCustomers = remember(customers, q) {
        if (q.isBlank()) emptyList() else customers.filter {
            it.customer.fullName.contains(q, true) || it.customer.phone.contains(q, true) || it.customer.accountNumber.contains(q, true)
        }.take(10)
    }
    val matchedTx = remember(transactions, q) {
        if (q.isBlank()) emptyList() else transactions.filter {
            it.description.contains(q, true) || it.referenceNumber.contains(q, true) || it.amount.toString().contains(q)
        }.take(10)
    }
    val matchedSms = remember(smsLogs, q) {
        if (q.isBlank()) emptyList() else smsLogs.filter {
            it.customerName.contains(q, true) || it.phoneNumber.contains(q, true) || it.messageBody.contains(q, true)
        }.take(10)
    }
    val matchedTransfers = remember(transfers, q) {
        if (q.isBlank()) emptyList() else transfers.filter {
            it.senderName.contains(q, true) || it.referenceNumber.contains(q, true) || it.company.contains(q, true)
        }.take(8)
    }
    val matchedInvoices = remember(invoices, q) {
        if (q.isBlank()) emptyList() else invoices.filter {
            it.invoiceNumber.contains(q, true) || it.customerName.contains(q, true)
        }.take(8)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text(strings.globalSearch, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(if (strings.isArabic) "ابحث في العملاء، المعاملات، SMS، الحوالات، الفواتير..." else "Search customers, transactions, SMS, transfers, invoices...") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("global_search_input")
            )
        }
        if (q.isBlank()) {
            item {
                EmptyStateCard(
                    title = strings.globalSearch,
                    subtitle = if (strings.isArabic) "اكتب كلمة أو رقماً للبحث الشامل عبر جميع البيانات المحلية" else "Type a name, phone, reference number, or message keyword"
                )
            }
        } else {
            if (matchedCustomers.isNotEmpty()) {
                item { Text("${strings.customers} (${matchedCustomers.size})", fontWeight = FontWeight.Bold) }
                items(matchedCustomers, key = { "gc_${it.customer.id}" }) { cs ->
                    LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(cs.customer.id)) }) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${cs.customer.fullName} • ${cs.customer.phone}", fontWeight = FontWeight.Bold)
                            Text(Formatters.formatAmount(cs.currentBalance, currency), color = semantic.danger)
                        }
                    }
                }
            }
            if (matchedTx.isNotEmpty()) {
                item { Text("${strings.transactionHistory} (${matchedTx.size})", fontWeight = FontWeight.Bold) }
                items(matchedTx, key = { "gt_${it.id}" }) { tx ->
                    LedgerCard(onClick = { onNavigate(CustomerDetailsRoute(tx.customerId)) }) {
                        Text("${tx.description} • ${Formatters.formatAmount(tx.amount, currency)} • ${tx.type}")
                    }
                }
            }
            if (matchedSms.isNotEmpty()) {
                item { Text("SMS (${matchedSms.size})", fontWeight = FontWeight.Bold) }
                items(matchedSms, key = { "gs_${it.id}" }) { s ->
                    LedgerCard(onClick = { onNavigate(SmsHubRoute) }) {
                        Text("${s.customerName} (${s.phoneNumber})", fontWeight = FontWeight.Bold)
                        Text(s.messageBody, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                }
            }
            if (matchedTransfers.isNotEmpty()) {
                item { Text("${strings.incomingTransfers} (${matchedTransfers.size})", fontWeight = FontWeight.Bold) }
                items(matchedTransfers, key = { "gtr_${it.id}" }) { tr ->
                    LedgerCard(onClick = { onNavigate(TransfersRoute) }) {
                        Text("${tr.company} #${tr.referenceNumber} • ${tr.senderName} • ${Formatters.formatAmount(tr.amount, currency)}")
                    }
                }
            }
            if (matchedInvoices.isNotEmpty()) {
                item { Text("${strings.invoices} (${matchedInvoices.size})", fontWeight = FontWeight.Bold) }
                items(matchedInvoices, key = { "gi_${it.id}" }) { inv ->
                    LedgerCard(onClick = { onNavigate(InvoicesRoute()) }) {
                        Text("${inv.invoiceNumber} • ${inv.customerName} • ${Formatters.formatAmount(inv.totalAmount, currency)}")
                    }
                }
            }
        }
    }
}

@Composable
fun AppLockOverlay(
    biometricEnabled: Boolean,
    pinEnabled: Boolean = true,
    onVerifyPin: (String) -> Boolean,
    onBiometricRequest: () -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val biometricStatus = remember(context) { BiometricAuthHelper.checkBiometricStatus(context) }
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = true) {
        context.findActivity()?.moveTaskToBack(true)
    }

    androidx.compose.runtime.LaunchedEffect(biometricEnabled) {
        if (biometricEnabled) {
            onBiometricRequest()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        LedgerCard(modifier = Modifier.widthIn(max = 420.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = if (biometricEnabled) Icons.Default.Fingerprint else Icons.Default.Lock,
                    contentDescription = if (strings.isArabic) "قفل الأمان" else "Security Lock",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = if (strings.isArabic) "دفتر الحسابات الذكي مقفل" else "Smart Ledger Locked",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (strings.isArabic) {
                        if (biometricEnabled && !pinEnabled) "استخدم البصمة أو التعرف على الوجه للوصول إلى السجلات المالية"
                        else "أدخل رمز PIN أو استخدم البصمة للمتابعة"
                    } else {
                        if (biometricEnabled && !pinEnabled) "Verify with fingerprint or face unlock to access financial records"
                        else "Enter your PIN or authenticate with biometrics to continue"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                if (biometricEnabled) {
                    StatusPill(
                        text = BiometricAuthHelper.statusLabel(biometricStatus, strings.isArabic),
                        textColor = if (biometricStatus == BiometricCapabilityStatus.AVAILABLE) semantic.success else semantic.warning,
                        backgroundColor = if (biometricStatus == BiometricCapabilityStatus.AVAILABLE) semantic.successContainer else semantic.warningContainer
                    )
                }
                if (pinEnabled || !biometricEnabled) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it; errorMsg = null },
                        label = { Text(if (strings.isArabic) "أدخل رمز PIN" else "Enter PIN Code") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("app_lock_pin_input")
                    )
                    if (errorMsg != null) {
                        Text(errorMsg!!, color = semantic.danger, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            if (!onVerifyPin(pinInput)) {
                                errorMsg = if (strings.isArabic) "رمز PIN غير صحيح" else "Incorrect PIN"
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("app_lock_unlock_button")
                    ) {
                        Text(if (strings.isArabic) "فتح القفل" else "Unlock")
                    }
                }
                if (biometricEnabled) {
                    if (!pinEnabled) {
                        Button(
                            onClick = onBiometricRequest,
                            modifier = Modifier.fillMaxWidth().testTag("app_lock_biometric_button")
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (strings.isArabic) "فتح بالبصمة / التعرف على الوجه" else "Unlock with Fingerprint / Face")
                        }
                    } else {
                        OutlinedButton(
                            onClick = onBiometricRequest,
                            modifier = Modifier.fillMaxWidth().testTag("app_lock_biometric_button")
                        ) {
                            Icon(Icons.Default.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (strings.isArabic) "فتح بالبصمة / التعرف على الوجه" else "Unlock with Fingerprint / Face")
                        }
                    }
                }
            }
        }
    }
}
