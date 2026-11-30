package com.example.permissions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri

object AndroidSettingsManager {

    fun openAppSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openNotificationSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notifIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(notifIntent) }.isSuccess) {
                return true
            }
        }
        return openAppSettings(context)
    }

    /**
     * Navigates to the read-only Battery Optimization settings list without requesting the
     * Play-restricted REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission.
     */
    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            return true
        }
        return openAppSettings(context)
    }

    fun hasCameraHardware(context: Context): Boolean {
        val pm = context.packageManager
        return pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) ||
            pm.hasSystemFeature(PackageManager.FEATURE_CAMERA) ||
            pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
    }

    fun hasTelephonyHardware(context: Context): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    }

    fun isNotificationServiceEnabled(context: Context): Boolean {
        return runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    fun getBatteryOptimizationStatus(context: Context): BatteryOptimizationStatus {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoring = runCatching {
            pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        }.getOrDefault(true)
        return BatteryOptimizationStatus(
            isIgnoringBatteryOptimizations = ignoring,
            isSupported = true
        )
    }

    fun getNetworkStatus(context: Context): NetworkStatusSummary {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkStatusSummary()
            val network = cm.activeNetwork ?: return NetworkStatusSummary()
            val caps = cm.getNetworkCapabilities(network) ?: return NetworkStatusSummary()
            val connected = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (!connected) return NetworkStatusSummary()
            val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val isCellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            val isEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            val isMetered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            val (en, ar) = when {
                isWifi -> "Wi-Fi Connected" to "متصل عبر Wi-Fi"
                isEthernet -> "Ethernet Connected" to "متصل عبر الشبكة السلكية"
                isCellular -> "Mobile Data Connected" to "متصل عبر بيانات الجوال"
                else -> "Network Connected" to "متصل بالشبكة"
            }
            NetworkStatusSummary(
                isConnected = true,
                isMetered = isMetered,
                transportLabelEn = en,
                transportLabelAr = ar
            )
        }.getOrDefault(NetworkStatusSummary())
    }
}
