package com.example

import android.Manifest
import com.example.models.SmsMethod
import com.example.permissions.AppPermissionId
import com.example.permissions.PermissionGrantStatus
import com.example.permissions.PermissionItemState
import com.example.permissions.PermissionPolicyRegistry
import com.example.permissions.PermissionRequirement
import com.example.permissions.PermissionUiState
import com.example.utils.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PermissionsAndPolicyUnitTest {

    @Test
    fun `centralized permission registry covers all categories with bilingual descriptions and fallbacks`() {
        val ids = PermissionPolicyRegistry.descriptors.map { it.id }.toSet()
        assertEquals(AppPermissionId.entries.toSet(), ids)

        PermissionPolicyRegistry.descriptors.forEach { d ->
            assertTrue("Missing AR title for ${d.id}", d.titleAr.isNotBlank())
            assertTrue("Missing EN title for ${d.id}", d.titleEn.isNotBlank())
            assertTrue("Missing AR desc for ${d.id}", d.descriptionAr.isNotBlank())
            assertTrue("Missing EN desc for ${d.id}", d.descriptionEn.isNotBlank())
            assertTrue("Missing AR purpose for ${d.id}", d.purposeAr.isNotBlank())
            assertTrue("Missing EN purpose for ${d.id}", d.purposeEn.isNotBlank())
            assertTrue("Missing AR fallback for ${d.id}", d.fallbackAr.isNotBlank())
            assertTrue("Missing EN fallback for ${d.id}", d.fallbackEn.isNotBlank())
            assertTrue("Missing affected features AR for ${d.id}", d.affectedFeaturesAr.isNotEmpty())
            assertTrue("Missing affected features EN for ${d.id}", d.affectedFeaturesEn.isNotEmpty())
        }
    }

    @Test
    fun `prohibited permissions are never registered in PermissionPolicyRegistry or AndroidManifest`() {
        val registeredPerms = PermissionPolicyRegistry.descriptors.mapNotNull { it.manifestPermission }.toSet()
        PermissionPolicyRegistry.PROHIBITED_PERMISSIONS.forEach { prohibited ->
            assertFalse("Registry must never include $prohibited", registeredPerms.contains(prohibited))
        }

        val manifestCandidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        )
        val manifestFile = manifestCandidates.firstOrNull { it.exists() }
        assertNotNull("Expected AndroidManifest.xml on disk", manifestFile)
        val xml = manifestFile!!.readText()

        PermissionPolicyRegistry.PROHIBITED_PERMISSIONS.forEach { prohibited ->
            assertFalse("AndroidManifest.xml must NOT declare $prohibited", xml.contains(prohibited))
        }

        assertTrue(xml.contains("android.permission.INTERNET"))
        assertTrue(xml.contains("android.permission.ACCESS_NETWORK_STATE"))
        assertTrue(xml.contains("android.permission.CAMERA"))
        assertTrue(xml.contains("android.permission.READ_CONTACTS"))
        assertTrue(xml.contains("android.permission.POST_NOTIFICATIONS"))
        assertTrue(xml.contains("android.permission.USE_BIOMETRIC"))
        assertTrue(xml.contains("android.permission.VIBRATE"))
        assertTrue(xml.contains("android.permission.RECEIVE_BOOT_COMPLETED"))
        assertTrue(xml.contains("android.hardware.camera"))
        assertTrue(xml.contains("com.whatsapp"))
        assertTrue(xml.contains("BootCompletedReceiver"))
    }

    @Test
    fun `OS version compatibility evaluates correctly across Android API 24 to 36`() {
        val notifDesc = PermissionPolicyRegistry.descriptorFor(AppPermissionId.POST_NOTIFICATIONS)
        val bioDesc = PermissionPolicyRegistry.descriptorFor(AppPermissionId.USE_BIOMETRIC)
        val safDesc = PermissionPolicyRegistry.descriptorFor(AppPermissionId.ZERO_PERMISSION_SAF)

        // Android 7 (24), 8 (26), 11 (30), 12 (31) -> POST_NOTIFICATIONS is not required by OS
        listOf(24, 26, 28, 29, 30, 31, 32).forEach { sdk ->
            val st = PermissionPolicyRegistry.evaluateStatus(
                descriptor = notifDesc,
                sdkInt = sdk,
                isGrantedInSystem = false,
                hasHardware = true,
                wasRequestedBefore = false,
                shouldShowRationale = false
            )
            assertEquals("SDK $sdk should not require POST_NOTIFICATIONS", PermissionGrantStatus.NOT_REQUIRED_ON_OS_VERSION, st)
        }

        // Android 13 (33), 14 (34), 15 (35), 16 (36) -> POST_NOTIFICATIONS is runtime permission
        listOf(33, 34, 35, 36).forEach { sdk ->
            val denied = PermissionPolicyRegistry.evaluateStatus(
                descriptor = notifDesc,
                sdkInt = sdk,
                isGrantedInSystem = false,
                hasHardware = true,
                wasRequestedBefore = false,
                shouldShowRationale = false
            )
            assertEquals(PermissionGrantStatus.DENIED, denied)
            assertTrue(PermissionPolicyRegistry.canRequestViaSystemDialog(notifDesc, denied, sdk))

            val granted = PermissionPolicyRegistry.evaluateStatus(
                descriptor = notifDesc,
                sdkInt = sdk,
                isGrantedInSystem = true,
                hasHardware = true,
                wasRequestedBefore = true,
                shouldShowRationale = false
            )
            assertEquals(PermissionGrantStatus.GRANTED, granted)
        }

        // USE_BIOMETRIC on API 24..27 vs 28..36
        assertEquals(
            PermissionGrantStatus.NOT_REQUIRED_ON_OS_VERSION,
            PermissionPolicyRegistry.evaluateStatus(bioDesc, 26, isGrantedInSystem = false, hasHardware = true, wasRequestedBefore = false, shouldShowRationale = false)
        )
        assertEquals(
            PermissionGrantStatus.GRANTED,
            PermissionPolicyRegistry.evaluateStatus(bioDesc, 28, isGrantedInSystem = true, hasHardware = true, wasRequestedBefore = false, shouldShowRationale = false)
        )

        // SAF is always zero-permission GRANTED across all versions
        assertEquals(PermissionRequirement.ZERO_PERMISSION, safDesc.requirement)
        assertEquals(
            PermissionGrantStatus.GRANTED,
            PermissionPolicyRegistry.evaluateStatus(safDesc, 24, isGrantedInSystem = false, hasHardware = true, wasRequestedBefore = false, shouldShowRationale = false)
        )
        assertEquals(
            PermissionGrantStatus.GRANTED,
            PermissionPolicyRegistry.evaluateStatus(safDesc, 36, isGrantedInSystem = false, hasHardware = true, wasRequestedBefore = false, shouldShowRationale = false)
        )
    }

    @Test
    fun `camera hardware missing and permanent denial transitions are accurate`() {
        val camDesc = PermissionPolicyRegistry.descriptorFor(AppPermissionId.CAMERA)

        // Missing camera hardware overrides grant state cleanly
        val noHw = PermissionPolicyRegistry.evaluateStatus(
            descriptor = camDesc,
            sdkInt = 34,
            isGrantedInSystem = false,
            hasHardware = false,
            wasRequestedBefore = false,
            shouldShowRationale = false
        )
        assertEquals(PermissionGrantStatus.UNAVAILABLE_HARDWARE, noHw)
        assertFalse(PermissionPolicyRegistry.canRequestViaSystemDialog(camDesc, noHw, 34))

        // First denial with rationale -> can still prompt in app
        val firstDenial = PermissionPolicyRegistry.evaluateStatus(
            descriptor = camDesc,
            sdkInt = 34,
            isGrantedInSystem = false,
            hasHardware = true,
            wasRequestedBefore = true,
            shouldShowRationale = true
        )
        assertEquals(PermissionGrantStatus.DENIED, firstDenial)
        assertTrue(PermissionPolicyRegistry.canRequestViaSystemDialog(camDesc, firstDenial, 34))

        // Repeated denial without rationale -> permanently denied -> guide user to Android Settings
        val permanent = PermissionPolicyRegistry.evaluateStatus(
            descriptor = camDesc,
            sdkInt = 34,
            isGrantedInSystem = false,
            hasHardware = true,
            wasRequestedBefore = true,
            shouldShowRationale = false
        )
        assertEquals(PermissionGrantStatus.PERMANENTLY_DENIED, permanent)
        assertFalse(PermissionPolicyRegistry.canRequestViaSystemDialog(camDesc, permanent, 34))

        // Granted later via Android Settings -> updates cleanly
        val grantedFromSettings = PermissionPolicyRegistry.evaluateStatus(
            descriptor = camDesc,
            sdkInt = 34,
            isGrantedInSystem = true,
            hasHardware = true,
            wasRequestedBefore = true,
            shouldShowRationale = false
        )
        assertEquals(PermissionGrantStatus.GRANTED, grantedFromSettings)
    }

    @Test
    fun `permission UI state summary counts and SMS WhatsApp phone validation work accurately`() {
        val cam = PermissionItemState(
            descriptor = PermissionPolicyRegistry.descriptorFor(AppPermissionId.CAMERA),
            status = PermissionGrantStatus.PERMANENTLY_DENIED,
            isHardwareSupported = true,
            canRequestInApp = false,
            shouldShowRationale = false
        )
        val contacts = PermissionItemState(
            descriptor = PermissionPolicyRegistry.descriptorFor(AppPermissionId.READ_CONTACTS),
            status = PermissionGrantStatus.GRANTED,
            isHardwareSupported = true,
            canRequestInApp = false,
            shouldShowRationale = false
        )
        val notif = PermissionItemState(
            descriptor = PermissionPolicyRegistry.descriptorFor(AppPermissionId.POST_NOTIFICATIONS),
            status = PermissionGrantStatus.NOT_REQUIRED_ON_OS_VERSION,
            isHardwareSupported = true,
            canRequestInApp = false,
            shouldShowRationale = false
        )
        val uiState = PermissionUiState(items = listOf(cam, contacts, notif), androidSdkVersion = 30)
        assertEquals(3, uiState.totalCount)
        assertEquals(2, uiState.grantedCount)
        assertEquals(1, uiState.deniedCount)
        assertEquals(1, uiState.permanentlyDeniedCount)
        assertTrue(uiState.isGranted(AppPermissionId.READ_CONTACTS))
        assertTrue(uiState.isGranted(AppPermissionId.POST_NOTIFICATIONS))
        assertFalse(uiState.isGranted(AppPermissionId.CAMERA))

        // SmsMethod preserves INTENT_APP, WHATSAPP, and backwards-compatible DIRECT_SMS
        assertTrue(SmsMethod.entries.contains(SmsMethod.INTENT_APP))
        assertTrue(SmsMethod.entries.contains(SmsMethod.WHATSAPP))
        assertTrue(SmsMethod.entries.contains(SmsMethod.DIRECT_SMS))

        // Phone formatting for SMS & WhatsApp intents
        val normalized = Formatters.normalizePhone("+966 50 123-4567")
        assertTrue(Formatters.isValidPhone(normalized))
        assertFalse(Formatters.isValidPhone("123"))
        assertFalse(Formatters.isValidPhone(""))

        assertEquals(cam.descriptor, PermissionPolicyRegistry.descriptorForManifest(Manifest.permission.CAMERA))
    }
}
