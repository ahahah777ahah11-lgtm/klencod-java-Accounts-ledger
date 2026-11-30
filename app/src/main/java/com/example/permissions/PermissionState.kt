package com.example.permissions

import android.os.Build

enum class AppPermissionId {
    INTERNET,
    ACCESS_NETWORK_STATE,
    POST_NOTIFICATIONS,
    READ_CONTACTS,
    CAMERA,
    USE_BIOMETRIC,
    VIBRATE,
    RECEIVE_BOOT_COMPLETED,
    ZERO_PERMISSION_SAF
}

enum class PermissionCategory {
    NETWORK_SYNC,
    NOTIFICATIONS,
    CONTACTS,
    CAMERA_OCR,
    SECURITY_BIOMETRIC,
    BACKGROUND_SCHEDULE,
    FILE_ACCESS_SAF
}

enum class PermissionRequirement {
    REQUIRED,
    CONDITIONAL,
    OPTIONAL,
    ZERO_PERMISSION
}

enum class PermissionGrantStatus {
    GRANTED,
    DENIED,
    PERMANENTLY_DENIED,
    UNAVAILABLE_HARDWARE,
    NOT_REQUIRED_ON_OS_VERSION
}

data class PermissionDescriptor(
    val id: AppPermissionId,
    val manifestPermission: String?,
    val category: PermissionCategory,
    val requirement: PermissionRequirement,
    val minSdkForPermission: Int,
    val isRuntimePermission: Boolean,
    val isSensitive: Boolean,
    val titleAr: String,
    val titleEn: String,
    val descriptionAr: String,
    val descriptionEn: String,
    val purposeAr: String,
    val purposeEn: String,
    val fallbackAr: String,
    val fallbackEn: String,
    val affectedFeaturesAr: List<String>,
    val affectedFeaturesEn: List<String>
)

data class PermissionItemState(
    val descriptor: PermissionDescriptor,
    val status: PermissionGrantStatus,
    val isHardwareSupported: Boolean,
    val canRequestInApp: Boolean,
    val shouldShowRationale: Boolean
) {
    val isGrantedOrAutoAllowed: Boolean
        get() = status == PermissionGrantStatus.GRANTED ||
            status == PermissionGrantStatus.NOT_REQUIRED_ON_OS_VERSION
}

data class BatteryOptimizationStatus(
    val isIgnoringBatteryOptimizations: Boolean = true,
    val isSupported: Boolean = false
)

data class NetworkStatusSummary(
    val isConnected: Boolean = false,
    val isMetered: Boolean = false,
    val transportLabelEn: String = "Offline",
    val transportLabelAr: String = "غير متصل"
)

data class PermissionUiState(
    val items: List<PermissionItemState> = emptyList(),
    val notificationsEnabledInSystem: Boolean = true,
    val batteryOptimization: BatteryOptimizationStatus = BatteryOptimizationStatus(),
    val networkStatus: NetworkStatusSummary = NetworkStatusSummary(),
    val androidSdkVersion: Int = Build.VERSION.SDK_INT,
    val lastRefreshedMillis: Long = System.currentTimeMillis()
) {
    val totalCount: Int
        get() = items.size

    val grantedCount: Int
        get() = items.count { it.isGrantedOrAutoAllowed }

    val deniedCount: Int
        get() = items.count {
            it.status == PermissionGrantStatus.DENIED ||
                it.status == PermissionGrantStatus.PERMANENTLY_DENIED
        }

    val permanentlyDeniedCount: Int
        get() = items.count { it.status == PermissionGrantStatus.PERMANENTLY_DENIED }

    fun stateFor(id: AppPermissionId): PermissionItemState? = items.firstOrNull { it.descriptor.id == id }

    fun isGranted(id: AppPermissionId): Boolean = stateFor(id)?.isGrantedOrAutoAllowed == true
}
