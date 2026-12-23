package com.folio.feature.reader.models

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderAiModelManagerTest {
    @Test
    fun installsVerifiedPairAsOnePublishedDirectory() = runBlocking {
        val directory = Files.createTempDirectory("folio-reader-model").toFile()
        val param = "ncnn param payload".toByteArray()
        val bin = "ncnn binary payload".toByteArray()
        try {
            val manager = ReaderAiModelManager(directory)
            val installed = manager.install("cugan-x2", sha256(param), sha256(bin),
                { ByteArrayInputStream(param) }, { ByteArrayInputStream(bin) })

            assertTrue(installed is ReaderModelStatus.Ready)
            val ready = installed as ReaderModelStatus.Ready
            assertTrue(ready.installedNow)
            assertEquals("cugan-x2.param", ready.paramFile.name)
            assertEquals("cugan-x2.bin", ready.binFile.name)
            assertEquals(ready.paramFile.parentFile, ready.binFile.parentFile)
            assertArrayEquals(param, ready.paramFile.readBytes())
            assertArrayEquals(bin, ready.binFile.readBytes())
            assertEquals(1, directory.listFiles().orEmpty().size)

            val resolved = manager.resolve("cugan-x2", sha256(param), sha256(bin))
            assertEquals(ReaderModelStatus.Ready(ready.paramFile, ready.binFile, installedNow = false), resolved)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun invalidOrMissingPairReturnsExplicitFallbackStatus() = runBlocking {
        val directory = Files.createTempDirectory("folio-reader-model-fallback").toFile()
        val digest = "0".repeat(SHA_256_HEX_LENGTH)
        try {
            val manager = ReaderAiModelManager(directory)
            assertEquals(
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.INVALID_MODEL_NAME),
                manager.install("../cugan", digest, digest,
                    { ByteArrayInputStream(byteArrayOf(1)) }, { ByteArrayInputStream(byteArrayOf(2)) }),
            )
            assertEquals(
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.INVALID_MODEL_NAME),
                manager.install("cugan.so", digest, digest,
                    { ByteArrayInputStream(byteArrayOf(1)) }, { ByteArrayInputStream(byteArrayOf(2)) }),
            )
            assertEquals(
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.INVALID_SHA256),
                manager.resolve("cugan-x2", "bad-digest", digest),
            )
            assertEquals(
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_NOT_INSTALLED),
                manager.resolve("cugan-x2", digest, digest),
            )
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun checksumMismatchDoesNotPublishEitherPairFile() = runBlocking {
        val directory = Files.createTempDirectory("folio-reader-model-mismatch").toFile()
        val param = "valid param".toByteArray()
        val invalidBin = "wrong binary".toByteArray()
        try {
            val result = ReaderAiModelManager(directory).install(
                "realesrgan-x4",
                sha256(param),
                "0".repeat(SHA_256_HEX_LENGTH),
                { ByteArrayInputStream(param) },
                { ByteArrayInputStream(invalidBin) },
            )

            assertEquals(ReaderModelStatus.Fallback(ReaderModelFallbackReason.SHA256_MISMATCH), result)
            assertTrue(directory.listFiles().orEmpty().isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun resolveRejectsIncompleteOrTamperedInstalledPair() = runBlocking {
        val directory = Files.createTempDirectory("folio-reader-model-tampered").toFile()
        val param = "verified param".toByteArray()
        val bin = "verified bin".toByteArray()
        val paramDigest = sha256(param)
        val binDigest = sha256(bin)
        try {
            val manager = ReaderAiModelManager(directory)
            val installed = manager.install("cugan-x2", paramDigest, binDigest,
                { ByteArrayInputStream(param) }, { ByteArrayInputStream(bin) }) as ReaderModelStatus.Ready
            assertTrue(installed.binFile.delete())
            assertEquals(
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.MODEL_PAIR_INCOMPLETE),
                manager.resolve("cugan-x2", paramDigest, binDigest),
            )

            installed.binFile.writeBytes("modified bin".toByteArray())
            assertEquals(
                ReaderModelStatus.Fallback(ReaderModelFallbackReason.SHA256_MISMATCH),
                manager.resolve("cugan-x2", paramDigest, binDigest),
            )
            assertFalse(installed.paramFile.readBytes().isEmpty())
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private companion object {
        const val SHA_256_HEX_LENGTH = 64
    }
}
