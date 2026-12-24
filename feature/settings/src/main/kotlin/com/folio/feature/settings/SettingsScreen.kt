package com.folio.feature.settings

import android.os.Build
import android.app.KeyguardManager
import android.content.Context
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.LocalActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.unit.dp
import dagger.hilt.android.EntryPointAccessors
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.folio.core.backup.AutoBackupScheduler
import com.folio.core.backup.BackupCreateWorker
import com.folio.core.backup.BackupProtoMapperImpl
import com.folio.core.backup.BackupWireKind
import com.folio.core.backup.ExportTargetProfile
import com.folio.core.backup.FolioBackupCreator
import com.folio.core.backup.FolioBackupRestorer
import com.folio.core.backup.WebDavCredentialProvider
import com.folio.core.backup.WebDavCredentials
import com.folio.core.backup.WebDavSyncState
import com.folio.core.designsystem.theme.FolioColorMode
import com.folio.core.designsystem.theme.FolioThemePreset
import com.folio.core.domain.model.ReadingStatistics
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.storage.FolioStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

private val themeLabels = mapOf(
    FolioThemePreset.OBSIDIAN_OLED to "Obsidian OLED",
    FolioThemePreset.AURORA_LIQUID_GLASS to "Aurora Liquid Glass",
    FolioThemePreset.CYBER_SLATE to "Cyber Slate",
    FolioThemePreset.ARCHIVAL_SEPIA to "Archival Sepia",
    FolioThemePreset.E_INK_MONO to "E-Ink",
    FolioThemePreset.MATERIAL_DYNAMIC to "Material Dynamic",
)

private val sourceLanguages = listOf("en", "ja", "ko", "zh", "es", "fr", "de", "pt", "it", "ru")

private val trackerNames = listOf("AniList", "MyAnimeList", "Kitsu", "Shikimori", "MangaUpdates", "Bangumi", "MangaBaka")

@Composable
fun FirstRunSetupWizard(
    onComplete: () -> Unit,
    onSkip: () -> Unit,
    onSyncStores: () -> Unit = {},
    onThemeChanged: (FolioThemePreset) -> Unit = {},
) {
    val context = LocalContext.current
    val services = remember(context) { settingsServices(context) }
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var selectedTheme by rememberSaveable { mutableStateOf(FolioSettingsPreferences.theme(context)) }
    var languages by rememberSaveable {
        mutableStateOf(FolioSettingsPreferences.languages(context).ifEmpty { setOf("en") }.toList())
    }
    var contentFilter by rememberSaveable { mutableStateOf(FolioSettingsPreferences.contentFilter(context)) }
    var useGitHubMirror by rememberSaveable { mutableStateOf(FolioSettingsPreferences.useGitHubMirror(context)) }
    var syncStatus by rememberSaveable { mutableStateOf("") }
    var importStatus by rememberSaveable { mutableStateOf("") }
    val importPicker = rememberBackupPicker { uri ->
        scope.launch { importStatus = restoreBackup(context, services, uri) }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Welcome to Folio · ${page + 1}/3") }) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (page) {
                0 -> {
                    Text("Choose your reading atmosphere", style = MaterialTheme.typography.headlineSmall)
                    themeLabels.forEach { (theme, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = selectedTheme == theme,
                                role = Role.RadioButton,
                                onClick = {
                                    selectedTheme = theme
                                    FolioSettingsPreferences.setTheme(context, theme)
                                    onThemeChanged(theme)
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedTheme == theme, onClick = null)
                            Text(label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                1 -> {
                    Text("Sources for you", style = MaterialTheme.typography.headlineSmall)
                    Text("Choose preferred source languages and the maximum content rating.")
                    sourceLanguages.forEach { language ->
                        val selected = language in languages
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                value = selected,
                                role = Role.Checkbox,
                                onValueChange = { enabled ->
                                    languages = if (enabled) languages + language else languages - language
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = selected, onCheckedChange = null)
                            Text(language.uppercase(), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    Text("Content filter", style = MaterialTheme.typography.titleMedium)
                    ContentFilter.entries.forEach { filter ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = contentFilter == filter,
                                role = Role.RadioButton,
                                onClick = { contentFilter = filter },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = contentFilter == filter, onClick = null)
                            Text(filter.name.lowercase().replaceFirstChar(Char::uppercase), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    Text("Built-in manga parsers are included. Default Mihon and Aniyomi stores are seeded locally.")
                }
                else -> {
                    Text("Bring your library with you", style = MaterialTheme.typography.headlineSmall)
                    Text("Sync the built-in extension stores now, or import an existing backup.")
                    Button(onClick = {
                        scope.launch {
                            syncStatus = "Refreshing default extension stores…"
                            runCatching {
                                services.extensionRepos().resetDefaults()
                                onSyncStores()
                            }.onSuccess { syncStatus = "Store sync finished. Open Discover to browse available extensions." }
                                .onFailure { syncStatus = it.message ?: "Store sync failed." }
                        }
                    }) { Text("Sync default stores") }
                    SettingSwitch("Use GitHub mirror", useGitHubMirror, { useGitHubMirror = it })
                    OutlinedButton(onClick = { importPicker.launch(arrayOf("application/octet-stream", "application/zip")) }) {
                        Text("Import Existing Backup")
                    }
                    if (syncStatus.isNotBlank()) Text(syncStatus)
                    if (importStatus.isNotBlank()) Text(importStatus)
                    Text("Setup can be skipped. You can change these choices later in Settings.")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = {
                    finishSetup(context, selectedTheme, languages.toSet(), contentFilter, useGitHubMirror)
                    onSkip()
                }) { Text("Skip") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (page > 0) OutlinedButton(onClick = { page-- }) { Text("Back") }
                    Button(onClick = {
                        if (page < 2) {
                            if (page == 1 && languages.isEmpty()) return@Button
                            page++
                        } else {
                            finishSetup(context, selectedTheme, languages.toSet(), contentFilter, useGitHubMirror)
                            onComplete()
                        }
                    }) { Text(if (page == 2) "Finish" else "Continue") }
                }
            }
        }
    }
}

private fun finishSetup(
    context: Context,
    theme: FolioThemePreset,
    languages: Set<String>,
    filter: ContentFilter,
    useGitHubMirror: Boolean,
) {
    FolioSettingsPreferences.setTheme(context, theme)
    FolioSettingsPreferences.setUseGitHubMirror(context, useGitHubMirror)
    FolioSettingsPreferences.finishSetup(context, languages.ifEmpty { setOf("en") }, filter)
}

@Composable
fun SettingsScreen(
    onSyncRepositories: () -> Unit = {},
    onCheckParserUpdates: () -> Unit = {},
    onImportParserPlugin: (Uri) -> Unit = {},
    onThemeChanged: (FolioThemePreset) -> Unit = {},
    onColorModeChanged: (FolioColorMode) -> Unit = {},
    onGlassDensityChanged: (Float) -> Unit = {},
    onLanguagesChanged: (Set<String>) -> Unit = {},
    onFamilyModeChanged: (Boolean) -> Unit = {},
    onContentFilterChanged: (ContentFilter) -> Unit = {},
    onScreenCaptureProtectionChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val services = remember(context) { settingsServices(context) }
    val secureCredentials = remember(context) { SecureCredentialStore(context) }
    val scope = rememberCoroutineScope()
    val repos by services.extensionRepos().observeRepositories().collectAsState(initial = emptyList())
    val statistics by services.readingStatisticsRepository().observe().collectAsState(
        initial = ReadingStatistics(0, 0, 0, emptySet(), emptyList()),
    )
    var theme by rememberSaveable { mutableStateOf(FolioSettingsPreferences.theme(context)) }
    var colorMode by rememberSaveable { mutableStateOf(FolioSettingsPreferences.colorMode(context)) }
    var glassDensity by rememberSaveable { mutableStateOf(FolioSettingsPreferences.glassDensity(context)) }
    var preferredLanguages by rememberSaveable { mutableStateOf(FolioSettingsPreferences.languages(context).toList()) }
    var incognito by rememberSaveable { mutableStateOf(FolioSettingsPreferences.incognito(context)) }
    val familyModeState = rememberSaveable { mutableStateOf(FolioSettingsPreferences.familyMode(context)) }
    var familyMode by familyModeState
    var contentFilter by rememberSaveable { mutableStateOf(FolioSettingsPreferences.contentFilter(context)) }
    var screenCaptureProtection by rememberSaveable { mutableStateOf(FolioSettingsPreferences.screenCaptureProtection(context)) }
    var biometricLock by rememberSaveable { mutableStateOf(FolioSettingsPreferences.biometricLock(context)) }
    var status by rememberSaveable { mutableStateOf("") }
    var target by rememberSaveable { mutableStateOf(ExportTargetProfile.FOLIO_UNIVERSAL) }
    var menuExpanded by remember { mutableStateOf(false) }
    var familyAuthPending by remember { mutableStateOf(false) }
    var familyModeMessage by rememberSaveable { mutableStateOf("") }
    val familyModePromptActivity = LocalActivity.current as? FragmentActivity
    var familyModePrompt by remember(familyModePromptActivity) { mutableStateOf<BiometricPrompt?>(null) }
    val latestFamilyModeCallback by rememberUpdatedState(onFamilyModeChanged)
    fun commitFamilyMode(enabled: Boolean) {
        familyModeState.value = enabled
        familyModeMessage = ""
        FolioSettingsPreferences.setFamilyMode(context, enabled)
        latestFamilyModeCallback(enabled)
    }
    val familyModeCredentialLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        familyAuthPending = false
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            commitFamilyMode(false)
            status = "Family Mode disabled after device authentication."
        } else {
            val message = "Authentication was cancelled. Family Mode remains on."
            familyModeMessage = message
            status = message
        }
    }
    DisposableEffect(familyModePrompt) {
        val prompt = familyModePrompt
        onDispose { prompt?.cancelAuthentication() }
    }
    var webDavUrl by rememberSaveable { mutableStateOf("") }
    var webDavUser by rememberSaveable { mutableStateOf("") }
    var savedTrackerProviders by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(secureCredentials) {
        val loaded = withContext(Dispatchers.IO) {
            Triple(
                runCatching { secureCredentials.read("webdav.url") }.getOrNull().orEmpty(),
                runCatching { secureCredentials.read("webdav.username") }.getOrNull().orEmpty(),
                trackerNames.filterTo(mutableSetOf()) { name ->
                    runCatching { secureCredentials.read("tracker.${name.lowercase()}") != null }.getOrDefault(false)
                },
            )
        }
        if (webDavUrl.isEmpty()) webDavUrl = loaded.first
        if (webDavUser.isEmpty()) webDavUser = loaded.second
        savedTrackerProviders = loaded.third
    }
    val webDavPassword = remember { TextFieldState() }
    var trackerPrompt by rememberSaveable { mutableStateOf<String?>(null) }
    val pluginPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            onImportParserPlugin(uri)
        }
    }
    val backupPicker = rememberBackupPicker { uri ->
        scope.launch { status = restoreBackup(context, services, uri) }
    }
    val statisticsPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val message = withContext(Dispatchers.IO) {
                    try {
                        val json = statistics.toPrivacySafeJson().toString(2)
                        requireNotNull(context.contentResolver.openOutputStream(uri)) { "Unable to create statistics export." }
                            .bufferedWriter().use { it.write(json) }
                        "Statistics exported without account credentials or preferences."
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        error.message ?: "Statistics export failed."
                    }
                }
                status = message
            }
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsSection("Appearance") {
                themeLabels.forEach { (preset, label) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = theme == preset,
                            role = Role.RadioButton,
                            onClick = {
                                theme = preset
                                FolioSettingsPreferences.setTheme(context, preset)
                                onThemeChanged(preset)
                            },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = theme == preset, onClick = null)
                        Text(label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                if (theme == FolioThemePreset.MATERIAL_DYNAMIC) {
                    Text("Material Dynamic color mode", style = MaterialTheme.typography.titleMedium)
                    FolioColorMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = colorMode == mode,
                                role = Role.RadioButton,
                                onClick = {
                                    colorMode = mode
                                    FolioSettingsPreferences.setColorMode(context, mode)
                                    onColorModeChanged(mode)
                                },
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = colorMode == mode, onClick = null)
                            Text(mode.settingsLabel(), modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
                Text("Glass density · ${(glassDensity * 100f).roundToInt()}%", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = glassDensity,
                    onValueChange = { value ->
                        val density = value.coerceIn(0f, 1f)
                        glassDensity = density
                        onGlassDensityChanged(density)
                    },
                    onValueChangeFinished = {
                        FolioSettingsPreferences.setGlassDensity(context, glassDensity)
                    },
                    valueRange = 0f..1f,
                    steps = 9,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (theme == FolioThemePreset.E_INK_MONO) {
                    Text("E-Ink uses flat surfaces; the saved glass density applies when another theme is selected.")
                }
            }
            SettingsSection("Source languages") {
                Text("Choose at least one preferred source language.")
                sourceLanguages.chunked(4).forEach { rowLanguages ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowLanguages.forEach { language ->
                            val selected = language in preferredLanguages
                            FilterChip(
                                selected = selected,
                                enabled = !selected || preferredLanguages.size > 1,
                                onClick = {
                                    if (!selected || preferredLanguages.size > 1) {
                                        val updated = if (selected) {
                                            preferredLanguages - language
                                        } else {
                                            preferredLanguages + language
                                        }
                                        preferredLanguages = updated
                                        FolioSettingsPreferences.setLanguages(context, updated.toSet())
                                        onLanguagesChanged(updated.toSet())
                                    }
                                },
                                label = { Text(language.uppercase()) },
                            )
                        }
                    }
                }
            }
            SettingsSection("Privacy & security") {
                PreferenceSwitch("Incognito mode", incognito, {
                    incognito = it
                    FolioSettingsPreferences.setIncognito(context, it)
                }, "Keeps new reading activity out of history while enabled.")
                PreferenceSwitch("Family mode", familyMode, {
                    if (familyAuthPending) return@PreferenceSwitch
                    if (!FamilyModeAuthorizationPolicy.requiresAuthentication(familyMode, it)) {
                        commitFamilyMode(it)
                        return@PreferenceSwitch
                    }
                    val activity = familyModePromptActivity
                    if (activity == null) {
                        val message = "Family Mode can only be disabled from a FragmentActivity host."
                        familyModeMessage = message
                        status = message
                        return@PreferenceSwitch
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val authenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
                        val authenticatorStatus = BiometricManager.from(context).canAuthenticate(authenticators)
                        if (authenticatorStatus != BiometricManager.BIOMETRIC_SUCCESS) {
                            val message = AppLockAuthenticatorPolicy.unavailableMessage(
                                Build.VERSION.SDK_INT,
                                authenticatorStatus,
                                context.getSystemService(KeyguardManager::class.java).isDeviceSecure,
                            )
                            familyModeMessage = message
                            status = message
                            return@PreferenceSwitch
                        }
                        val prompt = BiometricPrompt(
                            activity,
                            ContextCompat.getMainExecutor(activity),
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                    familyAuthPending = false
                                    familyModePrompt = null
                                    familyModeMessage = ""
                                    commitFamilyMode(false)
                                    status = "Family Mode disabled after authentication."
                                }

                                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                    familyAuthPending = false
                                    familyModePrompt = null
                                    val message = "Authentication was not completed. Family Mode remains on."
                                    familyModeMessage = message
                                    status = message
                                }
                            },
                        )
                        familyModePrompt = prompt
                        familyAuthPending = true
                        prompt.authenticate(
                            BiometricPrompt.PromptInfo.Builder()
                                .setTitle("Disable Family Mode")
                                .setSubtitle("Use a strong biometric or your device credential")
                                .setConfirmationRequired(false)
                                .setAllowedAuthenticators(authenticators)
                                .build(),
                        )
                    } else {
                        if (!context.getSystemService(KeyguardManager::class.java).isDeviceSecure) {
                            val message = "Set a device PIN, pattern, or password before disabling Family Mode."
                            familyModeMessage = message
                            status = message
                            return@PreferenceSwitch
                        }
                        @Suppress("DEPRECATION")
                        val credentialIntent = context.getSystemService(KeyguardManager::class.java)
                            .createConfirmDeviceCredentialIntent(
                                "Disable Family Mode",
                                "Confirm your device credential to show adult sources and categories.",
                            )
                        if (credentialIntent == null) {
                            val message = "The system credential challenge is unavailable. Family Mode remains on."
                            familyModeMessage = message
                            status = message
                            return@PreferenceSwitch
                        }
                        familyAuthPending = true
                        familyModeCredentialLauncher.launch(credentialIntent)
                    }
                }, "Hides adult sources and categories in feature screens.")
                if (familyModeMessage.isNotBlank()) {
                    Text(
                        familyModeMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text("Content filter", style = MaterialTheme.typography.titleSmall)
                if (familyMode && contentFilter == ContentFilter.ADULT) {
                    Text(
                        "18+ content stays hidden while Family mode is on.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ContentFilter.entries.forEach { filter ->
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                            selected = contentFilter == filter,
                            role = Role.RadioButton,
                            onClick = {
                                contentFilter = filter
                                FolioSettingsPreferences.setContentFilter(context, filter)
                                onContentFilterChanged(filter)
                            },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = contentFilter == filter, onClick = null)
                        Text(filter.label(), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                PreferenceSwitch("Protect screenshots", screenCaptureProtection, {
                    screenCaptureProtection = it
                    FolioSettingsPreferences.setScreenCaptureProtection(context, it)
                    onScreenCaptureProtectionChanged(it)
                }, "Applies FLAG_SECURE across the app while enabled.")
                val biometricAvailable = remember(context) {
                    appLockAuthenticatorAvailable(context)
                }
                PreferenceSwitch("Biometric / PIN app lock", biometricLock, {
                    if (!it || biometricAvailable) {
                        biometricLock = it
                        FolioSettingsPreferences.setBiometricLock(context, it)
                    } else {
                        status = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                            "Set a device PIN, pattern, or password to use app lock on this Android version."
                        } else {
                            "No strong biometric or device PIN is enrolled."
                        }
                    }
                }, if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    "Uses the system device credential on Android 8–10."
                } else {
                    "Uses strong biometrics or the system device credential."
                })
            }
            SettingsSection("Backup & sync") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Backup format", modifier = Modifier.weight(1f))
                    Box {
                        OutlinedButton(onClick = { menuExpanded = true }) { Text(target.displayName()) }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            ExportTargetProfile.entries.forEach { option ->
                                DropdownMenuItem(text = { Text(option.displayName()) }, onClick = {
                                    target = option
                                    menuExpanded = false
                                })
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        scope.launch { status = createBackup(context, services, target) }
                    }) { Text("Export backup") }
                    OutlinedButton(onClick = {
                        backupPicker.launch(arrayOf("application/octet-stream", "application/zip"))
                    }) { Text("Import backup") }
                }
                OutlinedButton(onClick = {
                    runCatching { AutoBackupScheduler.schedule(context, target = target) }
                        .onSuccess { status = "Daily automatic backup scheduled." }
                        .onFailure { status = it.message ?: "Unable to schedule backup." }
                }) { Text("Schedule daily backup") }
                HorizontalDivider()
                Text("WebDAV credentials are encrypted with Android Keystore and are not included in backups.")
                OutlinedTextField(webDavUrl, { webDavUrl = it }, label = { Text("WebDAV URL") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(webDavUser, { webDavUser = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
                SecureTextField(
                    state = webDavPassword,
                    label = { Text("Password") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = {
                    val pendingUrl = webDavUrl.trim()
                    val pendingUser = webDavUser
                    val pendingPassword = webDavPassword.text.toString()
                    scope.launch {
                        val message = withContext(Dispatchers.IO) {
                            try {
                                val url = runCatching { URI(pendingUrl) }.getOrNull()
                                require(url != null && url.scheme.equals("https", true) && !url.host.isNullOrBlank()) {
                                    "Enter a valid HTTPS WebDAV URL."
                                }
                                secureCredentials.save("webdav.url", url.toASCIIString())
                                secureCredentials.save("webdav.username", pendingUser)
                                if (pendingPassword.isNotEmpty()) {
                                    secureCredentials.save("webdav.password", pendingPassword)
                                }
                                "WebDAV credentials saved encrypted on this device."
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                error.message ?: "Unable to save WebDAV credentials."
                            }
                        }
                        if (pendingPassword.isNotEmpty() && message.startsWith("WebDAV credentials saved")) {
                            webDavPassword.edit { replace(0, length, "") }
                        }
                        status = message
                    }
                }) { Text("Save WebDAV credentials") }
                Button(onClick = {
                    scope.launch {
                        status = "Starting WebDAV sync…"
                        try {
                            val endpoint = requireNotNull(
                                runCatching { withContext(Dispatchers.IO) { secureCredentials.read("webdav.url") } }.getOrNull(),
                            ) { "Save WebDAV credentials first." }
                            val local = services.roomBackupStore().snapshot()
                            val credentialProvider = WebDavCredentialProvider { _ ->
                                WebDavCredentials(
                                    username = requireNotNull(secureCredentials.read("webdav.username")),
                                    password = requireNotNull(secureCredentials.read("webdav.password")),
                                )
                            }
                            val result = services.webDavBackupSync().sync(endpoint, credentialProvider, local) { state ->
                                scope.launch { status = state.displayName() }
                            }
                            services.roomBackupStore().restore(result.mergedSnapshot).collect { }
                            status = "WebDAV sync completed and the merged backup was restored locally."
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            status = error.message ?: "WebDAV sync failed."
                        }
                    }
                }) { Text("Sync now") }
            }
            DownloadQueueSettingsCard()
            SettingsSection("Reading statistics") {
                Text("${statistics.totalChapters} chapters · ${statistics.totalEpisodes} episodes")
                Text("Time spent · ${statistics.timeSpentMs.durationLabel()}")
                Text("Active days · ${statistics.activeDayEpochs.size} · current streak ${statistics.activeDayEpochs.currentStreak()} days")
                if (statistics.topGenres.isNotEmpty()) {
                    Text("Top genres", style = MaterialTheme.typography.titleSmall)
                    statistics.topGenres.forEach { Text("${it.genre} · ${it.mediaCount}") }
                }
                OutlinedButton(onClick = { statisticsPicker.launch("folio_reading_stats.json") }) {
                    Text("Export stats JSON")
                }
            }
            SettingsSection("Trackers") {
                Text("Tracker tokens are stored encrypted and kept out of backup preferences.")
                trackerNames.forEach { name ->
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, modifier = Modifier.weight(1f))
                        TextButton(onClick = { trackerPrompt = name }) {
                            Text(if (name in savedTrackerProviders) "Token saved" else "Add token")
                        }
                    }
                }
                Text("Provider OAuth flows and progress sync workers require provider client configuration.", style = MaterialTheme.typography.bodySmall)
            }
            SettingsSection("Extension repositories") {
                repos.forEach { repo ->
                    Text("${repo.name} · ${repo.type.name} · ${if (repo.enabled) "Enabled" else "Paused"}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        onSyncRepositories()
                        status = "Repository refresh requested."
                    }) { Text("Sync repositories") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            services.extensionRepos().resetDefaults()
                            status = "Default extension repositories restored."
                        }
                    }) { Text("Reset defaults") }
                }
            }
            SettingsSection("Built-in parser plugins") {
                Text("Kotatsu / Kototoro parser bundle is compiled into Folio.")
                Button(onClick = {
                    onCheckParserUpdates()
                    status = "Parser update check requested."
                }) { Text("Check for Parser Plugin Updates") }
                OutlinedButton(onClick = { pluginPicker.launch(arrayOf("application/java-archive", "application/octet-stream")) }) {
                    Text("Import .jar parser plugin")
                }
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodyMedium)
        }
    }

    trackerPrompt?.let { provider ->
        val token = remember(provider) { TextFieldState() }
        AlertDialog(
            onDismissRequest = { trackerPrompt = null },
            title = { Text("Store $provider token") },
            text = {
                SecureTextField(
                    state = token,
                    label = { Text("Access token") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val secret = token.text.toString()
                    trackerPrompt = null
                    scope.launch {
                        val message = withContext(Dispatchers.IO) {
                            try {
                                require(secret.isNotBlank()) { "Enter a token first." }
                                secureCredentials.save("tracker.${provider.lowercase()}", secret)
                                "$provider token saved encrypted."
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                error.message ?: "Unable to save tracker token."
                            }
                        }
                        if (message.endsWith("saved encrypted.")) {
                            savedTrackerProviders = savedTrackerProviders + provider
                        }
                        status = message
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    trackerPrompt = null
                    scope.launch {
                        withContext(Dispatchers.IO) { secureCredentials.delete("tracker.${provider.lowercase()}") }
                        savedTrackerProviders = savedTrackerProviders - provider
                        status = "$provider token removed."
                    }
                }) { Text("Remove") }
            },
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun PreferenceSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit, summary: String) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
            value = checked,
            role = Role.Switch,
            onValueChange = onChange,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title)
            Text(summary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
            value = checked,
            role = Role.Switch,
            onValueChange = onChange,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun rememberBackupPicker(onSelected: (Uri) -> Unit) = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocument(),
    { uri -> uri?.let(onSelected) },
)

private suspend fun restoreBackup(context: Context, services: SettingsServices, uri: Uri): String = withContext(Dispatchers.IO) {
    try {
        val fileName = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            .orEmpty()
        val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "Unable to open backup." }
        val restorer = FolioBackupRestorer(BackupProtoMapperImpl(), services.roomBackupStore())
        if (fileName.endsWith(".zip", ignoreCase = true)) {
            val session = restorer.restoreKotatsu(input)
            session.progress.collect { }
            "Imported ${session.summary.importedMedia} library items from Kotatsu backup."
        } else {
            var messages = 0
            restorer.restoreTachibk(input, BackupWireKind.AUTO).collect { progress -> messages += progress.completed }
            "Backup import finished ($messages records processed)."
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        error.message ?: "Backup import failed."
    }
}

private suspend fun createBackup(context: Context, services: SettingsServices, target: ExportTargetProfile): String = withContext(Dispatchers.IO) {
    try {
        val layout = requireNotNull(FolioStorageManager(context).currentLayout()) { "Choose a Folio storage folder first." }
        val backup = services.roomBackupStore().snapshot()
        if (target == ExportTargetProfile.KOTATSU_ZIP) {
            val output = FolioBackupCreator(BackupProtoMapperImpl()).create(backup, target, layout.autoBackup)
            "Created Kotatsu backup: ${output.name}"
        } else {
            val request = OneTimeWorkRequestBuilder<BackupCreateWorker>()
                .setInputData(Data.Builder().putString(BackupCreateWorker.KEY_TARGET_PROFILE, target.name).build())
                .build()
            WorkManager.getInstance(context).enqueue(request)
            "Backup export queued in the background."
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        error.message ?: "Backup export failed."
    }
}

private fun settingsServices(context: Context): SettingsServices =
    EntryPointAccessors.fromApplication(context.applicationContext, SettingsServices::class.java)

private fun ContentFilter.label(): String = when (this) {
    ContentFilter.SAFE -> "Safe"
    ContentFilter.MIXED -> "Mixed"
    ContentFilter.ADULT -> "18+"
}

private fun FolioColorMode.settingsLabel(): String = when (this) {
    FolioColorMode.SYSTEM -> "System"
    FolioColorMode.LIGHT -> "Light"
    FolioColorMode.DARK -> "Dark"
}

private fun ExportTargetProfile.displayName(): String = when (this) {
    ExportTargetProfile.FOLIO_UNIVERSAL -> "Folio Universal"
    ExportTargetProfile.MIHON -> "Mihon"
    ExportTargetProfile.KOMIKKU -> "Komikku"
    ExportTargetProfile.TACHIYOMI_SY -> "TachiyomiSY"
    ExportTargetProfile.YOKAI_J2K -> "Yōkai"
    ExportTargetProfile.ANIYOMI_ANIMETAIL -> "Aniyomi"
    ExportTargetProfile.ANIKKU -> "Anikku"
    ExportTargetProfile.KOTATSU_ZIP -> "Kotatsu ZIP"
}

private fun WebDavSyncState.displayName(): String = when (this) {
    WebDavSyncState.Validating -> "WebDAV: validating endpoint"
    WebDavSyncState.Connecting -> "WebDAV: connecting"
    WebDavSyncState.Downloading -> "WebDAV: downloading backup"
    WebDavSyncState.Merging -> "WebDAV: merging library changes"
    WebDavSyncState.Uploading -> "WebDAV: uploading merged backup"
    WebDavSyncState.Completed -> "WebDAV: completed"
    is WebDavSyncState.Failed -> "WebDAV: failed (${failure.name.lowercase()})"
}

private fun ReadingStatistics.toPrivacySafeJson(): JSONObject = JSONObject()
    .put("totalChapters", totalChapters)
    .put("totalEpisodes", totalEpisodes)
    .put("timeSpentMs", timeSpentMs)
    .put("activeDays", activeDayEpochs.size)
    .put("currentStreakDays", activeDayEpochs.currentStreak())
    .put(
        "topGenres",
        JSONArray().also { array ->
            topGenres.forEach { genre ->
                array.put(JSONObject().put("name", genre.genre).put("mediaCount", genre.mediaCount))
            }
        },
    )

private fun Set<Long>.currentStreak(todayEpochDay: Long = System.currentTimeMillis() / DAY_MILLIS): Int {
    var day = todayEpochDay
    if (day !in this) day--
    var streak = 0
    while (day in this) {
        streak++
        day--
    }
    return streak
}

private fun Long.durationLabel(): String {
    val minutes = (coerceAtLeast(0) / 60_000)
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return if (hours > 0) "${hours}h ${remainingMinutes}m" else "${remainingMinutes}m"
}

private const val DAY_MILLIS = 86_400_000L

internal object FirstRunSetupPolicy {
    fun canComplete(languages: Set<String>): Boolean = languages.isNotEmpty()

    fun allows(rating: SourceContentRating, maximum: ContentFilter): Boolean = when (maximum) {
        ContentFilter.SAFE -> rating == SourceContentRating.SAFE
        ContentFilter.MIXED -> rating != SourceContentRating.ADULT
        ContentFilter.ADULT -> true
    }
}

/** Wrap app content to require strong biometrics or the device credential on launch and foreground return. */
@Composable
fun FolioAppLockGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val fragmentActivity = activity as? FragmentActivity
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateAsState()
    var enabled by remember { mutableStateOf(FolioSettingsPreferences.biometricLock(context)) }
    val unlockedState = remember(enabled) { mutableStateOf(!enabled) }
    var unlocked by unlockedState
    var promptPending by remember { mutableStateOf(false) }
    var promptAttempted by remember(enabled) { mutableStateOf(false) }
    var promptRequested by remember(enabled) { mutableStateOf(enabled) }
    var lockMessage by remember { mutableStateOf("") }
    var activePrompt by remember(activity) { mutableStateOf<BiometricPrompt?>(null) }
    val credentialLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        promptPending = false
        promptAttempted = true
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            unlocked = true
            lockMessage = ""
        } else {
            lockMessage = "Authentication was not completed. Tap Unlock to try again."
        }
    }
    val promptCallback = remember(unlockedState) {
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                promptPending = false
                promptAttempted = true
                unlocked = true
                lockMessage = ""
                activePrompt = null
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                promptPending = false
                promptAttempted = true
                activePrompt = null
                lockMessage = if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                    errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL
                ) {
                    "Set up a strong biometric or a device PIN, pattern, or password to use app lock."
                } else {
                    "Authentication was not completed. Tap Unlock to try again."
                }
            }

            override fun onAuthenticationFailed() {
                lockMessage = "Biometric not recognized. Try again or use the device credential."
            }
        }
    }

    DisposableEffect(context, enabled) {
        val preferences = context.applicationContext.getSharedPreferences("folio_setup", Context.MODE_PRIVATE)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "biometric_lock") enabled = preferences.getBoolean(key, false)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    DisposableEffect(lifecycle, enabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (enabled && event == Lifecycle.Event.ON_STOP && !promptPending) {
                unlocked = false
                promptAttempted = false
            }
            if (enabled && event == Lifecycle.Event.ON_START && !unlocked && !promptPending) {
                promptAttempted = false
                promptRequested = true
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(enabled, promptRequested, promptAttempted, promptPending, lifecycleState) {
        if (!enabled) {
            activePrompt?.cancelAuthentication()
            activePrompt = null
            promptPending = false
            return@LaunchedEffect
        }
        if (unlocked || promptPending || promptAttempted) return@LaunchedEffect
        if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        if (fragmentActivity == null) {
            lockMessage = "App lock requires a FragmentActivity host."
            promptAttempted = true
            return@LaunchedEffect
        }
        val biometricManager = BiometricManager.from(context)
        val combinedStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            biometricManager.canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        } else {
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
        }
        val credentialSecure = context.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
        if (!AppLockAuthenticatorPolicy.isAvailable(Build.VERSION.SDK_INT, combinedStatus, credentialSecure)) {
            lockMessage = AppLockAuthenticatorPolicy.unavailableMessage(
                Build.VERSION.SDK_INT,
                combinedStatus,
                credentialSecure,
            )
            promptAttempted = true
            return@LaunchedEffect
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            val keyguardManager = context.getSystemService(android.app.KeyguardManager::class.java)
            @Suppress("DEPRECATION")
            val credentialIntent = keyguardManager.createConfirmDeviceCredentialIntent(
                "Unlock Folio",
                "Confirm your device credential to unlock Folio.",
            )
            if (credentialIntent == null) {
                lockMessage = "A secure device credential is unavailable."
                promptAttempted = true
                return@LaunchedEffect
            }
            promptPending = true
            promptAttempted = true
            promptRequested = false
            credentialLauncher.launch(credentialIntent)
            return@LaunchedEffect
        }

        val infoBuilder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Folio")
            .setSubtitle("Use a strong biometric or your device credential")
            .setConfirmationRequired(false)
        infoBuilder.setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        val prompt = BiometricPrompt(fragmentActivity, ContextCompat.getMainExecutor(fragmentActivity), promptCallback)
        activePrompt = prompt
        promptPending = true
        promptAttempted = true
        promptRequested = false
        prompt.authenticate(infoBuilder.build())
    }

    DisposableEffect(activePrompt) {
        val prompt = activePrompt
        onDispose {
            prompt?.cancelAuthentication()
        }
    }

    if (!enabled || unlocked) {
        content()
    } else {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Folio is locked", style = MaterialTheme.typography.headlineSmall)
                Text(lockMessage)
                Button(onClick = {
                    promptAttempted = false
                    promptRequested = true
                }) { Text("Unlock") }
            }
        }
    }
}

private fun appLockAuthenticatorAvailable(context: Context): Boolean {
    val manager = BiometricManager.from(context)
    val apiLevel = Build.VERSION.SDK_INT
    val combinedStatus = if (apiLevel >= Build.VERSION_CODES.R) {
        manager.canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
    } else {
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE
    }
    val deviceCredentialSecure = context.getSystemService(KeyguardManager::class.java).isDeviceSecure
    return AppLockAuthenticatorPolicy.isAvailable(apiLevel, combinedStatus, deviceCredentialSecure)
}
