package com.folio.source.parsers

import dalvik.system.DexClassLoader
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koitharu.kotatsu.parsers.ParsersBundle
import org.koitharu.kotatsu.parsers.core.ParsersBundleImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
@OptIn(org.koitharu.kotatsu.parsers.DirectParsersAccess::class)
class ParserBundleProvider @Inject constructor() {
    private val active = AtomicReference<ParsersBundle>(ParsersBundleImpl)

    val current: ParsersBundle get() = active.get()

    fun install(bundle: ParsersBundle) {
        require(bundle.apiVersion == ParsersBundleImpl.apiVersion) { "Parser plugin API version does not match Folio" }
        active.updateAndGet { current -> if (bundle.version >= current.version) bundle else current }
    }
}

@Singleton
class ParserPluginLoader @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val client: OkHttpClient,
    private val bundles: ParserBundleProvider,
    private val videoSources: BuiltInVideoRegistry,
) {
    suspend fun download(url: String, sha256: String): File = withContext(Dispatchers.IO) {
        require(url.startsWith("https://")) { "Parser plugins must use HTTPS" }
        require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Expected a SHA-256 hex digest" }
        val request = Request.Builder().url(url).build()
        val httpsClient = client.newBuilder().followSslRedirects(false).build()
        httpsClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "Parser download failed with HTTP ${response.code}" }
            val body = requireNotNull(response.body) { "Parser download has no body" }
            val extension = when {
                url.substringBefore('?').endsWith(".apk", true) -> "apk"
                url.substringBefore('?').endsWith(".jar", true) -> "jar"
                else -> error("Parser plugin URL must end in .jar or .apk")
            }
            installVerified(body.byteStream(), sha256, extension)
        }
    }

    fun installVerified(input: InputStream, sha256: String, extension: String): File {
        require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Expected a SHA-256 hex digest" }
        require(extension == "jar" || extension == "apk")
        val directory = File(context.filesDir, "parser_plugins").apply { check(mkdirs() || isDirectory) }
        val temporary = File.createTempFile("parser-", ".tmp", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            input.use { source -> temporary.outputStream().buffered().use { target ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    totalBytes += count
                    check(totalBytes <= MAX_PLUGIN_BYTES) { "Parser plugin exceeds the 128 MiB limit" }
                    digest.update(buffer, 0, count)
                    target.write(buffer, 0, count)
                }
            } }
            check(MessageDigest.isEqual(digest.digest(), sha256.hexBytes())) { "Parser plugin SHA-256 mismatch" }
            val artifact = File(directory, "${sha256.lowercase()}.$extension")
            check(temporary.setReadOnly() && !temporary.canWrite()) { "Unable to mark parser plugin read-only" }
            if (artifact.exists()) {
                check(!artifact.canWrite()) { "Existing parser plugin is writable" }
                temporary.delete()
                return artifact
            }
            check(temporary.renameTo(artifact)) { "Unable to publish parser plugin" }
            return artifact
        } catch (error: Exception) {
            temporary.delete()
            throw error
        }
    }

    fun load(artifact: File): ParsersBundle {
        requireStoredArtifact(artifact)
        require(!artifact.canWrite()) { "Parser plugin must be read-only before loading" }
        verifyStoredArtifactDigest(artifact)
        requireDexArtifact(artifact)
        val loader = ParserDexClassLoader(artifact.absolutePath, File(context.codeCacheDir, "parser-dex").apply { mkdirs() }.path, context.classLoader)
        val type = loader.findPluginClass("org.koitharu.kotatsu.parsers.core.ParsersBundleImpl")
        val bundle = (type.getField("INSTANCE").get(null) as? ParsersBundle)
            ?: error("Parser plugin does not expose a compatible ParsersBundle")
        bundles.install(bundle)
        return bundle
    }

    fun loadInstalled(artifact: File) {
        load(artifact)
    }

    fun loadVideoPlugin(artifact: File, entryClassName: String): List<BuiltInVideoParser> {
        requireStoredArtifact(artifact)
        require(!artifact.canWrite()) { "Parser plugin must be read-only before loading" }
        verifyStoredArtifactDigest(artifact)
        requireDexArtifact(artifact)
        val loader = ParserDexClassLoader(artifact.absolutePath, File(context.codeCacheDir, "parser-dex").apply { mkdirs() }.path, context.classLoader)
        val type = loader.findPluginClass(entryClassName)
        val plugin = type.getDeclaredConstructor().newInstance() as? FolioVideoParserPlugin
            ?: error("Video plugin entry point must implement FolioVideoParserPlugin")
        return plugin.sources().also(videoSources::install)
    }

    private class ParserDexClassLoader(path: String, optimizedDirectory: String, parent: ClassLoader) :
        DexClassLoader(path, optimizedDirectory, null, parent) {
        fun findPluginClass(name: String): Class<*> = findClass(name)
    }

    private companion object {
        const val MAX_PLUGIN_BYTES = 128L * 1024 * 1024
    }

    private fun requireStoredArtifact(artifact: File) {
        val pluginDirectory = File(context.filesDir, "parser_plugins").canonicalFile
        require(artifact.isFile && artifact.extension in setOf("jar", "apk"))
        require(artifact.length() in 1L..MAX_PLUGIN_BYTES) { "Parser plugin must be between 1 byte and 128 MiB" }
        require(artifact.canonicalFile.parentFile == pluginDirectory) { "Parser plugin is outside Folio's private directory" }
    }

    private fun requireDexArtifact(artifact: File) {
        ZipFile(artifact).use { zip ->
            require(zip.getEntry("classes.dex") != null) { "Parser archive must contain DEX bytecode" }
        }
    }

    private fun verifyStoredArtifactDigest(artifact: File) {
        val expectedSha256 = artifact.nameWithoutExtension
        require(expectedSha256.matches(Regex("[a-fA-F0-9]{64}"))) { "Parser plugin filename must contain its SHA-256 digest" }
        val digest = MessageDigest.getInstance("SHA-256")
        artifact.inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        check(MessageDigest.isEqual(digest.digest(), expectedSha256.hexBytes())) { "Parser plugin SHA-256 mismatch" }
    }
}

interface FolioVideoParserPlugin {
    fun sources(): List<BuiltInVideoParser>
}

private fun String.hexBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
