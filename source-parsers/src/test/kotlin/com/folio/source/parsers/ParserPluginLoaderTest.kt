package com.folio.source.parsers

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ParserPluginLoaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun installVerifiesHashAndMakesArtifactReadOnly() {
        val bytes = "signed parser bundle".toByteArray()
        val hash = bytes.sha256()
        val loader = ParserPluginLoader(context, OkHttpClient(), ParserBundleProvider(), BuiltInVideoRegistry())

        val artifact = loader.installVerified(ByteArrayInputStream(bytes), hash, "jar")

        assertArrayEquals(bytes, artifact.readBytes())
        assertFalse("Installed plugin must be read-only before loading", artifact.canWrite())
        artifact.setWritable(true)
        artifact.delete()
    }

    @Test
    fun rejectsHashMismatchBeforePublishingArtifact() {
        val loader = ParserPluginLoader(context, OkHttpClient(), ParserBundleProvider(), BuiltInVideoRegistry())

        assertThrows(IllegalStateException::class.java) {
            loader.installVerified(ByteArrayInputStream("wrong bytes".toByteArray()), "0".repeat(64), "apk")
        }
        assertFalse(File(context.filesDir, "parser_plugins/${"0".repeat(64)}.apk").exists())
    }

    @Test
    fun loadRevalidatesStoredSha256BeforeLoadingDex() {
        val bytes = "verified parser bundle".toByteArray()
        val loader = ParserPluginLoader(context, OkHttpClient(), ParserBundleProvider(), BuiltInVideoRegistry())
        val artifact = loader.installVerified(ByteArrayInputStream(bytes), bytes.sha256(), "jar")

        try {
            assertTrue(artifact.setWritable(true))
            artifact.writeBytes("tampered parser bundle".toByteArray())
            assertTrue(artifact.setReadOnly())

            val error = assertThrows(IllegalStateException::class.java) { loader.load(artifact) }
            assertEquals("Parser plugin SHA-256 mismatch", error.message)
        } finally {
            artifact.setWritable(true)
            artifact.delete()
        }
    }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
}
