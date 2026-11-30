package com.example.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.security.BiometricAuthHelper
import com.example.security.BiometricCapabilityStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object PermissionPolicyRegistry {
    const val PERMISSION_POST_NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
    const val PERMISSION_USE_BIOMETRIC = "android.permission.USE_BIOMETRIC"

    val PROHIBITED_PERMISSIONS: Set<String> = setOf(
        "android.permission.SEND_SMS",
        "android.permission.READ_SMS",
        "android.permission.RECEIVE_SMS",
        "android.permission.RECEIVE_MMS",
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_AUDIO",
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
        "android.permission.MANAGE_EXTERNAL_STORAGE",
        "android.permission.READ_EXTERNAL_STORAGE",
        "android.permission.WRITE_EXTERNAL_STORAGE",
        "android.permission.SCHEDULE_EXACT_ALARM",
        "android.permission.USE_EXACT_ALARM",
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.WRITE_CONTACTS"
    )

    val descriptors: List<PermissionDescriptor> = listOf(
        PermissionDescriptor(
            id = AppPermissionId.INTERNET,
            manifestPermission = Manifest.permission.INTERNET,
            category = PermissionCategory.NETWORK_SYNC,
            requirement = PermissionRequirement.REQUIRED,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = false,
            isSensitive = false,
            titleAr = "الاتصال بالإنترنت (INTERNET)",
            titleEn = "Internet Access (INTERNET)",
            descriptionAr = "مطلوب فقط لمزامنة Firebase و Google Drive الاختيارية؛ جميع الوظائف المحاسبية تعمل محلياً بدون إنترنت.",
            descriptionEn = "Used solely for optional Firebase Cloud Sync and Google Drive backups; all core accounting works 100% offline.",
            purposeAr = "المزامنة السحابية والنسخ الاحتياطي الاختياري",
            purposeEn = "Optional Cloud Sync & Google Drive Backup",
            fallbackAr = "يعمل الدفتر المحلي (Room SQLite) والتصدير والاستيراد بالكامل دون الحاجة لاتصال.",
            fallbackEn = "Local Room SQLite accounting, PDF reports, and SAF backup/restore continue working fully offline.",
            affectedFeaturesAr = listOf("مزامنة Firebase", "النسخ إلى Google Drive"),
            affectedFeaturesEn = listOf("Firebase Cloud Sync", "Google Drive Backup")
        ),
        PermissionDescriptor(
            id = AppPermissionId.ACCESS_NETWORK_STATE,
            manifestPermission = Manifest.permission.ACCESS_NETWORK_STATE,
            category = PermissionCategory.NETWORK_SYNC,
            requirement = PermissionRequirement.REQUIRED,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = false,
            isSensitive = false,
            titleAr = "فحص حالة الشبكة (ACCESS_NETWORK_STATE)",
            titleEn = "Network State Check (ACCESS_NETWORK_STATE)",
            descriptionAr = "يتحقق من توفر Wi-Fi أو الشبكة قبل بدء المزامنة التلقائية لتوفير البيانات ومنع فشل الرفع.",
            descriptionEn = "Checks Wi-Fi / internet connectivity before optional background backup syncs.",
            purposeAr = "حماية استهلاك البيانات في النسخ الاحتياطي التلقائي",
            purposeEn = "Wi-Fi-only backup guard & connectivity detection",
            fallbackAr = "يمكن تشغيل النسخ اليدوي المحلي في أي وقت.",
            fallbackEn = "Manual local backups always run without network checks.",
            affectedFeaturesAr = listOf("جدولة النسخ الاحتياطي عبر Wi-Fi"),
            affectedFeaturesEn = listOf("Wi-Fi-only Scheduled Cloud Backup")
        ),
        PermissionDescriptor(
            id = AppPermissionId.POST_NOTIFICATIONS,
            manifestPermission = PERMISSION_POST_NOTIFICATIONS,
            category = PermissionCategory.NOTIFICATIONS,
            requirement = PermissionRequirement.OPTIONAL,
            minSdkForPermission = Build.VERSION_CODES.TIRAMISU,
            isRuntimePermission = true,
            isSensitive = true,
            titleAr = "الإشعارات والتنبيهات (POST_NOTIFICATIONS)",
            titleEn = "Notifications (POST_NOTIFICATIONS)",
            descriptionAr = "صلاحية تشغيل في Android 13+ لعرض تنبيهات مواعيد الاستحقاق والديون المتأخرة واكتمال النسخ الاحتياطي.",
            descriptionEn = "Runtime permission on Android 13+ for due-date reminders, overdue debt alerts, and backup updates.",
            purposeAr = "تنبيهات الديون المستحقة والفواتير الدورية والنسخ الاحتياطي",
            purposeEn = "Due-date, Overdue, Recurring Invoice & Backup Alerts",
            fallbackAr = "عند الرفض: تُسجل جميع التنبيهات داخل مركز الإشعارات الداخلي بدون أي تعطيل للحسابات.",
            fallbackEn = "Fallback when denied: all alerts stay accessible in the in-app Notification Center; accounting stays unaffected.",
            affectedFeaturesAr = listOf("إشعارات النظام المنبثقة", "تنبيهات الاستحقاق"),
            affectedFeaturesEn = listOf("System Tray Notifications", "Overdue Alert Banners")
        ),
        PermissionDescriptor(
            id = AppPermissionId.READ_CONTACTS,
            manifestPermission = Manifest.permission.READ_CONTACTS,
            category = PermissionCategory.CONTACTS,
            requirement = PermissionRequirement.OPTIONAL,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = true,
            isSensitive = true,
            titleAr = "جهات الاتصال (READ_CONTACTS)",
            titleEn = "Contacts Access (READ_CONTACTS)",
            descriptionAr = "تُطلب فقط عند الضغط على أيقونة اختيار جهة اتصال لاستيراد اسم العميل ورقم هاتفه.",
            descriptionEn = "Requested only when tapping the Contact Picker button to prefill a customer's name and phone number.",
            purposeAr = "تعبئة اسم ورقم العميل بسرعة من دفتر الهاتف",
            purposeEn = "Quick customer import from phone contacts",
            fallbackAr = "عند الرفض: يمكن إدخال الاسم والهاتف يدوياً أو استيراد العملاء من Excel/CSV/SQLite بحرية كاملة.",
            fallbackEn = "Fallback when denied: manual customer entry and Excel/CSV/SQLite import remain fully available.",
            affectedFeaturesAr = listOf("زر استيراد جهة اتصال في شاشة العميل"),
            affectedFeaturesEn = listOf("Contact Picker icon in Customer Form")
        ),
        PermissionDescriptor(
            id = AppPermissionId.CAMERA,
            manifestPermission = Manifest.permission.CAMERA,
            category = PermissionCategory.CAMERA_OCR,
            requirement = PermissionRequirement.OPTIONAL,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = true,
            isSensitive = true,
            titleAr = "الكاميرا لمسح الفواتير (CAMERA)",
            titleEn = "Camera for Receipt OCR (CAMERA)",
            descriptionAr = "تُستخدم فقط عند اختيار التقاط صورة فاتورة أو إيصال بالماسح الضوئي OCR المحلي.",
            descriptionEn = "Used strictly when capturing a paper invoice or receipt with the offline ML Kit OCR scanner.",
            purposeAr = "تصوير الفواتير الورقية واستخراج بنودها بـ ML Kit",
            purposeEn = "Capture paper invoices & receipts for offline ML Kit OCR",
            fallbackAr = "عند الرفض أو عدم توفر كاميرا: استخدم منتقي الصور (Photo Picker) أو أنشئ الفاتورة يدوياً.",
            fallbackEn = "Fallback when denied or unavailable: select existing photos via Photo Picker or enter invoices manually.",
            affectedFeaturesAr = listOf("التقاط فاتورة بالكاميرا (OCR)", "تصوير إيصال داخل الفاتورة"),
            affectedFeaturesEn = listOf("OCR Camera Capture", "Invoice Receipt Camera Capture")
        ),
        PermissionDescriptor(
            id = AppPermissionId.USE_BIOMETRIC,
            manifestPermission = PERMISSION_USE_BIOMETRIC,
            category = PermissionCategory.SECURITY_BIOMETRIC,
            requirement = PermissionRequirement.CONDITIONAL,
            minSdkForPermission = Build.VERSION_CODES.P,
            isRuntimePermission = false,
            isSensitive = false,
            titleAr = "المصادقة الحيوية والبصمة (USE_BIOMETRIC)",
            titleEn = "Biometric Authentication (USE_BIOMETRIC)",
            descriptionAr = "تُفعل قفل البصمة أو الوجه عند تفعيل خيار الحماية في الإعدادات (Android 9+ مع بديل PIN).",
            descriptionEn = "Enables Fingerprint / Face Unlock protection for app lock, statements, and backup restores.",
            purposeAr = "حماية السجلات المالية بالبصمة مع بديل رمز PIN",
            purposeEn = "Biometric privacy lock with PIN fallback",
            fallbackAr = "عند عدم توفر البصمة: يمكنك الاعتماد على رمز PIN أو استخدام التطبيق مباشرة.",
            fallbackEn = "Fallback: use PIN lock or standard access without blocking accounting.",
            affectedFeaturesAr = listOf("قفل التطبيق بالبصمة", "تأكيد استعادة النسخة الاحتياطية"),
            affectedFeaturesEn = listOf("Biometric App Lock", "Sensitive Restore Confirmation")
        ),
        PermissionDescriptor(
            id = AppPermissionId.VIBRATE,
            manifestPermission = Manifest.permission.VIBRATE,
            category = PermissionCategory.NOTIFICATIONS,
            requirement = PermissionRequirement.OPTIONAL,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = false,
            isSensitive = false,
            titleAr = "اهتزاز التنبيهات (VIBRATE)",
            titleEn = "Notification Vibration (VIBRATE)",
            descriptionAr = "صلاحية عادية لتشغيل الاهتزاز مع تنبيهات الاستحقاق عند تفعيلها في مركز الإشعارات.",
            descriptionEn = "Normal permission for optional vibration feedback on payment and overdue notifications.",
            purposeAr = "اهتزاز تنبيهات الاستحقاق والنسخ الاحتياطي",
            purposeEn = "Haptic vibration on enabled ledger notifications",
            fallbackAr = "تصل الإشعارات صامتة أو مرئية عند تعطيل الاهتزاز.",
            fallbackEn = "Notifications still deliver visually without vibration.",
            affectedFeaturesAr = listOf("خيار اهتزاز الإشعارات"),
            affectedFeaturesEn = listOf("Notification Vibration Toggle")
        ),
        PermissionDescriptor(
            id = AppPermissionId.RECEIVE_BOOT_COMPLETED,
            manifestPermission = Manifest.permission.RECEIVE_BOOT_COMPLETED,
            category = PermissionCategory.BACKGROUND_SCHEDULE,
            requirement = PermissionRequirement.CONDITIONAL,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = false,
            isSensitive = false,
            titleAr = "استعادة الجدولة بعد إعادة التشغيل (RECEIVE_BOOT_COMPLETED)",
            titleEn = "Reschedule Reminders on Reboot (RECEIVE_BOOT_COMPLETED)",
            descriptionAr = "يعيد جدولة فحوصات WorkManager للتذكيرات والفواتير الدورية والنسخ اليومي بعد إعادة تشغيل الجهاز.",
            descriptionEn = "Re-enqueues WorkManager tasks for overdue reminders, recurring invoices, and daily backup after device restart.",
            purposeAr = "استمرار جدولة التذكيرات والنسخ اليومي بعد إعادة التشغيل",
            purposeEn = "Preserve WorkManager reminder & backup schedules across reboot",
            fallbackAr = "تُجدول المهام تلقائياً فور فتح التطبيق.",
            fallbackEn = "WorkManager tasks re-initialize automatically on next app launch.",
            affectedFeaturesAr = listOf("مستقبل إعادة التشغيل BootCompletedReceiver"),
            affectedFeaturesEn = listOf("BootCompletedReceiver Scheduler Recovery")
        ),
        PermissionDescriptor(
            id = AppPermissionId.ZERO_PERMISSION_SAF,
            manifestPermission = null,
            category = PermissionCategory.FILE_ACCESS_SAF,
            requirement = PermissionRequirement.ZERO_PERMISSION,
            minSdkForPermission = Build.VERSION_CODES.N,
            isRuntimePermission = false,
            isSensitive = false,
            titleAr = "الوصول الآمن للملفات والصور (SAF & Photo Picker)",
            titleEn = "Scoped File & Photo Access (SAF & Photo Picker)",
            descriptionAr = "يستخدم منتقي ملفات النظام الرسمي لاستيراد SQLite/CSV/Excel/JSON/PDF وحفظ النسخ الاحتياطية وتقارير PDF دون أي صلاحيات تخزين خطرة.",
            descriptionEn = "Uses Android Storage Access Framework & Photo Picker for SQLite, CSV, Excel, JSON, PDF, and image picking with zero storage permissions.",
            purposeAr = "استيراد وتصدير الملفات والصور بدون صلاحيات تخزين شاملة",
            purposeEn = "Play-compliant document import, backup, and PDF export",
            fallbackAr = "يعمل عبر نظام Android مباشرة من API 24 إلى API 36+.",
            fallbackEn = "Native system picker across Android 7 through Android 16+.",
            affectedFeaturesAr = listOf("استيراد Excel/CSV/SQLite/JSON/PDF", "تصدير PDF والنسخ الاحتياطي"),
            affectedFeaturesEn = listOf("Excel/CSV/SQLite/JSON/PDF Import", "PDF & Backup Export")
        )
    )

    fun descriptorFor(id: AppPermissionId): PermissionDescriptor =
        descriptors.first { it.id == id }

    fun descriptorForManifest(manifestPermission: String): PermissionDescriptor? =
        descriptors.firstOrNull { it.manifestPermission == manifestPermission }

    fun evaluateStatus(
        descriptor: PermissionDescriptor,
        sdkInt: Int,
        isGrantedInSystem: Boolean,
        hasHardware: Boolean,
        wasRequestedBefore: Boolean,
        shouldShowRationale: Boolean
    ): PermissionGrantStatus {
        if (descriptor.requirement == PermissionRequirement.ZERO_PERMISSION) {
            return PermissionGrantStatus.GRANTED
        }
        if (!hasHardware) {
            return PermissionGrantStatus.UNAVAILABLE_HARDWARE
        }
        if (sdkInt < descriptor.minSdkForPermission) {
            return PermissionGrantStatus.NOT_REQUIRED_ON_OS_VERSION
        }
        if (!descriptor.isRuntimePermission) {
            return if (isGrantedInSystem) PermissionGrantStatus.GRANTED else PermissionGrantStatus.DENIED
        }
        if (isGrantedInSystem) {
            return PermissionGrantStatus.GRANTED
        }
        return when {
            shouldShowRationale -> PermissionGrantStatus.DENIED
            wasRequestedBefore -> PermissionGrantStatus.PERMANENTLY_DENIED
            else -> PermissionGrantStatus.DENIED
        }
    }

    fun canRequestViaSystemDialog(
        descriptor: PermissionDescriptor,
        status: PermissionGrantStatus,
        sdkInt: Int
    ): Boolean {
        return descriptor.isRuntimePermission &&
            descriptor.manifestPermission != null &&
            sdkInt >= descriptor.minSdkForPermission &&
            status == PermissionGrantStatus.DENIED
    }
}

class PermissionManager(
    private val context: Context
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(evaluateUiState(activity = null))
    val uiState: StateFlow<PermissionUiState> = _uiState.asStateFlow()

    fun refreshAll(activity: Activity? = null): PermissionUiState {
        val updated = evaluateUiState(activity)
        _uiState.value = updated
        return updated
    }

    fun markPermissionRequested(permission: String) {
        prefs.edit().putBoolean(requestKey(permission), true).apply()
        refreshAll(null)
    }

    fun markPermissionRequested(id: AppPermissionId) {
        val manifestPerm = PermissionPolicyRegistry.descriptorFor(id).manifestPermission ?: return
        markPermissionRequested(manifestPerm)
    }

    fun onPermissionResult(
        permission: String,
        granted: Boolean,
        activity: Activity? = null
    ): PermissionItemState? {
        prefs.edit().putBoolean(requestKey(permission), true).apply()
        val state = refreshAll(activity)
        val descriptor = PermissionPolicyRegistry.descriptorForManifest(permission) ?: return null
        return state.stateFor(descriptor.id)
    }

    fun onMultiplePermissionResults(
        results: Map<String, Boolean>,
        activity: Activity? = null
    ): PermissionUiState {
        if (results.isNotEmpty()) {
            val editor = prefs.edit()
            results.keys.forEach { perm ->
                editor.putBoolean(requestKey(perm), true)
            }
            editor.apply()
        }
        return refreshAll(activity)
    }

    fun evaluatePermission(
        id: AppPermissionId,
        activity: Activity? = null
    ): PermissionItemState {
        val descriptor = PermissionPolicyRegistry.descriptorFor(id)
        val sdkInt = Build.VERSION.SDK_INT
        val hasHardware = isHardwareAvailable(descriptor.id)
        val manifestPerm = descriptor.manifestPermission
        val isGranted = if (manifestPerm == null) {
            true
        } else {
            ContextCompat.checkSelfPermission(context, manifestPerm) == PackageManager.PERMISSION_GRANTED
        }
        val wasRequested = manifestPerm != null && prefs.getBoolean(requestKey(manifestPerm), false)
        val rationale = if (manifestPerm != null && activity != null && descriptor.isRuntimePermission) {
            runCatching {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, manifestPerm)
            }.getOrDefault(false)
        } else {
            false
        }
        val status = PermissionPolicyRegistry.evaluateStatus(
            descriptor = descriptor,
            sdkInt = sdkInt,
            isGrantedInSystem = isGranted,
            hasHardware = hasHardware,
            wasRequestedBefore = wasRequested,
            shouldShowRationale = rationale
        )
        return PermissionItemState(
            descriptor = descriptor,
            status = status,
            isHardwareSupported = hasHardware,
            canRequestInApp = PermissionPolicyRegistry.canRequestViaSystemDialog(descriptor, status, sdkInt),
            shouldShowRationale = rationale
        )
    }

    fun hasCameraHardware(): Boolean = AndroidSettingsManager.hasCameraHardware(context)

    fun hasCameraPermission(): Boolean {
        val state = evaluatePermission(AppPermissionId.CAMERA)
        return state.isHardwareSupported && state.isGrantedOrAutoAllowed
    }

    fun hasContactsPermission(): Boolean =
        evaluatePermission(AppPermissionId.READ_CONTACTS).isGrantedOrAutoAllowed

    fun hasNotificationPermission(): Boolean =
        evaluatePermission(AppPermissionId.POST_NOTIFICATIONS).isGrantedOrAutoAllowed &&
            AndroidSettingsManager.isNotificationServiceEnabled(context)

    fun isNetworkAvailable(): Boolean =
        AndroidSettingsManager.getNetworkStatus(context).isConnected

    private fun evaluateUiState(activity: Activity?): PermissionUiState {
        val items = PermissionPolicyRegistry.descriptors.map { desc ->
            evaluatePermission(desc.id, activity)
        }
        return PermissionUiState(
            items = items,
            notificationsEnabledInSystem = AndroidSettingsManager.isNotificationServiceEnabled(context),
            batteryOptimization = AndroidSettingsManager.getBatteryOptimizationStatus(context),
            networkStatus = AndroidSettingsManager.getNetworkStatus(context),
            androidSdkVersion = Build.VERSION.SDK_INT,
            lastRefreshedMillis = System.currentTimeMillis()
        )
    }

    private fun isHardwareAvailable(id: AppPermissionId): Boolean {
        return when (id) {
            AppPermissionId.CAMERA -> AndroidSettingsManager.hasCameraHardware(context)
            AppPermissionId.USE_BIOMETRIC -> {
                val bio = runCatching { BiometricAuthHelper.checkBiometricStatus(context) }
                    .getOrDefault(BiometricCapabilityStatus.UNSUPPORTED)
                bio != BiometricCapabilityStatus.NO_HARDWARE &&
                    bio != BiometricCapabilityStatus.UNSUPPORTED
            }
            else -> true
        }
    }

    private fun requestKey(permission: String): String = "requested_$permission"

    companion object {
        private const val PREFS_NAME = "smart_ledger_permissions_state"
    }
}
