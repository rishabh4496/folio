package com.folio.feature.reader.models

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** Installs verified ncnn model pairs on demand under a caller-provided app-private directory. */
class ReaderAiModelManager(
    private val privateModelDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val installMutex = Mutex()

    suspend fun resolve(
        modelName: String,
        expectedParamSha256: String,
        expectedBinSha256: String,
    ): ReaderModelStatus = withContext(ioDispatcher) {
        val request = validateRequest(modelName, expectedParamSha256, expectedBinSha256)
            ?: return@withContext invalidRequest(modelName, expectedParamSha256, expectedBinSha256)
        installMutex.lock()
        try {
            resolveValidated(request)
        } finally {
            installMutex.unlock()
        }
    }

    suspend fun install(
        modelName: String,
        expectedParamSha256: String,
        expectedBinSha256: String,
        paramStreamFactory: suspend () -> InputStream,
        binStreamFactory: suspend () -> InputStream,
    ): ReaderModelStatus = withContext(ioDispatcher) {
        val request = validateRequest(modelName, expectedParamSha256, expectedBinSha256)
            ?: return@withContext invalidRequest(modelName, expectedParamSha256, expectedBinSha256)
        installMutex.lock()
        try {
            when (val existing = resolveValidated(request)) {
                is ReaderModelStatus.Ready -> return@withContext existing
                is ReaderModelStatus.Fallback -> Unit
            }

            val rootDirectory = request.modelDirectory.parentFile
            if (rootDirectory == null || (!rootDirectory.exists() && !rootDirectory.mkdirs()) || !rootDirectory.isDirectory) {
                return@withContext ReaderModelStatus.Fallback(ReaderModelFallbackReason.STORAGE_UNAVAILABLE)
            }

            val temporaryDirectory = try {
                Files.createTempDirectory(rootDirectory.toPath(), ".${request.normalizedName}.partial.").toFile()
            } catch (_: IOException) {
                return@withContext ReaderModelStatus.Fallback(ReaderModelFallbackReason.STORAGE_UNAVAILABLE)
            } catch (_: SecurityException) {
                return@withContext ReaderModelStatus.Fallback(ReaderModelFallbackReason.STORAGE_UNAVAILABLE)
            }

            try {
                val temporaryParamFile = File(temporaryDirectory, "${request.normalizedName}.param")
                val temporaryBinFile = File(temporaryDirectory, "${request.normalizedName}.bin")
                val actualParamSha256 = copyAndHash(paramStreamFactory, temporaryParamFile)
                val actualBinSha256 = copyAndHash(binStreamFactory, temporaryBinFile)
                if (!actualParamSha256.equals(request.expectedParamSha256, ignoreCase = true) ||
                    !actualBinSha256.equals(request.expectedBinSha256, ignoreCase = true)
                ) {
                    return@withContext ReaderModelStatus.Fallback(ReaderModelFallbackReason.SHA256_MISMATCH)
                }

                if (request.modelDirectory.exists() && !request.modelDirectory.deleteRecursively()) {
                    return@withContext ReaderModelStatus.Fallback(ReaderModelFallbackReason.STORAGE_UNAVAILABLE)
                }
                Files.move(
                    temporaryDirectory.toPath(),
                    request.modelDirectory.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                )
                ReaderModelStatus.Ready(request.paramFile, request.binFile, installedNow = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.INSTALL_FAILED)
            } catch (_: SecurityException) {
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.INSTALL_FAILED)
            } catch (_: Exception) {
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.INSTALL_FAILED)
            } finally {
                if (temporaryDirectory.exists()) temporaryDirectory.deleteRecursively()
            }
        } finally {
            installMutex.unlock()
        }
    }

    private fun resolveValidated(request: ValidatedRequest): ReaderModelStatus {
        if (!request.modelDirectory.isDirectory) {
            return ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_NOT_INSTALLED)
        }
        if (!request.paramFile.isFile || !request.binFile.isFile) {
            return ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_PAIR_INCOMPLETE)
        }

        return try {
            val paramMatches = request.paramFile.sha256().equals(request.expectedParamSha256, ignoreCase = true)
            val binMatches = request.binFile.sha256().equals(request.expectedBinSha256, ignoreCase = true)
            if (paramMatches && binMatches) {
                ReaderModelStatus.Ready(request.paramFile, request.binFile, installedNow = false)
            } else {
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.SHA256_MISMATCH)
            }
        } catch (_: IOException) {
            ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_UNREADABLE)
        } catch (_: SecurityException) {
            ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_UNREADABLE)
        } catch (_: Exception) {
            ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_UNREADABLE)
        }
    }

    private suspend fun copyAndHash(streamFactory: suspend () -> InputStream, destination: File): String {
        val digest = MessageDigest.getInstance(SHA_256_ALGORITHM)
        streamFactory().use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                val coroutineContext = currentCoroutineContext()
                while (true) {
                    coroutineContext.ensureActive()
                    val readCount = input.read(buffer)
                    if (readCount < 0) break
                    if (readCount == 0) continue
                    output.write(buffer, 0, readCount)
                    digest.update(buffer, 0, readCount)
                }
                output.fd.sync()
            }
        }
        return digest.digest().toHex()
    }

    private fun validateRequest(
        modelName: String,
        expectedParamSha256: String,
        expectedBinSha256: String,
    ): ValidatedRequest? {
        val normalizedName = modelName.lowercase()
        if (!SAFE_MODEL_NAME.matches(normalizedName) || normalizedName.endsWith(".so")) return null
        if (!SHA_256_HEX.matches(expectedParamSha256) || !SHA_256_HEX.matches(expectedBinSha256)) return null

        return try {
            val rootDirectory = privateModelDirectory.canonicalFile
            val directoryName = "$normalizedName-${expectedParamSha256.lowercase()}-${expectedBinSha256.lowercase()}"
            val expectedModelDirectory = File(rootDirectory, directoryName)
            val modelDirectory = expectedModelDirectory.canonicalFile
            if (modelDirectory.parentFile != rootDirectory || modelDirectory.name != directoryName) {
                null
            } else {
                val expectedParamFile = File(modelDirectory, "$normalizedName.param")
                val expectedBinFile = File(modelDirectory, "$normalizedName.bin")
                val paramFile = expectedParamFile.canonicalFile
                val binFile = expectedBinFile.canonicalFile
                if (paramFile.parentFile != modelDirectory || paramFile.name != expectedParamFile.name ||
                    binFile.parentFile != modelDirectory || binFile.name != expectedBinFile.name
                ) {
                    null
                } else {
                    ValidatedRequest(
                        modelDirectory = modelDirectory,
                        paramFile = paramFile,
                        binFile = binFile,
                        normalizedName = normalizedName,
                        expectedParamSha256 = expectedParamSha256.lowercase(),
                        expectedBinSha256 = expectedBinSha256.lowercase(),
                    )
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun invalidRequest(
        modelName: String,
        expectedParamSha256: String,
        expectedBinSha256: String,
    ): ReaderModelStatus.Fallback = when {
        !SAFE_MODEL_NAME.matches(modelName.lowercase()) || modelName.lowercase().endsWith(".so") ->
            ReaderModelStatus.Fallback(ReaderModelFallbackReason.INVALID_MODEL_NAME)
        !SHA_256_HEX.matches(expectedParamSha256) || !SHA_256_HEX.matches(expectedBinSha256) ->
            ReaderModelStatus.Fallback(ReaderModelFallbackReason.INVALID_SHA256)
        else -> ReaderModelStatus.Fallback(ReaderModelFallbackReason.INVALID_MODEL_NAME)
    }

    private data class ValidatedRequest(
        val modelDirectory: File,
        val paramFile: File,
        val binFile: File,
        val normalizedName: String,
        val expectedParamSha256: String,
        val expectedBinSha256: String,
    )

    private companion object {
        val SAFE_MODEL_NAME = Regex("^(cugan|realesrgan|real-esrgan)(?:[-_][a-z0-9]+)*$")
        val SHA_256_HEX = Regex("^[a-fA-F0-9]{64}$")
        const val SHA_256_ALGORITHM = "SHA-256"
        const val COPY_BUFFER_BYTES = 64 * 1024
    }
}

sealed interface ReaderModelStatus {
    data class Ready(
        val paramFile: File,
        val binFile: File,
        val installedNow: Boolean,
    ) : ReaderModelStatus

    data class Fallback(val reason: ReaderModelFallbackReason) : ReaderModelStatus
}

enum class ReaderModelFallbackReason {
    INVALID_MODEL_NAME,
    INVALID_SHA256,
    MODEL_NOT_INSTALLED,
    MODEL_PAIR_INCOMPLETE,
    SHA256_MISMATCH,
    MODEL_UNREADABLE,
    STORAGE_UNAVAILABLE,
    INSTALL_FAILED,
}

private fun File.sha256(): String = FileInputStream(this).use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val readCount = input.read(buffer)
        if (readCount < 0) break
        if (readCount > 0) digest.update(buffer, 0, readCount)
    }
    digest.digest().toHex()
}

private fun ByteArray.toHex(): String = joinToString(separator = "") { byte ->
    (byte.toInt() and 0xff).toString(16).padStart(2, '0')
}
