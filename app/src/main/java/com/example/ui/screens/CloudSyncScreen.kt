package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cloud.CloudBackupSnapshot
import com.example.cloud.DriveBackupFile
import com.example.cloud.GoogleAuthHelper
import com.example.cloud.GoogleSignInButton
import com.example.cloud.findActivity
import com.example.ui.CloudUiState
import com.example.ui.MainViewModel
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.GradientHeroBanner
import com.example.ui.components.LedgerCard
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalLedgerColors
import com.example.utils.Formatters
import com.example.utils.LocalAppStrings
import com.google.firebase.auth.FirebaseUser
import java.io.File

@Composable
fun CloudSyncScreen(
    vm: MainViewModel,
    onRequestSensitiveAuth: (String, () -> Unit) -> Unit = { _, action -> action() }
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    val firebaseUser by vm.firebaseUser.collectAsStateWithLifecycle()
    val syncPrefs by vm.syncPreferences.collectAsStateWithLifecycle()
    val driveFiles by vm.driveBackupFiles.collectAsStateWithLifecycle()
    val driveConsentIntent by vm.driveConsentIntent.collectAsStateWithLifecycle()
    val driveConnected by vm.driveConnected.collectAsStateWithLifecycle()
    val localDailyFiles by vm.localDailyBackups.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val restoreResult by vm.lastRestoreResult.collectAsStateWithLifecycle()

    var pendingCloudRestoreId by remember { mutableStateOf<String?>(null) }
    var pendingDriveRestore by remember { mutableStateOf<DriveBackupFile?>(null) }
    var pendingLocalRestore by remember { mutableStateOf<File?>(null) }

    val driveConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        vm.onGoogleDriveConsentResult(res.data, uploadBackup = true, activity = activity)
    }

    LaunchedEffect(driveConsentIntent) {
        val intentSender = driveConsentIntent?.intentSender ?: return@LaunchedEffect
        vm.clearDriveConsentPrompt()
        vm.suppressNextBackgroundLock()
        driveConsentLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GradientHeroBanner(
                title = strings.cloudSync,
                subtitle = if (strings.isArabic)
                    "مزامنة سحابية آمنة عبر Firebase Firestore و Google Drive ونسخ احتياطي يومي تلقائي"
                else
                    "Multi-device sync via Firebase Firestore, automatic Google Drive AppData, and daily scheduled backups",
                primaryLabel = if (strings.isArabic) "حالة المزامنة" else "Sync Health",
                primaryValue = syncPrefs.lastCloudSyncStatus.ifBlank {
                    if (firebaseUser != null) (if (strings.isArabic) "حساب Google متصل" else "Google Account Connected")
                    else (if (strings.isArabic) "يعمل محلياً دون اتصال" else "Offline Ready")
                }
            )
        }

        if (isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        }

        restoreResult?.let { res ->
            item {
                LedgerCard {
                    Text(
                        res.message,
                        fontWeight = FontWeight.Bold,
                        color = if (res.success) semantic.success else semantic.danger
                    )
                    if (res.success) {
                        Text("${strings.customers}: ${res.customersRestored} • ${strings.transactionHistory}: ${res.transactionsRestored}")
                    }
                }
            }
        }

        // 1. Daily Automatic Backup Scheduler Card
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (strings.isArabic) "النسخ الاحتياطي اليومي التلقائي" else "Automatic Daily Backup Schedule",
                            fontWeight = FontWeight.Bold
                        )
                        StatusPill(
                            text = if (syncPrefs.autoDailyBackupEnabled) (if (strings.isArabic) "مفعل يومياً" else "Daily ON")
                            else (if (strings.isArabic) "متوقف" else "OFF"),
                            textColor = if (syncPrefs.autoDailyBackupEnabled) semantic.success else semantic.warning,
                            backgroundColor = (if (syncPrefs.autoDailyBackupEnabled) semantic.success else semantic.warning).copy(alpha = 0.14f)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "تفعيل النسخ اليومي التلقائي (كل 24 ساعة)" else "Enable Automatic 24h Backup", modifier = Modifier.weight(1f))
                        Switch(
                            checked = syncPrefs.autoDailyBackupEnabled,
                            onCheckedChange = { vm.updateBackupSyncAutomation(autoDaily = it) },
                            modifier = Modifier.testTag("switch_auto_daily_backup")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "مزامنة السحابة التلقائية (Firestore)" else "Auto Sync with Firestore Cloud", modifier = Modifier.weight(1f))
                        Switch(
                            checked = syncPrefs.autoFirestoreSyncEnabled,
                            onCheckedChange = { vm.updateBackupSyncAutomation(autoFirestore = it) },
                            modifier = Modifier.testTag("switch_auto_firestore_sync")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "مزامنة Google Drive اليومية التلقائية" else "Auto Daily Sync to Google Drive", modifier = Modifier.weight(1f))
                        Switch(
                            checked = syncPrefs.autoDriveSyncEnabled,
                            onCheckedChange = { vm.updateBackupSyncAutomation(autoDrive = it) },
                            modifier = Modifier.testTag("switch_auto_drive_sync")
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (strings.isArabic) "رفع السحابة عبر Wi-Fi فقط" else "Wi-Fi Only for Cloud Uploads", modifier = Modifier.weight(1f))
                        Switch(
                            checked = syncPrefs.wifiOnlyCloudBackup,
                            onCheckedChange = { vm.updateBackupSyncAutomation(wifiOnly = it) }
                        )
                    }

                    if (syncPrefs.lastAutoBackupMillis > 0L) {
                        Text(
                            "${if (strings.isArabic) "آخر نسخة يومية:" else "Last Daily Backup:"} ${Formatters.formatDateTime(syncPrefs.lastAutoBackupMillis, strings.isArabic)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    PrimaryActionButton(
                        text = if (strings.isArabic) "تشغيل النسخ والمزامنة اليومية الآن" else "Run Daily Backup & Sync Now",
                        icon = Icons.Default.Schedule,
                        onClick = { vm.runDailyBackupAndSyncNow() },
                        modifier = Modifier.fillMaxWidth().testTag("run_daily_backup_now_btn")
                    )
                }
            }
        }

        // 2. Firebase Firestore Multi-Device Sync (Strictly Auth Gated)
        item {
            val activeUser = firebaseUser
            if (activeUser == null) {
                LedgerCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (strings.isArabic) "المزامنة السحابية متعددة الأجهزة (Firebase Firestore)" else "Firebase Firestore Multi-Device Sync",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (strings.isArabic)
                                "سجّل الدخول بحساب Google لمزامنة العملاء والمعاملات واستعادة حساباتك على أي جهاز آخر بأمان."
                            else
                                "Sign in with Google to synchronize customers and transactions to Firestore and restore across multiple devices.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        GoogleSignInButton(
                            label = if (strings.isArabic) "تسجيل الدخول عبر Google" else "Sign in with Google",
                            onAuthSuccess = {
                                vm.postMessage(if (strings.isArabic) "تم تسجيل الدخول السحابي بنجاح" else "Signed in to Google Cloud")
                            },
                            onAuthError = { err -> vm.postMessage(err) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                key(activeUser.uid) {
                    AuthenticatedFirestoreSyncCard(
                        vm = vm,
                        user = activeUser,
                        lastFirestoreSyncMillis = syncPrefs.lastFirestoreSyncMillis,
                        onSignOut = {
                            val cm = CredentialManager.create(context)
                            GoogleAuthHelper.signOut(cm, scope) {
                                vm.postMessage(if (strings.isArabic) "تم تسجيل الخروج السحابي" else "Signed out from cloud sync")
                            }
                        },
                        onRequestRestore = { snapshotId ->
                            pendingCloudRestoreId = snapshotId
                        }
                    )
                }
            }
        }

        // 3. Google Drive AppData Sync Card
        item {
            LedgerCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (strings.isArabic) "النسخ الاحتياطي والمزامنة عبر Google Drive" else "Google Drive Automatic Backup",
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (driveConnected) (if (strings.isArabic) "متصل" else "Connected")
                            else (if (strings.isArabic) "يتطلب ربط" else "Ready"),
                            textColor = if (driveConnected) semantic.success else MaterialTheme.colorScheme.primary,
                            backgroundColor = (if (driveConnected) semantic.success else MaterialTheme.colorScheme.primary).copy(alpha = 0.14f)
                        )
                    }
                    Text(
                        if (strings.isArabic)
                            "يحفظ نسخة مشفرة التكامل داخل مجلد التطبيق الخاص على Google Drive مع إمكانية الاستعادة في أي وقت."
                        else
                            "Stores checksum-verified snapshots inside your private Google Drive appDataFolder with one-tap restore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (syncPrefs.lastDriveSyncMillis > 0L) {
                        Text(
                            "${if (strings.isArabic) "آخر رفع إلى Drive:" else "Last Drive Upload:"} ${Formatters.formatDateTime(syncPrefs.lastDriveSyncMillis, strings.isArabic)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.success
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryActionButton(
                            text = if (strings.isArabic) "نسخ احتياطي إلى Drive" else "Backup to Drive",
                            icon = Icons.Default.CloudUpload,
                            onClick = { vm.syncWithGoogleDrive(uploadBackup = true, activity = activity) },
                            modifier = Modifier.weight(1f).testTag("sync_drive_upload_btn")
                        )
                        SecondaryActionButton(
                            text = if (strings.isArabic) "تحديث القائمة" else "List Drive",
                            icon = Icons.Default.CloudSync,
                            onClick = { vm.syncWithGoogleDrive(uploadBackup = false, activity = activity) },
                            modifier = Modifier.weight(1f).testTag("sync_drive_list_btn")
                        )
                    }
                    if (driveFiles.isNotEmpty()) {
                        HorizontalDivider()
                        driveFiles.forEach { file ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(file.name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                    Text("${file.sizeBytes / 1024L} KB • ${file.modifiedTime.take(10)}", style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = { pendingDriveRestore = file }) {
                                    Text(strings.restoreAction)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Local Rolling Daily Snapshots
        item {
            Text(
                if (strings.isArabic) "النسخ اليومية المحلية التلقائية (آخر 7 أيام)" else "Local Rolling Daily Snapshots (Last 7 Days)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (localDailyFiles.isEmpty()) {
            item {
                EmptyStateCard(
                    title = strings.noDataYet,
                    subtitle = if (strings.isArabic) "اضغط تشغيل النسخ اليومي أعلاه لإنشاء أول لقطة يومية" else "Tap Run Daily Backup above to generate the first snapshot"
                )
            }
        } else {
            items(localDailyFiles, key = { it.absolutePath }) { file ->
                LedgerCard {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(file.name, fontWeight = FontWeight.Bold)
                            Text(
                                "${file.length() / 1024L} KB • ${Formatters.formatDateTime(file.lastModified(), strings.isArabic)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = { pendingLocalRestore = file }) {
                            Text(strings.restoreAction)
                        }
                    }
                }
            }
        }
    }

    pendingCloudRestoreId?.let { snapshotId ->
        ConfirmActionDialog(
            title = if (strings.isArabic) "استعادة من السحابة" else "Restore from Firestore Cloud",
            message = if (strings.isArabic)
                "سيتم التحقق بالبصمة (إذا كانت مفعلة) واستعادة بيانات جميع العملاء والمعاملات والفواتير من النسخة السحابية."
            else
                "Restore customers, transactions, invoices, and settings from cloud snapshot '$snapshotId'?",
            confirmText = strings.confirm,
            dismissText = strings.cancel,
            onConfirm = {
                pendingCloudRestoreId = null
                onRequestSensitiveAuth(
                    if (strings.isArabic) "تأكيد البصمة قبل الاستعادة السحابية" else "Verify biometrics to restore cloud data"
                ) {
                    vm.restoreFromCloudBackup(snapshotId)
                }
            },
            onDismiss = { pendingCloudRestoreId = null }
        )
    }

    pendingDriveRestore?.let { file ->
        ConfirmActionDialog(
            title = if (strings.isArabic) "استعادة من Google Drive" else "Restore from Google Drive",
            message = if (strings.isArabic) "استعادة ملف ${file.name} من Google Drive؟" else "Restore ${file.name} from Google Drive?",
            confirmText = strings.confirm,
            dismissText = strings.cancel,
            onConfirm = {
                pendingDriveRestore = null
                onRequestSensitiveAuth(
                    if (strings.isArabic) "تأكيد البصمة لاستعادة Google Drive" else "Verify biometrics to restore Google Drive backup"
                ) {
                    vm.restoreFromGoogleDriveFile(file, activity = activity)
                }
            },
            onDismiss = { pendingDriveRestore = null }
        )
    }

    pendingLocalRestore?.let { file ->
        ConfirmActionDialog(
            title = if (strings.isArabic) "استعادة نسخة يومية محلية" else "Restore Daily Local Backup",
            message = if (strings.isArabic) "معاينة واستعادة ${file.name}؟" else "Inspect ${file.name} for restore?",
            confirmText = strings.confirm,
            dismissText = strings.cancel,
            onConfirm = {
                pendingLocalRestore = null
                onRequestSensitiveAuth(
                    if (strings.isArabic) "تأكيد البصمة قبل الاستعادة" else "Verify biometrics before restoring"
                ) {
                    vm.inspectLocalDailyBackupFile(file)
                }
            },
            onDismiss = { pendingLocalRestore = null }
        )
    }
}

@Composable
private fun AuthenticatedFirestoreSyncCard(
    vm: MainViewModel,
    user: FirebaseUser,
    lastFirestoreSyncMillis: Long,
    onSignOut: () -> Unit,
    onRequestRestore: (String) -> Unit
) {
    val strings = LocalAppStrings.current
    val semantic = LocalLedgerColors.current
    val profileState by vm.cloudProfileState.collectAsStateWithLifecycle()
    val backupsState by vm.cloudBackupsState.collectAsStateWithLifecycle()
    val customersState by vm.cloudSyncedCustomersState.collectAsStateWithLifecycle()

    LedgerCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        user.displayName?.takeIf { it.isNotBlank() } ?: user.email ?: user.uid,
                        fontWeight = FontWeight.Bold
                    )
                    if (!user.email.isNullOrBlank()) {
                        Text(user.email!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton(onClick = onSignOut) {
                    Text(if (strings.isArabic) "خروج" else "Sign Out")
                }
            }

            if (lastFirestoreSyncMillis > 0L) {
                Text(
                    "${if (strings.isArabic) "آخر مزامنة:" else "Last Sync:"} ${Formatters.formatDateTime(lastFirestoreSyncMillis, strings.isArabic)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.success
                )
            }

            when (val pState = profileState) {
                is CloudUiState.Loading -> CircularProgressIndicator()
                is CloudUiState.Error -> Text(pState.message, color = semantic.danger, style = MaterialTheme.typography.bodySmall)
                is CloudUiState.Success -> {
                    pState.data?.let { profile ->
                        Text(
                            if (strings.isArabic)
                                "السحابة: ${profile.customerCount} عميل • ${profile.transactionCount} معاملة • ${profile.lastSyncedDevice}"
                            else
                                "Cloud: ${profile.customerCount} customers • ${profile.transactionCount} tx • ${profile.lastSyncedDevice}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            PrimaryActionButton(
                text = if (strings.isArabic) "مزامنة البيانات الآن مع Firestore" else "Sync Now to Firebase Firestore",
                icon = Icons.Default.CloudSync,
                onClick = { vm.syncNowToFirestore() },
                modifier = Modifier.fillMaxWidth().testTag("firestore_sync_now_btn")
            )

            when (val cState = customersState) {
                is CloudUiState.Success -> {
                    Text(
                        "${if (strings.isArabic) "سجلات العملاء المزامنة في السحابة:" else "Synced Cloud Customer Records:"} ${cState.data.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                is CloudUiState.Error -> Text(cState.message, color = semantic.danger, style = MaterialTheme.typography.labelSmall)
                is CloudUiState.Loading -> {}
            }

            HorizontalDivider()
            Text(
                if (strings.isArabic) "النسخ السحابية المتاحة للاستعادة على أي جهاز:" else "Cloud Snapshots Available for Multi-Device Restore:",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )

            when (val bState = backupsState) {
                is CloudUiState.Loading -> CircularProgressIndicator()
                is CloudUiState.Error -> Text(bState.message, color = semantic.danger, style = MaterialTheme.typography.bodySmall)
                is CloudUiState.Success -> {
                    if (bState.data.isEmpty()) {
                        Text(
                            if (strings.isArabic) "لا توجد نسخ سحابية مرفوعة بعد. اضغط مزامنة الآن." else "No cloud snapshots yet. Tap Sync Now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        bState.data.take(6).forEach { snap ->
                            CloudBackupRow(snap = snap, isArabic = strings.isArabic) {
                                onRequestRestore(snap.id)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudBackupRow(
    snap: CloudBackupSnapshot,
    isArabic: Boolean,
    onRestore: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("${snap.id} • ${snap.deviceName}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            Text(
                "${snap.customerCount} cust • ${snap.transactionCount} tx • ${Formatters.formatDateTime(snap.exportedAtMillis, isArabic)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onRestore) {
            Text(if (isArabic) "استعادة" else "Restore")
        }
    }
}
