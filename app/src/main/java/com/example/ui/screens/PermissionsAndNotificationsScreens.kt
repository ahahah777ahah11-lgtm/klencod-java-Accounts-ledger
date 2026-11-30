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
    val activity = remember(context) { context.findActivity() }
    val permState by vm.permissionUiState.collectAsStateWithLifecycle()
    val isDefaultSms = remember(permState.lastRefreshedMillis) { vm.smsService.isDefaultSmsApp() }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, activity) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                vm.refreshPermissions(activity)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var lastRequestedPerm by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val perm = lastRequestedPerm
        lastRequestedPerm = null
        if (perm != null) {
            val updated = vm.onPermissionResult(perm, granted, activity)
            if (updated?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED) {
                vm.postMessage(
                    if (strings.isArabic) "تم رفض الصلاحية نهائياً؛ افتح إعدادات التطبيق لتفعيلها."
                    else "Permission permanently denied; open Android App Settings to enable it."
                )
            }
        } else {
            vm.refreshPermissions(activity)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("permissions_screen_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        strings.permissionsManager,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (strings.isArabic)
                            "نظام مركزي لإدارة الصلاحيات متوافق مع Google Play من Android 7 إلى Android 16+."
                        else
                            "Centralized Play-compliant permission manager (Android 7 through Android 16+).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        vm.refreshPermissions(activity)
                        vm.postMessage(if (strings.isArabic) "تم تحديث حالة الصلاحيات" else "Permission statuses refreshed")
                    },
                    modifier = Modifier.testTag("permissions_refresh_btn")
                ) {
                    Text(if (strings.isArabic) "تحديث" else "Refresh")
                }
            }
        }

        // Summary & Core Offline Guarantee Card
        item {
            LedgerCard(modifier = Modifier.testTag("permissions_summary_card")) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (strings.isArabic)
                                "الصلاحيات المفعلة: ${permState.grantedCount} / ${permState.totalCount}"
                            else
                                "Active Permissions: ${permState.grantedCount} / ${permState.totalCount}",
                            fontWeight = FontWeight.Bold
                        )
                        StatusPill(
                            text = "API ${permState.androidSdkVersion}",
                            textColor = MaterialTheme.colorScheme.primary,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusPill(
                            text = if (strings.isArabic) permState.networkStatus.transportLabelAr else permState.networkStatus.transportLabelEn,
                            textColor = if (permState.networkStatus.isConnected) semantic.success else semantic.warning,
                            backgroundColor = (if (permState.networkStatus.isConnected) semantic.success else semantic.warning).copy(alpha = 0.14f)
                        )
                        StatusPill(
                            text = if (permState.notificationsEnabledInSystem) {
                                if (strings.isArabic) "إشعارات النظام مفعلة" else "System Alerts On"
                            } else {
                                if (strings.isArabic) "إشعارات النظام معطلة" else "System Alerts Off"
                            },
                            textColor = if (permState.notificationsEnabledInSystem) semantic.success else semantic.warning,
                            backgroundColor = (if (permState.notificationsEnabledInSystem) semantic.success else semantic.warning).copy(alpha = 0.14f)
                        )
                        if (permState.permanentlyDeniedCount > 0) {
                            StatusPill(
                                text = if (strings.isArabic) "مرفوضة نهائياً: ${permState.permanentlyDeniedCount}" else "Perm. Denied: ${permState.permanentlyDeniedCount}",
                                textColor = semantic.danger,
                                backgroundColor = semantic.dangerContainer
                            )
                        }
                    }
                    Text(
                        text = if (strings.isArabic)
                            "تظل جميع العمليات المحاسبية الأساسية (العملاء، الديون، الدفعات، الفواتير، كشوفات الحساب والنسخ المحلي) تعمل 100% بدون أي صلاحيات إضافية."
                        else
                            "All core accounting features (customers, debts, payments, invoices, statements, and local backups) remain 100% functional if optional permissions are denied.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Centralized Permission Items
        items(permState.items, key = { it.descriptor.id.name }) { item ->
            val manifestPerm = item.descriptor.manifestPermission
            PermissionDetailCard(
                item = item,
                okColor = semantic.success,
                warnColor = semantic.warning,
                dangerColor = semantic.danger,
                onRequest = {
                    if (manifestPerm != null) {
                        lastRequestedPerm = manifestPerm
                        vm.markPermissionRequested(manifestPerm)
                        launcher.launch(manifestPerm)
                    }
                },
                onOpenSettings = {
                    if (item.descriptor.id == com.example.permissions.AppPermissionId.POST_NOTIFICATIONS) {
                        com.example.permissions.AndroidSettingsManager.openNotificationSettings(context)
                    } else {
                        com.example.permissions.AndroidSettingsManager.openAppSettings(context)
                    }
                }
            )
        }

        // Battery Optimization & Background Scheduling Status
        item {
            LedgerCard(modifier = Modifier.testTag("permissions_battery_card")) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (strings.isArabic) "تحسين البطارية وجدولة الخلفية" else "Battery Optimization & WorkManager",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (permState.batteryOptimization.isIgnoringBatteryOptimizations) {
                                if (strings.isArabic) "مستثنى" else "Unrestricted"
                            } else {
                                if (strings.isArabic) "مقيد بالنظام" else "Optimized"
                            },
                            textColor = if (permState.batteryOptimization.isIgnoringBatteryOptimizations) semantic.success else semantic.warning,
                            backgroundColor = (if (permState.batteryOptimization.isIgnoringBatteryOptimizations) semantic.success else semantic.warning).copy(alpha = 0.14f)
                        )
                    }
                    Text(
                        text = if (strings.isArabic)
                            "يعمل WorkManager بدون طلب صلاحيات إنذار دقيق خطرة أو استثناء قسري للبطارية. في بعض الأجهزة قد يؤخر توفير الطاقة المهام الدورية."
                        else
                            "WorkManager handles reminders, recurring invoices, and daily backups without invasive exact-alarm permissions. Restrictive OEM battery savers can delay background jobs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { com.example.permissions.AndroidSettingsManager.openBatteryOptimizationSettings(context) },
                        modifier = Modifier.fillMaxWidth().testTag("perm_battery_settings_btn")
                    ) {
                        Text(if (strings.isArabic) "فتح إعدادات تحسين البطارية" else "Open Battery Optimization Settings")
                    }
                }
            }
        }

        // Messaging Role Policy Card
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (strings.isArabic) "سياسة الرسائل (SMS و WhatsApp)" else "Messaging Policy (SMS & WhatsApp)", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        StatusPill(
                            text = if (isDefaultSms) "ROLE_SMS" else "User-Action Intents",
                            textColor = semantic.success,
                            backgroundColor = semantic.successContainer
                        )
                    }
                    Text(
                        text = if (strings.isArabic)
                            "لا يطلب التطبيق SEND_SMS ولا يرسل رسائل في الخلفية أبداً؛ يفتح تطبيق الرسائل (ACTION_SENDTO) أو واتساب بموافقة المستخدم الصريحة."
                        else
                            "Smart Ledger never requests SEND_SMS or sends silent SMS. Messaging always opens Android SMS (ACTION_SENDTO) or WhatsApp for explicit user confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // System Shortcuts
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { com.example.permissions.AndroidSettingsManager.openNotificationSettings(context) },
                    modifier = Modifier.weight(1f).testTag("perm_notification_settings_btn")
                ) {
                    Text(if (strings.isArabic) "إعدادات الإشعارات" else "Notification Settings")
                }
                PrimaryActionButton(
                    text = if (strings.isArabic) "إعدادات التطبيق" else "App System Settings",
                    onClick = { com.example.permissions.AndroidSettingsManager.openAppSettings(context) },
                    modifier = Modifier.weight(1f).testTag("perm_system_settings_btn")
                )
            }
        }
    }
}

@Composable
private fun PermissionDetailCard(
    item: com.example.permissions.PermissionItemState,
    okColor: androidx.compose.ui.graphics.Color,
    warnColor: androidx.compose.ui.graphics.Color,
    dangerColor: androidx.compose.ui.graphics.Color,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val strings = LocalAppStrings.current
    val d = item.descriptor
    val title = if (strings.isArabic) d.titleAr else d.titleEn
    val desc = if (strings.isArabic) d.descriptionAr else d.descriptionEn
    val purpose = if (strings.isArabic) d.purposeAr else d.purposeEn
    val fallback = if (strings.isArabic) d.fallbackAr else d.fallbackEn
    val features = if (strings.isArabic) d.affectedFeaturesAr else d.affectedFeaturesEn

    val reqLabel = when (d.requirement) {
        com.example.permissions.PermissionRequirement.REQUIRED -> if (strings.isArabic) "أساسية" else "Required"
        com.example.permissions.PermissionRequirement.CONDITIONAL -> if (strings.isArabic) "مشروطة" else "Conditional"
        com.example.permissions.PermissionRequirement.OPTIONAL -> if (strings.isArabic) "اختيارية" else "Optional"
        com.example.permissions.PermissionRequirement.ZERO_PERMISSION -> if (strings.isArabic) "بدون صلاحية" else "Zero-Permission"
    }

    val (statusLabel, statusColor) = when (item.status) {
        com.example.permissions.PermissionGrantStatus.GRANTED ->
            (if (strings.isArabic) "ممنوحة" else "Granted") to okColor
        com.example.permissions.PermissionGrantStatus.DENIED ->
            (if (strings.isArabic) "غير ممنوحة" else "Denied") to warnColor
        com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED ->
            (if (strings.isArabic) "مرفوضة نهائياً" else "Permanently Denied") to dangerColor
        com.example.permissions.PermissionGrantStatus.UNAVAILABLE_HARDWARE ->
            (if (strings.isArabic) "عتاد غير متوفر" else "Hardware Unavailable") to warnColor
        com.example.permissions.PermissionGrantStatus.NOT_REQUIRED_ON_OS_VERSION ->
            (if (strings.isArabic) "تلقائية بهذا الإصدار" else "Auto on OS Version") to okColor
    }

    val tagKey = d.id.name.lowercase()

    LedgerCard(modifier = Modifier.testTag("perm_card_$tagKey")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusPill(
                    text = statusLabel,
                    textColor = statusColor,
                    backgroundColor = statusColor.copy(alpha = 0.14f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = reqLabel,
                    textColor = MaterialTheme.colorScheme.primary,
                    backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                )
                Text(
                    text = purpose,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (strings.isArabic)
                    "الميزات المتأثرة: ${features.joinToString(" • ")}"
                else
                    "Affected features: ${features.joinToString(" • ")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = fallback,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (item.canRequestInApp) {
                PrimaryActionButton(
                    text = if (strings.isArabic) "طلب الصلاحية الآن" else "Request Permission",
                    onClick = onRequest,
                    modifier = Modifier.fillMaxWidth().testTag("perm_request_$tagKey")
                )
            } else if (item.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED) {
                SecondaryActionButton(
                    text = if (strings.isArabic) "تفعيل من إعدادات النظام" else "Open Android Settings",
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth().testTag("perm_settings_$tagKey")
                )
            } else if (d.id == com.example.permissions.AppPermissionId.POST_NOTIFICATIONS &&
                item.status == com.example.permissions.PermissionGrantStatus.GRANTED
            ) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth().testTag("perm_settings_$tagKey")
                ) {
                    Text(if (strings.isArabic) "ضبط قنوات الإشعارات" else "Configure System Channels")
                }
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
