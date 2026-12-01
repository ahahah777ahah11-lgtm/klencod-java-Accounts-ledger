package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.cloud.findActivity
import com.example.database.AppDatabase
import com.example.models.CategoryBudgetEntity
import com.example.models.SmsMethod
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import com.example.ui.MainViewModel
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.navigation.*
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import java.util.Calendar

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onNavigate: (Any) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val currentSettings by vm.settings.collectAsStateWithLifecycle()
    val currencies by vm.currencies.collectAsStateWithLifecycle()
    val customers by vm.customerSummaries.collectAsStateWithLifecycle()
    val transactions by vm.allTransactions.collectAsStateWithLifecycle()

    var storeName by remember { mutableStateOf(currentSettings.storeName) }
    var contactPhone by remember { mutableStateOf(currentSettings.contactPhone) }
    var currencyCode by remember { mutableStateOf(currentSettings.defaultCurrencyCode) }
    var allowCredit by remember { mutableStateOf(currentSettings.allowCreditBalances) }
    var graceDays by remember { mutableStateOf(currentSettings.overdueDaysGrace.toString()) }
    var reminderInterval by remember { mutableStateOf(currentSettings.minReminderIntervalHours.toString()) }
    var batchSizeText by remember { mutableStateOf(currentSettings.batchSizeLimit.toString()) }
    var daysBeforeText by remember { mutableStateOf(currentSettings.reminderDaysBeforeDue.toString()) }
    var maxRemindersText by remember { mutableStateOf(currentSettings.maxReminderCount.toString()) }
    var smsMethod by remember { mutableStateOf(currentSettings.defaultSmsMethod) }
    var themeMode by remember { mutableStateOf(currentSettings.themeMode) }
    var languageCode by remember { mutableStateOf(currentSettings.languageCode) }
    var accentTheme by remember { mutableStateOf(currentSettings.accentTheme) }
    var autoReminders by remember { mutableStateOf(currentSettings.autoRemindersEnabled) }

    val syncPrefs by vm.syncPreferences.collectAsStateWithLifecycle()
    var merchantAddress by remember { mutableStateOf(syncPrefs.merchantAddress) }
    var lastSyncedAddress by remember { mutableStateOf<String?>(null) }
    val categoryBudgets by vm.categoryBudgets.collectAsStateWithLifecycle()
    val expensesIncome by vm.expensesIncome.collectAsStateWithLifecycle()
    val currencySymbol = vm.currentCurrencySymbol()
    val biometricStatus = remember(context) { BiometricAuthHelper.checkBiometricStatus(context) }

    var pinLockEnabled by remember { mutableStateOf(currentSettings.pinLockEnabled) }
    var biometricLockEnabled by remember { mutableStateOf(currentSettings.biometricLockEnabled) }
    var requireBiometricSensitive by remember { mutableStateOf(syncPrefs.requireBiometricForSensitiveActions) }
    var requireBiometricDashboard by remember { mutableStateOf(syncPrefs.requireBiometricForDashboard) }
    var newPinInput by remember { mutableStateOf("") }

    var lastSyncedSettings by remember { mutableStateOf<com.example.models.SettingsEntity?>(null) }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.setMerchantLogo(uri)
        }
    }

    var budgetCategory by remember { mutableStateOf("Operating") }
    var budgetLimitText by remember { mutableStateOf("") }
    var budgetThresholdText by remember { mutableStateOf("80") }

    val permissionUiState by vm.permissionUiState.collectAsStateWithLifecycle()
    val contactsState = permissionUiState.stateFor(com.example.permissions.AppPermissionId.READ_CONTACTS)
    val cameraState = permissionUiState.stateFor(com.example.permissions.AppPermissionId.CAMERA)
    val notifState = permissionUiState.stateFor(com.example.permissions.AppPermissionId.POST_NOTIFICATIONS)
    val activity = remember(context) { context.findActivity() }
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
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val p = lastRequestedPerm
        lastRequestedPerm = null
        if (p != null) {
            vm.onPermissionResult(p, granted, activity)
        } else {
            vm.refreshPermissions(activity)
        }
    }

    LaunchedEffect(currentSettings) {
        val prev = lastSyncedSettings
        if (prev == null) {
            storeName = currentSettings.storeName
            contactPhone = currentSettings.contactPhone
            currencyCode = currentSettings.defaultCurrencyCode
            allowCredit = currentSettings.allowCreditBalances
            graceDays = currentSettings.overdueDaysGrace.toString()
            reminderInterval = currentSettings.minReminderIntervalHours.toString()
            batchSizeText = currentSettings.batchSizeLimit.toString()
            daysBeforeText = currentSettings.reminderDaysBeforeDue.toString()
            maxRemindersText = currentSettings.maxReminderCount.toString()
            smsMethod = currentSettings.defaultSmsMethod
            themeMode = currentSettings.themeMode
            languageCode = currentSettings.languageCode
            accentTheme = currentSettings.accentTheme
            autoReminders = currentSettings.autoRemindersEnabled
            pinLockEnabled = currentSettings.pinLockEnabled
            biometricLockEnabled = currentSettings.biometricLockEnabled
        } else {
            if (currentSettings.storeName != prev.storeName) storeName = currentSettings.storeName
            if (currentSettings.contactPhone != prev.contactPhone) contactPhone = currentSettings.contactPhone
            if (currentSettings.defaultCurrencyCode != prev.defaultCurrencyCode) currencyCode = currentSettings.defaultCurrencyCode
            if (currentSettings.allowCreditBalances != prev.allowCreditBalances) allowCredit = currentSettings.allowCreditBalances
            if (currentSettings.overdueDaysGrace != prev.overdueDaysGrace) graceDays = currentSettings.overdueDaysGrace.toString()
            if (currentSettings.minReminderIntervalHours != prev.minReminderIntervalHours) reminderInterval = currentSettings.minReminderIntervalHours.toString()
            if (currentSettings.batchSizeLimit != prev.batchSizeLimit) batchSizeText = currentSettings.batchSizeLimit.toString()
            if (currentSettings.reminderDaysBeforeDue != prev.reminderDaysBeforeDue) daysBeforeText = currentSettings.reminderDaysBeforeDue.toString()
            if (currentSettings.maxReminderCount != prev.maxReminderCount) maxRemindersText = currentSettings.maxReminderCount.toString()
            if (currentSettings.defaultSmsMethod != prev.defaultSmsMethod) smsMethod = currentSettings.defaultSmsMethod
            if (currentSettings.themeMode != prev.themeMode) themeMode = currentSettings.themeMode
            if (currentSettings.languageCode != prev.languageCode) languageCode = currentSettings.languageCode
            if (currentSettings.accentTheme != prev.accentTheme) accentTheme = currentSettings.accentTheme
            if (currentSettings.autoRemindersEnabled != prev.autoRemindersEnabled) autoReminders = currentSettings.autoRemindersEnabled
            if (currentSettings.pinLockEnabled != prev.pinLockEnabled) pinLockEnabled = currentSettings.pinLockEnabled
            if (currentSettings.biometricLockEnabled != prev.biometricLockEnabled) biometricLockEnabled = currentSettings.biometricLockEnabled
        }
        lastSyncedSettings = currentSettings
    }
    LaunchedEffect(syncPrefs) {
        requireBiometricSensitive = syncPrefs.requireBiometricForSensitiveActions
        requireBiometricDashboard = syncPrefs.requireBiometricForDashboard
        if (lastSyncedAddress == null || syncPrefs.merchantAddress != lastSyncedAddress) {
            merchantAddress = syncPrefs.merchantAddress
            lastSyncedAddress = syncPrefs.merchantAddress
        }
    }

    fun persist() {
        vm.updateMerchantProfile(storeName, contactPhone, merchantAddress, notifyUser = false)
        vm.updateSettings(
            currentSettings.copy(
                storeName = storeName.trim().ifBlank { "Smart Ledger" },
                contactPhone = contactPhone.trim(),
                defaultCurrencyCode = currencyCode,
                allowCreditBalances = allowCredit,
                overdueDaysGrace = graceDays.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                minReminderIntervalHours = reminderInterval.toIntOrNull()?.coerceAtLeast(1) ?: 24,
                batchSizeLimit = batchSizeText.toIntOrNull()?.coerceIn(1, 20) ?: 20,
                reminderDaysBeforeDue = daysBeforeText.toIntOrNull()?.coerceIn(0, 30) ?: 2,
                maxReminderCount = maxRemindersText.toIntOrNull()?.coerceIn(1, 20) ?: 3,
                defaultSmsMethod = smsMethod,
                themeMode = themeMode,
                languageCode = languageCode,
                accentTheme = accentTheme,
                autoRemindersEnabled = autoReminders
            )
        )
        vm.postMessage(if (languageCode != "en") "تم حفظ جميع الإعدادات" else "Settings saved")
    }

    val dbFileSizeKb = remember(transactions.size) {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        if (dbFile.exists()) dbFile.length() / 1024L else 0L
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(strings.settings, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                if (strings.isArabic) "17 قسماً متكاملاً لإدارة النظام، المظهر، الرسائل، التذكيرات، الحماية والبيانات" else "17 Organized Settings Categories for Ledger, Themes, SMS, Reminders, Security & Data",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Category 1-4: Merchant Profile, General, Language, Themes, Icons
        item {
            val logoBitmap = remember(syncPrefs.merchantLogoPath) {
                val path = syncPrefs.merchantLogoPath
                if (path.isNotBlank() && java.io.File(path).exists()) {
                    runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
                } else {
                    null
                }
            }
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "1. بيانات التاجر والمتجر واللغة (RTL/LTR)" else "1. Merchant Profile, General & Language", fontWeight = FontWeight.Bold)

                    // Merchant Logo Picker Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (logoBitmap != null) {
                                Image(
                                    bitmap = logoBitmap,
                                    contentDescription = if (strings.isArabic) "شعار التاجر" else "Merchant Logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Store,
                                    contentDescription = if (strings.isArabic) "شعار التاجر الافتراضي" else "Default Merchant Logo",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (strings.isArabic) "شعار التاجر / المتجر (يظهر في الكشوفات)" else "Merchant / Store Logo (shown on statements)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(
                                    onClick = {
                                        logoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.testTag("pick_merchant_logo_button")
                                ) {
                                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(if (strings.isArabic) (if (logoBitmap != null) "تغيير الشعار" else "اختيار الشعار") else (if (logoBitmap != null) "Change Logo" else "Choose Logo"))
                                }
                                if (logoBitmap != null) {
                                    IconButton(
                                        onClick = { vm.clearMerchantLogo() },
                                        modifier = Modifier.testTag("remove_merchant_logo_button")
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = if (strings.isArabic) "إزالة الشعار" else "Remove Logo",
                                            tint = semantic.danger
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = storeName,
                        onValueChange = { storeName = it },
                        label = { Text(if (strings.isArabic) "اسم التاجر / المتجر" else "Merchant / Store Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_store_name_input")
                    )
                    OutlinedTextField(
                        value = merchantAddress,
                        onValueChange = { merchantAddress = it },
                        label = { Text(if (strings.isArabic) "عنوان التاجر / المتجر" else "Merchant / Store Address") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("settings_merchant_address_input")
                    )
                    OutlinedTextField(
                        value = contactPhone,
                        onValueChange = { contactPhone = it },
                        label = { Text(if (strings.isArabic) "رقم التواصل" else "Contact Phone") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "حفظ بيانات التاجر والعنوان" else "Save Merchant Name & Address",
                        onClick = { vm.updateMerchantProfile(storeName, contactPhone, merchantAddress) },
                        modifier = Modifier.fillMaxWidth().testTag("save_merchant_profile_button")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = languageCode == "ar",
                            onClick = {
                                languageCode = "ar"
                                vm.updateSettings(currentSettings.copy(languageCode = "ar"))
                            },
                            label = { Text("العربية (RTL)") },
                            modifier = Modifier.testTag("lang_ar_chip")
                        )
                        FilterChip(
                            selected = languageCode == "en",
                            onClick = {
                                languageCode = "en"
                                vm.updateSettings(currentSettings.copy(languageCode = "en"))
                            },
                            label = { Text("English (LTR)") },
                            modifier = Modifier.testTag("lang_en_chip")
                        )
                    }

                    Text(if (strings.isArabic) "2-4. المظهر، الألوان، الخطوط والأيقونات" else "2-4. Themes, Colors, Fonts & Icons", fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("light" to (if (strings.isArabic) "نهاري" else "Light"), "dark" to (if (strings.isArabic) "ليلي" else "Dark"), "system" to (if (strings.isArabic) "النظام" else "System")).forEach { (key, label) ->
                            FilterChip(
                                selected = themeMode == key,
                                onClick = {
                                    themeMode = key
                                    vm.updateSettings(currentSettings.copy(themeMode = key))
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = accentTheme == preset.key,
                                onClick = {
                                    accentTheme = preset.key
                                    vm.updateSettings(currentSettings.copy(accentTheme = preset.key))
                                },
                                label = { Text(if (strings.isArabic) preset.labelAr else preset.labelEn) }
                            )
                        }
                    }
                    PrimaryActionButton(
                        text = strings.appearanceCustomizer,
                        onClick = { onNavigate(AppearanceCustomizerRoute) },
                        modifier = Modifier.fillMaxWidth().testTag("open_appearance_studio_button")
                    )
                }
            }
        }

        // Category 5-8: Customers, Debts, Payments, Currencies
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "5-8. العملاء والديون والمدفوعات والعملات" else "5-8. Customers, Debts, Payments & Currencies", fontWeight = FontWeight.Bold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        currencies.forEach { c ->
                            FilterChip(selected = currencyCode == c.code, onClick = { currencyCode = c.code }, label = { Text("${c.code} (${c.symbol})") })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "السماح بالأرصدة الدائنة (الدفع الزائد)" else "Allow Credit Balances (Overpayments)", modifier = Modifier.weight(1f))
                        Switch(checked = allowCredit, onCheckedChange = { allowCredit = it })
                    }
                    SecondaryActionButton(strings.customerGroups, onClick = { onNavigate(CustomerGroupsRoute) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // Category 9-11: SMS, Batches (<=20), Reminders, Notifications
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (strings.isArabic) "9-11. الرسائل (SMS) والدفعات والتذكيرات والإشعارات" else "9-11. SMS, Batches, Reminders & Notifications", fontWeight = FontWeight.Bold)
                    Text(if (strings.isArabic) "طريقة المراسلة الافتراضية" else "Default Messaging Method", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = smsMethod != SmsMethod.WHATSAPP.name,
                            onClick = { smsMethod = SmsMethod.INTENT_APP.name },
                            label = { Text(if (strings.isArabic) "تطبيق الرسائل (SMS)" else "Messaging App") }
                        )
                        FilterChip(
                            selected = smsMethod == SmsMethod.WHATSAPP.name,
                            onClick = { smsMethod = SmsMethod.WHATSAPP.name },
                            label = { Text(if (strings.isArabic) "واتساب (WhatsApp)" else "WhatsApp") }
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(batchSizeText, { batchSizeText = it }, label = { Text(if (strings.isArabic) "حجم الدفعة (≤20)" else "Batch Size (≤20)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(graceDays, { graceDays = it }, label = { Text(if (strings.isArabic) "أيام السماح" else "Grace Days") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(daysBeforeText, { daysBeforeText = it }, label = { Text(if (strings.isArabic) "تذكير قبل (أيام)" else "Before Due (d)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                        OutlinedTextField(maxRemindersText, { maxRemindersText = it }, label = { Text(if (strings.isArabic) "حد التذكيرات" else "Max Reminders") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(reminderInterval, { reminderInterval = it }, label = { Text(if (strings.isArabic) "حماية التكرار (ساعة)" else "Cooldown (hrs)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "تفعيل التذكير وفحص الاستحقاق في الخلفية" else "Auto Background Reminder Worker", modifier = Modifier.weight(1f))
                        Switch(checked = autoReminders, onCheckedChange = { autoReminders = it })
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(strings.smsHub, onClick = { onNavigate(SmsHubRoute) }, modifier = Modifier.weight(1f))
                        SecondaryActionButton(strings.notificationsCenter, onClick = { onNavigate(NotificationsCenterRoute) }, modifier = Modifier.weight(1f))
                    }
                    SecondaryActionButton(strings.remindersCenter, onClick = { onNavigate(RemindersCenterRoute) }, modifier = Modifier.fillMaxWidth())

                    PrimaryActionButton(text = strings.save, onClick = { persist() }, modifier = Modifier.fillMaxWidth().testTag("save_settings_button"))
                }
            }
        }

        // Category 12: Security & PIN/Biometric Lock
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "12. الأمان والحماية (PIN والبصمة)" else "12. Security Lock (PIN & Biometrics)", fontWeight = FontWeight.Bold)
                    StatusPill(
                        text = BiometricAuthHelper.statusLabel(biometricStatus, strings.isArabic),
                        textColor = if (biometricStatus == BiometricCapabilityStatus.AVAILABLE) semantic.success else semantic.warning,
                        backgroundColor = if (biometricStatus == BiometricCapabilityStatus.AVAILABLE) semantic.successContainer else semantic.warningContainer
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "تفعيل قفل التطبيق برمز PIN" else "Enable PIN App Lock", modifier = Modifier.weight(1f))
                        Switch(checked = pinLockEnabled, onCheckedChange = { pinLockEnabled = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (strings.isArabic) "قفل التطبيق بالبصمة / التعرف على الوجه" else "Fingerprint / Face Recognition Lock",
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = biometricLockEnabled,
                            onCheckedChange = { biometricLockEnabled = it },
                            modifier = Modifier.testTag("settings_biometric_switch")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (strings.isArabic) "طلب البصمة عند استعادة النسخ الاحتياطية" else "Require Biometrics Before Backup Restores",
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = requireBiometricSensitive,
                            onCheckedChange = { requireBiometricSensitive = it },
                            modifier = Modifier.testTag("settings_sensitive_biometric_switch")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (strings.isArabic) "طلب البصمة لفتح لوحة التحكم والقوائم المالية" else "Require Biometrics for Dashboard & Statements",
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = requireBiometricDashboard,
                            onCheckedChange = { requireBiometricDashboard = it },
                            modifier = Modifier.testTag("settings_dashboard_biometric_switch")
                        )
                    }
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { newPinInput = it },
                        label = { Text(if (strings.isArabic) "رمز PIN جديد (4-8 أرقام - اختياري مع البصمة)" else "Set / Change PIN (optional if Biometrics active)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_pin_input")
                    )
                    SecondaryActionButton(
                        text = if (strings.isArabic) "حفظ إعدادات الحماية والبصمة" else "Save Security & Biometric Settings",
                        onClick = {
                            vm.configureSecurityLock(
                                pinEnabled = pinLockEnabled,
                                newPin = newPinInput.ifBlank { null },
                                biometricEnabled = biometricLockEnabled,
                                requireBiometricSensitive = requireBiometricSensitive,
                                requireBiometricDashboard = requireBiometricDashboard
                            )
                            newPinInput = ""
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_security_lock_button")
                    )
                }
            }
        }

        // Category Spending Limits & Budget Alerts
        item {
            val nowCal = remember { Calendar.getInstance() }
            val monthSpentByCat = remember(expensesIncome) {
                val monthStart = (nowCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                expensesIncome
                    .filter { it.type == "EXPENSE" && it.dateMillis >= monthStart }
                    .groupBy { it.category.trim().lowercase() }
                    .mapValues { (_, list) -> list.sumOf { it.amount } }
            }
            val presetCategories = remember(expensesIncome) {
                (listOf("Operating", "Rent", "Utilities", "Salaries", "Supplies", "Marketing", "Transport") +
                    expensesIncome.filter { it.type == "EXPENSE" }.map { it.category.trim() })
                    .filter { it.isNotBlank() }
                    .distinct()
            }

            LedgerCard(modifier = Modifier.testTag("category_budget_settings_card")) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        if (strings.isArabic) "حدود الإنفاق الشهرية وتنبيهات الميزانية" else "Category Spending Limits & Budget Alerts",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (strings.isArabic) "تحديد سقف إنفاق شهري لكل فئة وإرسال إشعار عند الاقتراب أو التجاوز." else "Set monthly expense limits per category and trigger notifications when approaching or exceeding budget.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        presetCategories.forEach { cat ->
                            FilterChip(
                                selected = budgetCategory.equals(cat, ignoreCase = true),
                                onClick = { budgetCategory = cat },
                                label = { Text(cat) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = budgetCategory,
                        onValueChange = { budgetCategory = it },
                        label = { Text(if (strings.isArabic) "فئة المصروف *" else "Expense Category *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("budget_category_input")
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = budgetLimitText,
                            onValueChange = { budgetLimitText = it },
                            label = { Text(if (strings.isArabic) "الحد الشهري *" else "Monthly Limit *") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("budget_limit_input")
                        )
                        OutlinedTextField(
                            value = budgetThresholdText,
                            onValueChange = { budgetThresholdText = it },
                            label = { Text(if (strings.isArabic) "نسبة التنبيه %" else "Alert at %") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("budget_threshold_input")
                        )
                    }
                    PrimaryActionButton(
                        text = if (strings.isArabic) "حفظ حد الإنفاق للفئة" else "Save Category Spending Limit",
                        icon = Icons.Default.Add,
                        onClick = {
                            val limit = Formatters.parseAmount(budgetLimitText)
                            val pct = budgetThresholdText.toIntOrNull()?.coerceIn(10, 100) ?: 80
                            when {
                                budgetCategory.isBlank() -> vm.postMessage(if (strings.isArabic) "أدخل اسم الفئة" else "Enter expense category")
                                limit == null || limit <= 0.0 -> vm.postMessage(if (strings.isArabic) "أدخل حداً شهرياً صالحاً" else "Enter valid monthly limit")
                                else -> vm.saveCategoryBudget(budgetCategory.trim(), limit, pct) {
                                    budgetLimitText = ""
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_category_budget_btn")
                    )

                    if (categoryBudgets.isNotEmpty()) {
                        HorizontalDivider()
                        categoryBudgets.forEach { b ->
                            val spent = monthSpentByCat[b.categoryName.trim().lowercase()] ?: 0.0
                            val ratio = if (b.monthlyLimit > 0.0) (spent / b.monthlyLimit).toFloat().coerceIn(0f, 1f) else 0f
                            val pct = if (b.monthlyLimit > 0.0) (spent / b.monthlyLimit * 100.0) else 0.0
                            val barColor = when {
                                pct >= 100.0 -> semantic.danger
                                pct >= b.warningThresholdPct -> semantic.warning
                                else -> semantic.success
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${b.categoryName} (${b.warningThresholdPct}%)", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${Formatters.formatAmount(spent, currencySymbol)} / ${Formatters.formatAmount(b.monthlyLimit, currencySymbol)} (${pct.toInt()}%)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = barColor
                                        )
                                    }
                                    IconButton(onClick = { vm.deleteCategoryBudget(b.id) }) {
                                        Icon(Icons.Default.Delete, contentDescription = strings.delete, tint = semantic.danger)
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                    color = barColor,
                                    trackColor = barColor.copy(alpha = 0.14f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Category 13-16: Permissions, Backup, Cloud Sync, Import/Export, Reports, Advanced Logs
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (strings.isArabic) "13-16. الصلاحيات، النسخ السحابي، الاستيراد والسجلات" else "13-16. Permissions, Cloud Backup, Import & Logs", fontWeight = FontWeight.Bold)
                    PermissionRow(
                        name = "READ_CONTACTS",
                        granted = contactsState?.isGrantedOrAutoAllowed == true,
                        permanentlyDenied = contactsState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED,
                        okColor = semantic.success,
                        warnColor = semantic.warning,
                        dangerColor = semantic.danger
                    ) {
                        if (contactsState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED) {
                            com.example.permissions.AndroidSettingsManager.openAppSettings(context)
                        } else {
                            lastRequestedPerm = Manifest.permission.READ_CONTACTS
                            vm.markPermissionRequested(Manifest.permission.READ_CONTACTS)
                            permLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    }
                    PermissionRow(
                        name = "CAMERA",
                        granted = cameraState?.isGrantedOrAutoAllowed == true,
                        permanentlyDenied = cameraState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED,
                        okColor = semantic.success,
                        warnColor = semantic.warning,
                        dangerColor = semantic.danger
                    ) {
                        if (cameraState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED) {
                            com.example.permissions.AndroidSettingsManager.openAppSettings(context)
                        } else {
                            lastRequestedPerm = Manifest.permission.CAMERA
                            vm.markPermissionRequested(Manifest.permission.CAMERA)
                            permLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionRow(
                            name = "POST_NOTIFICATIONS",
                            granted = notifState?.isGrantedOrAutoAllowed == true,
                            permanentlyDenied = notifState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED,
                            okColor = semantic.success,
                            warnColor = semantic.warning,
                            dangerColor = semantic.danger
                        ) {
                            if (notifState?.status == com.example.permissions.PermissionGrantStatus.PERMANENTLY_DENIED) {
                                com.example.permissions.AndroidSettingsManager.openNotificationSettings(context)
                            } else {
                                lastRequestedPerm = Manifest.permission.POST_NOTIFICATIONS
                                vm.markPermissionRequested(Manifest.permission.POST_NOTIFICATIONS)
                                permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }
                    PrimaryActionButton(
                        text = strings.cloudSync,
                        onClick = { onNavigate(CloudSyncRoute) },
                        modifier = Modifier.fillMaxWidth().testTag("settings_cloud_sync_button")
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(strings.permissionsManager, onClick = { onNavigate(PermissionsRoute) }, modifier = Modifier.weight(1f))
                        SecondaryActionButton(strings.backupRestore, onClick = { onNavigate(BackupRestoreRoute) }, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(strings.smsTemplates, onClick = { onNavigate(SmsTemplatesRoute) }, modifier = Modifier.weight(1f))
                        SecondaryActionButton(strings.importLogs, onClick = { onNavigate(ImportLogsRoute) }, modifier = Modifier.weight(1f))
                    }
                    OutlinedButton(
                        onClick = { com.example.permissions.AndroidSettingsManager.openAppSettings(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (strings.isArabic) "فتح إعدادات صلاحيات النظام" else "Open App System Permissions") }
                }
            }
        }

        // Category 17: App Info & Database Health
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (strings.isArabic) "17. معلومات التطبيق وقاعدة البيانات" else "17. Database & App Information", fontWeight = FontWeight.Bold)
                    Text("${strings.totalCustomers}: ${customers.size} | ${strings.transactionHistory}: ${transactions.size}")
                    Text("SQLite DB Size: ${dbFileSizeKb} KB (Schema v${AppDatabase.DATABASE_VERSION})")
                    Text("Package: ${BuildConfig.APPLICATION_ID}")
                    Text("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    name: String,
    granted: Boolean,
    permanentlyDenied: Boolean,
    okColor: androidx.compose.ui.graphics.Color,
    warnColor: androidx.compose.ui.graphics.Color,
    dangerColor: androidx.compose.ui.graphics.Color,
    onRequest: () -> Unit
) {
    val strings = LocalAppStrings.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val (label, col) = when {
                granted -> (if (strings.isArabic) "ممنوحة" else "Granted") to okColor
                permanentlyDenied -> (if (strings.isArabic) "مرفوضة نهائياً" else "Perm. Denied") to dangerColor
                else -> (if (strings.isArabic) "غير ممنوحة" else "Denied") to warnColor
            }
            StatusPill(
                text = label,
                textColor = col,
                backgroundColor = col.copy(alpha = 0.14f)
            )
            if (!granted) {
                OutlinedButton(onClick = onRequest) {
                    Text(if (permanentlyDenied) (if (strings.isArabic) "الإعدادات" else "Settings") else (if (strings.isArabic) "منح" else "Grant"))
                }
            }
        }
    }
}
