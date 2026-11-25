package com.example.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricCapabilityStatus {
    AVAILABLE,
    NONE_ENROLLED,
    NO_HARDWARE,
    HW_UNAVAILABLE,
    SECURITY_UPDATE_REQUIRED,
    UNSUPPORTED
}

object BiometricAuthHelper {

    fun checkBiometricStatus(
        context: Context,
        allowDeviceCredential: Boolean = true
    ): BiometricCapabilityStatus {
        val manager = BiometricManager.from(context)
        val authenticators = if (allowDeviceCredential && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_STRONG or BIOMETRIC_WEAK
        }
        return when (manager.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapabilityStatus.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapabilityStatus.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> BiometricCapabilityStatus.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricCapabilityStatus.HW_UNAVAILABLE
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> BiometricCapabilityStatus.SECURITY_UPDATE_REQUIRED
            else -> BiometricCapabilityStatus.UNSUPPORTED
        }
    }

    fun statusLabel(status: BiometricCapabilityStatus, isArabic: Boolean): String = when (status) {
        BiometricCapabilityStatus.AVAILABLE ->
            if (isArabic) "البصمة / التعرف على الوجه جاهزة" else "Fingerprint / Face Recognition Ready"
        BiometricCapabilityStatus.NONE_ENROLLED ->
            if (isArabic) "لا توجد بصمة مسجلة في إعدادات الجهاز" else "No Biometrics Enrolled on Device"
        BiometricCapabilityStatus.NO_HARDWARE ->
            if (isArabic) "الجهاز لا يحتوي على مستشعر بصمة" else "No Biometric Hardware Detected"
        BiometricCapabilityStatus.HW_UNAVAILABLE ->
            if (isArabic) "مستشعر البصمة غير متاح حالياً" else "Biometric Hardware Temporarily Unavailable"
        BiometricCapabilityStatus.SECURITY_UPDATE_REQUIRED ->
            if (isArabic) "يتطلب تحديث أمان للنظام" else "System Security Update Required"
        BiometricCapabilityStatus.UNSUPPORTED ->
            if (isArabic) "المصادقة الحيوية غير مدعومة" else "Biometric Authentication Unsupported"
    }

    fun showBiometricPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String?,
        allowDeviceCredentialFallback: Boolean,
        onSuccess: () -> Unit,
        onError: (Int, String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                onError(errorCode, errString.toString())
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                // System keeps prompt open for retries until max attempts reached
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setConfirmationRequired(false)

        // BiometricPrompt rule: DEVICE_CREDENTIAL cannot be combined with setNegativeButtonText,
        // and BIOMETRIC_STRONG/WEAK | DEVICE_CREDENTIAL requires Android 11+ (API 30).
        if (allowDeviceCredentialFallback && negativeButtonText == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BIOMETRIC_STRONG or BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        } else {
            builder.setAllowedAuthenticators(BIOMETRIC_STRONG or BIOMETRIC_WEAK)
            builder.setNegativeButtonText(negativeButtonText ?: "Cancel")
        }

        runCatching {
            prompt.authenticate(builder.build())
        }.onFailure { err ->
            onError(-1, err.localizedMessage ?: "Biometric authentication failed")
        }
    }
}
