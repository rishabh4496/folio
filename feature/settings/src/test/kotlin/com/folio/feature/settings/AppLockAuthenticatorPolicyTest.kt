package com.folio.feature.settings

import androidx.biometric.BiometricManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockAuthenticatorPolicyTest {
    @Test
    fun onlyDisablingFamilyModeRequiresAuthentication() {
        assertTrue(FamilyModeAuthorizationPolicy.requiresAuthentication(currentEnabled = true, requestedEnabled = false))
        assertFalse(FamilyModeAuthorizationPolicy.requiresAuthentication(currentEnabled = false, requestedEnabled = true))
        assertFalse(FamilyModeAuthorizationPolicy.requiresAuthentication(currentEnabled = true, requestedEnabled = true))
    }

    @Test
    fun modernApiUsesCombinedAuthenticatorAvailability() {
        assertTrue(
            AppLockAuthenticatorPolicy.isAvailable(
                apiLevel = 30,
                combinedAuthenticatorStatus = BiometricManager.BIOMETRIC_SUCCESS,
                deviceCredentialSecure = false,
            ),
        )
        assertFalse(
            AppLockAuthenticatorPolicy.isAvailable(
                apiLevel = 30,
                combinedAuthenticatorStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
                deviceCredentialSecure = true,
            ),
        )
    }

    @Test
    fun legacyApiRequiresDeviceCredentialForSecureFallback() {
        assertFalse(
            AppLockAuthenticatorPolicy.isAvailable(
                apiLevel = 29,
                combinedAuthenticatorStatus = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
                deviceCredentialSecure = false,
            ),
        )
        assertTrue(
            AppLockAuthenticatorPolicy.isAvailable(
                apiLevel = 26,
                combinedAuthenticatorStatus = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
                deviceCredentialSecure = true,
            ),
        )
        assertFalse(
            AppLockAuthenticatorPolicy.isAvailable(
                apiLevel = 26,
                combinedAuthenticatorStatus = BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
                deviceCredentialSecure = false,
            ),
        )
    }

    @Test
    fun unavailableStateTellsUserHowToProceed() {
        assertEquals(
            "Set a device PIN, pattern, or password to use app lock on this Android version.",
            AppLockAuthenticatorPolicy.unavailableMessage(
                apiLevel = 29,
                authenticatorStatus = BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
                deviceCredentialSecure = false,
            ),
        )
    }
}
