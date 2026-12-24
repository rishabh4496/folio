package com.folio.app

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawn
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import com.folio.core.designsystem.theme.isDarkFolioTheme
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import com.folio.feature.browse.ui.ExtensionActionState
import com.folio.core.domain.model.ExtensionRepo
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.EpisodeStream
import com.folio.core.domain.repository.ExtensionRepoRepository
import com.folio.core.domain.repository.LibraryRepository
import com.folio.core.designsystem.theme.FolioColorMode
import com.folio.core.designsystem.theme.FolioTheme
import com.folio.core.designsystem.theme.FolioThemePreset
import com.folio.feature.settings.FirstRunSetupWizard
import com.folio.feature.settings.FolioAppLockGate
import com.folio.feature.settings.FolioSettingsPreferences
import com.folio.app.widget.FolioWidgetResumeIntent
import com.folio.source.bridge.ExtensionRepoRefreshCoordinator
import com.folio.source.bridge.ExtensionRepoLinkParser
import com.folio.source.bridge.ExtensionCandidate
import com.folio.source.bridge.ExtensionPackageLoader
import com.folio.source.bridge.PendingRepoLink
import com.folio.source.bridge.UnifiedSourceManager
import com.folio.source.parsers.BuiltInParserRegistry
import com.folio.source.parsers.ParserPluginLoader
import com.folio.core.storage.DownloadContentKey
import com.folio.core.storage.FolioDownloadManager
import com.folio.core.storage.FolioDownloadRequest
import com.folio.core.storage.FolioStorageManager
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    @Inject
    lateinit var repositories: ExtensionRepoRepository

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var unifiedSourceManager: UnifiedSourceManager

    @Inject
    lateinit var builtInParserRegistry: BuiltInParserRegistry

    @Inject
    lateinit var parserPluginLoader: ParserPluginLoader

    @Inject
    lateinit var extensionRepoRefreshCoordinator: ExtensionRepoRefreshCoordinator

    @Inject
    lateinit var extensionPackageLoader: ExtensionPackageLoader

    @Inject
    lateinit var networkClient: OkHttpClient

    private var pendingRepo by mutableStateOf<PendingRepoLink?>(null)
    private var setupComplete by mutableStateOf(false)
    private var selectedTheme by mutableStateOf(FolioThemePreset.OBSIDIAN_OLED)
    private var selectedColorMode by mutableStateOf(FolioColorMode.SYSTEM)
    private var selectedGlassDensity by mutableFloatStateOf(0f)
    private var pendingWidgetMediaId by mutableStateOf<Long?>(null)
    var extensionActionStates by mutableStateOf<Map<String, ExtensionActionState>>(emptyMap())
        private set
    private var pendingUninstallPackage by mutableStateOf<String?>(null)
    private val extensionVersions by lazy { getSharedPreferences("folio_installed_extensions", MODE_PRIVATE) }
    private val uninstallLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val packageName = pendingUninstallPackage ?: return@registerForActivityResult
        pendingUninstallPackage = null
        val stillInstalled = isExtensionPackageInstalled(packageName)
        if (result.resultCode == Activity.RESULT_OK || !stillInstalled) {
            extensionVersions.edit { remove(packageName) }
        }
        extensionActionStates = extensionActionStates - packageName
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingRepo = ExtensionRepoLinkParser.parse(intent?.data)
        pendingWidgetMediaId = intent.mediaIdFromWidget()
        setupComplete = FolioSettingsPreferences.setupComplete(this)
        selectedTheme = FolioSettingsPreferences.theme(this)
        selectedColorMode = FolioSettingsPreferences.colorMode(this)
        selectedGlassDensity = FolioSettingsPreferences.glassDensity(this)
        applySecureScreenFlag(FolioSettingsPreferences.screenCaptureProtection(this))
        enableEdgeToEdge()
        setContent {
            val useDarkTheme = isDarkFolioTheme(selectedTheme, isSystemInDarkTheme(), selectedColorMode)
            LaunchedEffect(useDarkTheme) {
                val barStyle = if (useDarkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            FolioTheme(
                preset = selectedTheme,
                colorMode = selectedColorMode,
                glassDensity = selectedGlassDensity,
            ) {
                ReportDrawn()
                FolioAppLockGate {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                            if (setupComplete) {
                                FolioNavigation(
                                    activity = this@MainActivity,
                                    sourceManager = unifiedSourceManager,
                                    builtInParserRegistry = builtInParserRegistry,
                                    libraryRepository = libraryRepository,
                                    extensionRepoRepository = repositories,
                                    extensionRepoRefreshState = extensionRepoRefreshCoordinator.state,
                                    onSyncRepositories = { extensionRepoRefreshCoordinator.refreshEnabledRepositories() },
                                    onImportParserPlugin = ::importParserPlugin,
                                    initialMediaId = pendingWidgetMediaId,
                                    onWidgetMediaConsumed = { pendingWidgetMediaId = null },
                                )
                            } else {
                                FirstRunSetupWizard(
                                    onComplete = ::finishSetup,
                                    onSkip = ::finishSetup,
                                    onSyncStores = { extensionRepoRefreshCoordinator.refreshEnabledRepositories() },
                                    onThemeChanged = ::updateTheme,
                                )
                            }
                        }
                    }
                }
                pendingRepo?.let { repo ->
                    AlertDialog(
                        onDismissRequest = { pendingRepo = null },
                        title = { Text("Add extension repository?") },
                        text = { Text("Add ${repo.url.toUri().host ?: repo.url} to Folio?") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    lifecycleScope.launch { repositories.save(repo.toExtensionRepo()) }
                                    pendingRepo = null
                                },
                            ) {
                                Text("Add")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingRepo = null }) { Text("Cancel") }
                        },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applySecureScreenFlag(FolioSettingsPreferences.screenCaptureProtection(this))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ExtensionRepoLinkParser.parse(intent.data)?.let { pendingRepo = it }
        intent.mediaIdFromWidget()?.let { pendingWidgetMediaId = it }
    }

    fun applySecureScreenFlag(enabled: Boolean) {
        if (enabled) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun isExtensionPackageInstalled(packageName: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0)
        }
    }.isSuccess

    private fun PendingRepoLink.toExtensionRepo(): ExtensionRepo = ExtensionRepo(
        id = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8)
            .fold(0L) { result, byte -> (result shl 8) or (byte.toLong() and 0xff) },
        url = url,
        name = url.toUri().host ?: url,
        type = type,
    )

    private fun finishSetup() {
        selectedTheme = FolioSettingsPreferences.theme(this)
        setupComplete = true
    }

    fun updateTheme(theme: FolioThemePreset) {
        selectedTheme = theme
    }

    fun updateColorMode(colorMode: FolioColorMode) {
        selectedColorMode = colorMode
    }

    fun updateGlassDensity(density: Float) {
        selectedGlassDensity = density.coerceIn(0f, 1f)
    }

    @Suppress("DEPRECATION")
    fun installedExtensionVersionCode(packageName: String): Long? {
        val recorded = extensionVersions.getLong(packageName, -1L).takeIf { it >= 0L }
        val installed = runCatching {
            val info = if (Build.VERSION.SDK_INT >= 33) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                packageManager.getPackageInfo(packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        }.getOrNull()
        return installed ?: recorded?.takeIf { extensionPackageLoader.bindingFor(packageName) != null }
    }

    fun installExtension(candidate: ExtensionCandidate, repository: ExtensionRepo, update: Boolean) {
        val operation = if (update) ExtensionActionState.UPDATING else ExtensionActionState.INSTALLING
        extensionActionStates = extensionActionStates + (candidate.packageName to operation)
        lifecycleScope.launch {
            var artifact: File? = null
            try {
                artifact = withContext(Dispatchers.IO) { downloadExtensionApk(candidate) }
                extensionPackageLoader.installWithPackageInstaller(artifact, repository, candidate)
                extensionVersions.edit { putLong(candidate.packageName, candidate.versionCode) }
                extensionActionStates = extensionActionStates - candidate.packageName
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                extensionActionStates = extensionActionStates + (candidate.packageName to ExtensionActionState.FAILED)
            } finally {
                artifact?.delete()
            }
        }
    }

    fun requestExtensionUninstall(packageName: String) {
        pendingUninstallPackage = packageName
        extensionActionStates = extensionActionStates + (packageName to ExtensionActionState.UNINSTALLING)
        val deleteIntent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null))
            .putExtra(Intent.EXTRA_RETURN_RESULT, true)
        uninstallLauncher.launch(deleteIntent)
    }

    fun downloadMedia(media: MediaItem) {
        lifecycleScope.launch {
            val status = withContext(Dispatchers.IO) {
                try {
                    val manager = FolioDownloadManager(applicationContext)
                    if (FolioStorageManager(applicationContext).currentLayout() == null) {
                        return@withContext "Choose a Folio storage folder before downloading."
                    }
                    val queued = when (media) {
                        is MangaItem -> {
                            if (unifiedSourceManager.isLocalSource(media.sourceId, media.mediaType)) {
                                return@withContext "Local manga is already stored on this device."
                            }
                            val source = unifiedSourceManager.mangaSources(includeAdult = true)
                                .firstOrNull { it.descriptor.id == media.sourceId && it.descriptor.kind != SourceKind.LOCAL }
                                ?: return@withContext "This manga source is not available."
                            val chapters = source.chapters(media)
                            chapters.forEach { chapter ->
                                manager.enqueue(
                                    FolioDownloadRequest(
                                        sourceId = media.sourceId,
                                        sourceName = source.descriptor.name,
                                        seriesTitle = media.title,
                                        fileName = mihonDownloadName(chapter.name, chapter.url, "cbz"),
                                        contentKey = DownloadContentKey.manga(media.id, chapter.id),
                                    ),
                                )
                            }
                            chapters.size
                        }
                        is AnimeItem -> {
                            if (unifiedSourceManager.isLocalSource(media.sourceId, media.mediaType)) {
                                return@withContext "Local video is already stored on this device."
                            }
                            val source = unifiedSourceManager.animeSources().firstOrNull {
                                it.descriptor.id == media.sourceId && it.descriptor.kind != SourceKind.LOCAL
                            }
                                ?: return@withContext "This anime source is not available."
                            val episodes = source.episodes(media)
                            val jobs = episodes.mapNotNull { episode ->
                                val stream = source.streams(media, episode).firstOrNull() ?: return@mapNotNull null
                                if (stream.url.contains(".m3u8", ignoreCase = true) || stream.mimeType?.contains("mpegurl", true) == true) {
                                    return@mapNotNull null
                                }
                                val extension = downloadVideoExtension(stream)
                                manager.enqueue(
                                    FolioDownloadRequest(
                                        sourceId = media.sourceId,
                                        sourceName = source.descriptor.name,
                                        seriesTitle = media.title,
                                        fileName = mihonDownloadName(episode.name, episode.url, extension),
                                        contentKey = DownloadContentKey.anime(media.id, episode.id),
                                    ),
                                )
                                episode
                            }
                            jobs.size
                        }
                    }
                    if (queued == 0) "No downloadable chapters or direct video streams were found." else "Queued $queued downloads."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    "Unable to queue downloads for this series."
                }
            }
            Toast.makeText(this@MainActivity, status, Toast.LENGTH_LONG).show()
        }
    }

    private fun downloadExtensionApk(candidate: ExtensionCandidate): File {
        require(candidate.apkUrl.startsWith("https://", ignoreCase = true)) { "Extension APK downloads require HTTPS." }
        val file = File.createTempFile("folio-extension-", ".apk", cacheDir)
        try {
            networkClient.newCall(Request.Builder().url(candidate.apkUrl).build()).execute().use { response ->
                check(response.isSuccessful) { "Extension download failed with HTTP ${response.code}." }
                val body = requireNotNull(response.body) { "Extension download has no content." }
                check(body.contentLength() in -1L..MAX_EXTENSION_APK_BYTES) { "Extension APK exceeds the 128 MiB limit." }
                body.byteStream().use { input ->
                    file.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= MAX_EXTENSION_APK_BYTES) { "Extension APK exceeds the 128 MiB limit." }
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
            check(file.length() > 0L) { "Extension APK download is empty." }
            return file
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun mihonDownloadName(name: String, url: String, extension: String): String {
        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().trim('.').take(140).ifBlank { "chapter" }
        val hash = MessageDigest.getInstance("MD5").digest(url.toByteArray()).take(3)
            .joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
        return "${safeName}_$hash.$extension"
    }

    private fun downloadVideoExtension(stream: EpisodeStream): String {
        val extension = stream.url.substringBefore('?').substringBefore('#').substringAfterLast('.', "")
            .lowercase(Locale.ROOT)
        return when {
            extension in setOf("mp4", "mkv", "webm") -> extension
            stream.mimeType?.contains("webm", true) == true -> "webm"
            stream.mimeType?.contains("matroska", true) == true -> "mkv"
            else -> "mp4"
        }
    }

    private fun importParserPlugin(uri: android.net.Uri) {
        lifecycleScope.launch {
            val statusMessage = withContext(Dispatchers.IO) {
                try {
                    val displayName = contentResolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }.orEmpty()
                    val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    require(extension == "jar" || extension == "apk") { "Choose a .jar or .apk parser plugin." }
                    val staging = File.createTempFile("folio-parser-import-", ".$extension", cacheDir)
                    try {
                        val digest = MessageDigest.getInstance("SHA-256")
                        var totalBytes = 0L
                        requireNotNull(contentResolver.openInputStream(uri)) { "Unable to open parser plugin." }.use { input ->
                            staging.outputStream().buffered().use { output ->
                                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    totalBytes += count
                                    check(totalBytes <= MAX_EXTENSION_APK_BYTES) { "Parser plugin exceeds the 128 MiB limit." }
                                    digest.update(buffer, 0, count)
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                        val sha256 = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
                        val artifact = parserPluginLoader.installVerified(staging.inputStream(), sha256, extension)
                        parserPluginLoader.loadInstalled(artifact)
                        "Parser plugin imported."
                    } finally {
                        staging.delete()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    error.message ?: "Parser plugin import failed."
                }
            }
            Toast.makeText(this@MainActivity, statusMessage, Toast.LENGTH_LONG).show()
        }
    }

    private fun Intent?.mediaIdFromWidget(): Long? = takeIf { it?.action == FolioWidgetResumeIntent.ACTION }
        ?.getLongExtra(FolioWidgetResumeIntent.EXTRA_MEDIA_ID, -1L)
        ?.takeIf { it > 0L }

    private companion object {
        const val MAX_EXTENSION_APK_BYTES = 128L * 1024 * 1024
    }
}
