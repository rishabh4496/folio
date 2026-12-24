package com.folio.feature.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.folio.core.designsystem.theme.FolioColorMode
import com.folio.core.designsystem.theme.FolioThemePreset
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ContentFilter { SAFE, MIXED, ADULT }

object FolioSettingsPreferences {
    private const val FILE = "folio_setup"
    private const val THEME = "theme"
    private const val COLOR_MODE = "color_mode"
    private const val GLASS_DENSITY = "glass_density"
    private const val DEFAULT_GLASS_DENSITY = 0.35f
    private const val LANGUAGES = "languages"
    private const val CONTENT_FILTER = "content_filter"
    private const val SETUP_COMPLETE = "complete"
    private const val GITHUB_MIRROR = "github_mirror"
    private const val INCOGNITO = "incognito"
    private const val FAMILY_MODE = "family_mode"
    private const val SCREEN_CAPTURE_PROTECTION = "screen_capture_protection"
    private const val BIOMETRIC_LOCK = "biometric_lock"

    fun setupComplete(context: Context): Boolean = preferences(context).getBoolean(SETUP_COMPLETE, false)

    fun theme(context: Context): FolioThemePreset = preferences(context).getString(THEME, null)
        ?.let { runCatching { FolioThemePreset.valueOf(it) }.getOrNull() }
        ?: FolioThemePreset.OBSIDIAN_OLED

    fun setTheme(context: Context, theme: FolioThemePreset) {
        preferences(context).edit { putString(THEME, theme.name) }
    }

    fun colorMode(context: Context): FolioColorMode = preferences(context).getString(COLOR_MODE, null)
        ?.let { runCatching { FolioColorMode.valueOf(it) }.getOrNull() }
        ?: FolioColorMode.SYSTEM

    fun setColorMode(context: Context, mode: FolioColorMode) {
        preferences(context).edit { putString(COLOR_MODE, mode.name) }
    }

    fun glassDensity(context: Context): Float {
        val storedDensity = preferences(context).getFloat(GLASS_DENSITY, DEFAULT_GLASS_DENSITY)
        return storedDensity.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: DEFAULT_GLASS_DENSITY
    }

    fun setGlassDensity(context: Context, density: Float) {
        require(density.isFinite()) { "Glass density must be finite." }
        preferences(context).edit { putFloat(GLASS_DENSITY, density.coerceIn(0f, 1f)) }
    }

    fun languages(context: Context): Set<String> = preferences(context).getString(LANGUAGES, "en")
        .orEmpty().split(',').filter(String::isNotBlank).toSet()

    fun setLanguages(context: Context, languages: Set<String>) {
        val normalizedLanguages = languages.map(String::trim).filter(String::isNotBlank).toSortedSet()
        require(normalizedLanguages.isNotEmpty()) { "Select at least one source language." }
        preferences(context).edit { putString(LANGUAGES, normalizedLanguages.joinToString(",")) }
    }

    fun contentFilter(context: Context): ContentFilter = preferences(context).getString(CONTENT_FILTER, null)
        ?.let { runCatching { ContentFilter.valueOf(it) }.getOrNull() }
        ?: ContentFilter.SAFE

    fun setContentFilter(context: Context, filter: ContentFilter) {
        preferences(context).edit { putString(CONTENT_FILTER, filter.name) }
    }

    fun useGitHubMirror(context: Context): Boolean = preferences(context).getBoolean(GITHUB_MIRROR, false)

    fun setUseGitHubMirror(context: Context, enabled: Boolean) {
        preferences(context).edit { putBoolean(GITHUB_MIRROR, enabled) }
    }

    fun finishSetup(context: Context, languages: Set<String>, filter: ContentFilter) {
        require(languages.isNotEmpty()) { "Select at least one source language." }
        preferences(context).edit {
            putString(LANGUAGES, languages.sorted().joinToString(","))
            putString(CONTENT_FILTER, filter.name)
            putBoolean(SETUP_COMPLETE, true)
        }
    }

    fun incognito(context: Context): Boolean = preferences(context).getBoolean(INCOGNITO, false)
    fun familyMode(context: Context): Boolean = preferences(context).getBoolean(FAMILY_MODE, true)
    fun screenCaptureProtection(context: Context): Boolean = preferences(context).getBoolean(SCREEN_CAPTURE_PROTECTION, false)
    fun biometricLock(context: Context): Boolean = preferences(context).getBoolean(BIOMETRIC_LOCK, false)

    fun setIncognito(context: Context, enabled: Boolean) = preferences(context).edit { putBoolean(INCOGNITO, enabled) }
    fun setFamilyMode(context: Context, enabled: Boolean) = preferences(context).edit { putBoolean(FAMILY_MODE, enabled) }
    fun setScreenCaptureProtection(context: Context, enabled: Boolean) =
        preferences(context).edit { putBoolean(SCREEN_CAPTURE_PROTECTION, enabled) }
    fun setBiometricLock(context: Context, enabled: Boolean) = preferences(context).edit { putBoolean(BIOMETRIC_LOCK, enabled) }

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/** Credentials are encrypted with a non-exportable Android Keystore AES key before persistence. */
class SecureCredentialStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("folio_secure_credentials", Context.MODE_PRIVATE)

    fun save(key: String, value: String) {
        require(key.matches(Regex("[a-zA-Z0-9_.-]{1,100}"))) { "Invalid credential key." }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        val encoded = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
        preferences.edit(commit = true) { putString(key, encoded) }
        check(preferences.getString(key, null) == encoded) { "Unable to save encrypted credential." }
    }

    fun read(key: String): String? {
        val value = preferences.getString(key, null) ?: return null
        val parts = value.split(':', limit = 2)
        require(parts.size == 2) { "Stored credential is invalid." }
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val encrypted = Base64.decode(parts[1], Base64.NO_WRAP)
        return Cipher.getInstance(TRANSFORMATION)
            .apply { init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv)) }
            .doFinal(encrypted)
            .toString(StandardCharsets.UTF_8)
    }

    fun delete(key: String) {
        preferences.edit { remove(key) }
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "folio_settings_credentials_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
