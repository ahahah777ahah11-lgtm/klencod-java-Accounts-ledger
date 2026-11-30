package com.example.permissions

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.SmartLedgerApplication
import kotlinx.coroutines.flow.StateFlow

class PermissionViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SmartLedgerApplication
    val permissionManager: PermissionManager = app.permissionManager
    val uiState: StateFlow<PermissionUiState> = permissionManager.uiState

    fun refresh(activity: Activity? = null) {
        permissionManager.refreshAll(activity)
    }

    fun markRequested(permission: String) {
        permissionManager.markPermissionRequested(permission)
    }

    fun onPermissionResult(
        permission: String,
        granted: Boolean,
        activity: Activity? = null
    ): PermissionItemState? {
        return permissionManager.onPermissionResult(permission, granted, activity)
    }

    fun openAppSettings(): Boolean = AndroidSettingsManager.openAppSettings(app)

    fun openNotificationSettings(): Boolean = AndroidSettingsManager.openNotificationSettings(app)

    fun openBatteryOptimizationSettings(): Boolean =
        AndroidSettingsManager.openBatteryOptimizationSettings(app)
}
