package com.folio.source.bridge

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.Parcelable
import android.app.PendingIntent
import dalvik.system.DexClassLoader
import dev.mihon.injekt.patchInjekt
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.folio.core.domain.model.ExtensionRepo
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory

object FolioExtensionRuntime {
    fun initialize(client: okhttp3.OkHttpClient) {
        eu.kanade.tachiyomi.network.ExtensionNetworkClient.client = client
        patchInjekt()
    }
}

data class ExtensionOriginBinding(val packageName: String, val repositoryUrl: String, val signingKeyFingerprint: String)

object ExtensionOriginPolicy {
    fun canUpdate(installed: ExtensionOriginBinding, candidate: ExtensionCandidate, signerFingerprint: String): Boolean =
        installed.packageName == candidate.packageName &&
            installed.repositoryUrl == candidate.repositoryUrl &&
            sameFingerprint(installed.signingKeyFingerprint, signerFingerprint) &&
            sameFingerprint(candidate.signingKeyFingerprint.orEmpty(), signerFingerprint)

    private fun sameFingerprint(first: String, second: String): Boolean {
        val normalizedFirst = first.trim().lowercase(Locale.ROOT)
        val normalizedSecond = second.trim().lowercase(Locale.ROOT)
        return normalizedFirst.matches(Regex("[a-f0-9]{64}")) && normalizedSecond.matches(Regex("[a-f0-9]{64}")) &&
            MessageDigest.isEqual(normalizedFirst.toByteArray(Charsets.US_ASCII), normalizedSecond.toByteArray(Charsets.US_ASCII))
    }
}

@Singleton
class ExtensionPackageLoader @Inject constructor(@ApplicationContext private val context: Context) {
    private val originPreferences = context.getSharedPreferences("folio_extension_origins", Context.MODE_PRIVATE)

    fun bindingFor(packageName: String): ExtensionOriginBinding? {
        if (!isValidPackageName(packageName)) return null
        val repositoryUrl = originPreferences.getString("$packageName.repository", null) ?: return null
        val fingerprint = originPreferences.getString("$packageName.fingerprint", null) ?: return null
        if (!fingerprint.matches(Regex("[a-fA-F0-9]{64}"))) return null
        return ExtensionOriginBinding(packageName, repositoryUrl, fingerprint.lowercase(Locale.ROOT))
    }

    fun verifyAndStore(
        apk: File,
        repository: ExtensionRepo,
        persistBinding: Boolean = true,
    ): Pair<File, ExtensionOriginBinding> {
        require(apk.extension.equals("apk", true) && apk.isFile)
        val trustedKey = requireNotNull(repository.signingKeyFingerprint)
            .trim()
            .lowercase(Locale.ROOT)
            .also { require(it.matches(Regex("[a-f0-9]{64}"))) { "Store signing key must be a SHA-256 fingerprint" } }
        val stagingDirectory = File(context.filesDir, "private_extensions/.staging").apply { check(mkdirs() || isDirectory) }
        val staged = File.createTempFile("extension-", ".apk", stagingDirectory)
        return try {
            apk.inputStream().use { input -> staged.outputStream().use { output -> input.copyTo(output) } }
            val info = if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageArchiveInfo(staged.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(staged.absolutePath, PackageManager.GET_SIGNATURES)
            } ?: error("APK package metadata is invalid")
            val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else legacySignatures(info)
            val signer = requireNotNull(signatures?.singleOrNull()) { "APK must have exactly one signing certificate" }
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(MessageDigest.isEqual(trustedKey.toByteArray(Charsets.US_ASCII), fingerprint.toByteArray(Charsets.US_ASCII))) {
                "APK signer does not match its repository"
            }

            val packageName = requireNotNull(info.packageName) { "APK package name is missing" }
            val directory = privateExtensionDirectory(packageName)
            val artifactHash = sha256(staged)
            val target = File(directory, "${info.longVersionCodeCompat()}-${fingerprint.take(12)}-${artifactHash.take(12)}.apk")
            check(staged.setReadOnly() && !staged.canWrite()) { "Unable to mark private extension read-only" }
            if (target.exists()) {
                check(!target.canWrite()) { "Existing private extension is writable" }
                staged.delete()
            } else {
                check(staged.renameTo(target)) { "Unable to publish private extension" }
            }
            val binding = ExtensionOriginBinding(info.packageName, repository.url, fingerprint)
            if (persistBinding) saveBinding(binding)
            target to binding
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
    }

    fun loadPrivateClass(apk: File, className: String): Class<*> {
        require(apk.isFile && apk.extension.lowercase(Locale.ROOT) in setOf("apk", "dex") && !apk.canWrite()) {
            "Private extension must be an APK or DEX and read-only before class loading"
        }
        val optimization = File(context.codeCacheDir, "private-extensions").apply { mkdirs() }
        return DexClassLoader(apk.absolutePath, optimization.path, null, context.classLoader).loadClass(className)
    }

    fun storeDex(packageName: String, dex: File, expectedSha256: String): File {
        require(isValidPackageName(packageName) && dex.extension.equals("dex", true) && dex.isFile)
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Expected a SHA-256 hex digest" }
        check(MessageDigest.isEqual(sha256(dex).toByteArray(Charsets.US_ASCII), expectedSha256.lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII))) {
            "Private DEX SHA-256 mismatch"
        }
        val directory = privateExtensionDirectory(packageName)
        val target = File(directory, "${expectedSha256.lowercase(Locale.ROOT)}.dex")
        val temporary = File.createTempFile("extension-", ".dex", directory)
        try {
            dex.inputStream().use { input -> temporary.outputStream().use { output -> input.copyTo(output) } }
            check(MessageDigest.isEqual(sha256(temporary).toByteArray(Charsets.US_ASCII), expectedSha256.lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII))) {
                "Private DEX changed while copying"
            }
            check(temporary.setReadOnly() && !temporary.canWrite()) { "Unable to mark private DEX read-only" }
            if (target.exists()) {
                temporary.delete()
                check(!target.canWrite()) { "Existing private DEX is writable" }
                return target
            }
            check(temporary.renameTo(target)) { temporary.delete(); "Unable to publish private DEX" }
            return target
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    fun loadNativeLibrary(library: File, expectedSha256: String): File {
        require(library.extension.equals("so", true) && library.isFile)
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Expected a SHA-256 hex digest" }
        check(MessageDigest.isEqual(sha256(library).toByteArray(Charsets.US_ASCII), expectedSha256.lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII))) {
            "Native library SHA-256 mismatch"
        }
        val directory = File(context.filesDir, "private_extensions/native").apply { check(mkdirs() || isDirectory) }
        val target = File(directory, "lib${expectedSha256.lowercase(Locale.ROOT)}.so")
        if (!target.exists()) {
            val temporary = File.createTempFile("library-", ".so", directory)
            try {
                library.inputStream().use { input -> temporary.outputStream().use { output -> input.copyTo(output) } }
                check(MessageDigest.isEqual(sha256(temporary).toByteArray(Charsets.US_ASCII), expectedSha256.lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII))) {
                    "Native library changed while copying"
                }
                check(temporary.setReadOnly() && !temporary.canWrite()) { "Unable to mark unpacked native library read-only" }
                check(temporary.renameTo(target)) { temporary.delete(); "Unable to publish native library" }
            } catch (error: Exception) {
                temporary.delete()
                throw error
            }
        }
        check(!target.canWrite()) { "Native library must be read-only before loading" }
        System.load(target.absolutePath)
        return target
    }

    fun loadInstalledClass(packageName: String, className: String): Class<*> {
        context.packageManager.getPackageInfo(packageName, 0)
        val extensionContext = context.createPackageContext(packageName, Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY)
        return extensionContext.classLoader.loadClass(className)
    }

    suspend fun installWithPackageInstaller(
        apk: File,
        repository: ExtensionRepo,
        candidate: ExtensionCandidate,
        installedBinding: ExtensionOriginBinding? = null,
    ): ExtensionOriginBinding = withContext(Dispatchers.IO) {
        val (verifiedApk, binding) = verifyAndStore(apk, repository, persistBinding = false)
        check(candidate.packageName == binding.packageName && candidate.repositoryUrl == repository.url) {
            "APK candidate does not belong to the selected extension store"
        }
        val priorBinding = installedBinding ?: bindingFor(binding.packageName)
        if (priorBinding != null) {
            check(ExtensionOriginPolicy.canUpdate(priorBinding, candidate, binding.signingKeyFingerprint)) {
                "An installed extension can only update from its original signing key and store"
            }
        } else {
            check(!isPackageInstalled(binding.packageName)) {
                "Installed extension has no saved origin; remove it before registering a trusted update source"
            }
            check(candidate.signingKeyFingerprint?.let { ExtensionOriginPolicy.canUpdate(binding, candidate, it) } == true) {
                "APK candidate signing key does not match the repository"
            }
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(binding.packageName)
        }
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        val action = "${context.packageName}.extension-install.$sessionId"
        val filter = IntentFilter(action)

        suspendCancellableCoroutine { continuation ->
            var registered = false
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                        PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                            val confirmation = intent.installConfirmationIntent()
                            if (confirmation != null) {
                                confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(confirmation)
                            } else if (continuation.isActive) {
                                continuation.resumeWithException(IllegalStateException("Package Installer did not provide a confirmation screen"))
                            }
                        }
                        PackageInstaller.STATUS_SUCCESS -> finish {
                            try {
                                saveBinding(binding)
                                continuation.resume(binding)
                            } catch (error: Exception) {
                                continuation.resumeWithException(error)
                            }
                        }
                        else -> {
                            val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                            finish { continuation.resumeWithException(IllegalStateException("Package Installer failed: $message")) }
                        }
                    }
                }

                private fun finish(complete: () -> Unit) {
                    if (!continuation.isActive) return
                    if (registered) runCatching { context.unregisterReceiver(this) }
                    registered = false
                    session.close()
                    complete()
                }
            }
            try {
                registerInstallerReceiver(receiver, filter)
                registered = true
                continuation.invokeOnCancellation {
                    if (registered) runCatching { context.unregisterReceiver(receiver) }
                    runCatching { session.close() }
                    runCatching { installer.abandonSession(sessionId) }
                }
                session.openWrite("base.apk", 0, verifiedApk.length()).use { output ->
                    verifiedApk.inputStream().use { input -> input.copyTo(output) }
                    session.fsync(output)
                }
                val callback = Intent(action).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(context, sessionId, callback, flags)
                session.commit(pending.intentSender)
            } catch (error: Exception) {
                if (registered) runCatching { context.unregisterReceiver(receiver) }
                runCatching { session.close() }
                runCatching { installer.abandonSession(sessionId) }
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
    }

    fun instantiateSources(apk: File, factoryClassName: String): List<Source> {
        val factory = loadPrivateClass(apk, factoryClassName).getDeclaredConstructor().newInstance()
        return (factory as? SourceFactory)?.createSources()
            ?: error("Extension factory does not implement SourceFactory")
    }

    fun instantiateAnimeSources(apk: File, factoryClassName: String): List<AnimeSource> {
        val factory = loadPrivateClass(apk, factoryClassName).getDeclaredConstructor().newInstance()
        return (factory as? AnimeSourceFactory)?.createSources()
            ?: error("Extension factory does not implement AnimeSourceFactory")
    }

    fun discoverSources(apk: File, factoryClassName: String, manager: UnifiedSourceManager): List<Source> =
        instantiateSources(apk, factoryClassName).also { sources -> sources.forEach { manager.register(it) } }

    fun discoverAnimeSources(apk: File, factoryClassName: String, manager: UnifiedSourceManager): List<AnimeSource> =
        instantiateAnimeSources(apk, factoryClassName).also { sources -> sources.forEach { manager.register(it) } }

    fun discoverInstalledSources(packageName: String, factoryClassName: String, manager: UnifiedSourceManager): List<Source> {
        val factory = loadInstalledClass(packageName, factoryClassName).getDeclaredConstructor().newInstance()
        val sources = (factory as? SourceFactory)?.createSources() ?: error("Extension factory does not implement SourceFactory")
        sources.forEach { manager.register(it) }
        return sources
    }

    fun discoverInstalledAnimeSources(packageName: String, factoryClassName: String, manager: UnifiedSourceManager): List<AnimeSource> {
        val factory = loadInstalledClass(packageName, factoryClassName).getDeclaredConstructor().newInstance()
        val sources = (factory as? AnimeSourceFactory)?.createSources() ?: error("Extension factory does not implement AnimeSourceFactory")
        sources.forEach { manager.register(it) }
        return sources
    }

    private fun android.content.pm.PackageInfo.longVersionCodeCompat(): Long =
        if (Build.VERSION.SDK_INT >= 28) longVersionCode else legacyVersionCode()

    @Suppress("DEPRECATION")
    private fun Intent.installConfirmationIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        else getParcelableExtra<Parcelable>(Intent.EXTRA_INTENT) as? Intent

    private fun registerInstallerReceiver(receiver: BroadcastReceiver, filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerInstallerReceiverLegacy(receiver, filter)
    }

    @Suppress("DEPRECATION")
    private fun registerInstallerReceiverLegacy(receiver: BroadcastReceiver, filter: IntentFilter) {
        context.registerReceiver(receiver, filter)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun saveBinding(binding: ExtensionOriginBinding) {
        require(isValidPackageName(binding.packageName))
        require(binding.signingKeyFingerprint.matches(Regex("[a-fA-F0-9]{64}")))
        check(
            originPreferences.edit()
                .putString("${binding.packageName}.repository", binding.repositoryUrl)
                .putString("${binding.packageName}.fingerprint", binding.signingKeyFingerprint.lowercase(Locale.ROOT))
                .commit(),
        ) { "Unable to persist extension origin binding" }
    }

    private fun isValidPackageName(packageName: String): Boolean =
        PACKAGE_NAME_REGEX.matches(packageName)

    private fun privateExtensionDirectory(packageName: String): File {
        require(isValidPackageName(packageName)) { "Invalid extension package name: $packageName" }
        val root = File(context.filesDir, "private_extensions").apply { check(mkdirs() || isDirectory) }.canonicalFile
        val directory = File(root, packageName).canonicalFile
        check(directory.parentFile == root) { "Extension directory escapes private_extensions" }
        return directory.apply { check(mkdirs() || isDirectory) }
    }

    private companion object {
        val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    }

    private fun isPackageInstalled(packageName: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(packageName, 0)
    }.isSuccess

    @Suppress("DEPRECATION")
    private fun legacySignatures(info: android.content.pm.PackageInfo) = info.signatures

    @Suppress("DEPRECATION")
    private fun android.content.pm.PackageInfo.legacyVersionCode() = versionCode.toLong()
}

data class PendingRepoLink(val url: String, val type: com.folio.core.domain.model.ExtensionRepoType)

object ExtensionRepoLinkParser {
    fun parse(uri: android.net.Uri?): PendingRepoLink? {
        if (uri == null || uri.scheme !in setOf("tachiyomi", "aniyomi")) return null
        if (uri.host != "add-repo" && !uri.path.orEmpty().startsWith("/add-repo")) return null
        val url = uri.getQueryParameter("url") ?: uri.getQueryParameter("repo")
            ?: uri.pathSegments.lastOrNull()?.takeIf { '.' in it }
            ?: return null
        if (!url.startsWith("https://")) return null
        val type = if (uri.scheme == "aniyomi") com.folio.core.domain.model.ExtensionRepoType.ANIME_ANIYOMI
        else com.folio.core.domain.model.ExtensionRepoType.MANGA_MIHON
        return PendingRepoLink(url, type)
    }

}
