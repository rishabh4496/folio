package com.folio.feature.settings

import androidx.biometric.BiometricManager

internal object AppLockAuthenticatorPolicy {
    fun isAvailable(
        apiLevel: Int,
        combinedAuthenticatorStatus: Int,
        deviceCredentialSecure: Boolean,
    ): Boolean = if (apiLevel >= 30) {
        combinedAuthenticatorStatus == BiometricManager.BIOMETRIC_SUCCESS
    } else {
        // The legacy BiometricPrompt fallback cannot request BIOMETRIC_STRONG together with
        // DEVICE_CREDENTIAL. Require the system credential challenge on API 26–29 instead of
        // accidentally accepting a weak biometric through the legacy prompt.
        deviceCredentialSecure
    }

    fun unavailableMessage(apiLevel: Int, authenticatorStatus: Int, deviceCredentialSecure: Boolean): String {
        if (apiLevel < 30) {
            return if (deviceCredentialSecure) {
                "The system credential challenge is unavailable. Try again later."
            } else {
                "Set a device PIN, pattern, or password to use app lock on this Android version."
            }
        }
        return if (authenticatorStatus == BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE) {
            "The authenticator is temporarily unavailable. Try again later."
        } else {
            "No strong biometric or device credential is currently available."
        }
    }
}

internal object FamilyModeAuthorizationPolicy {
    fun requiresAuthentication(currentEnabled: Boolean, requestedEnabled: Boolean): Boolean =
        currentEnabled && !requestedEnabled
}
