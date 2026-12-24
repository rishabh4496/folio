package com.folio.feature.player.engine

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/** Streaming ASS/SSA sidecar filter that replaces stray NUL bytes in text documents. */
@androidx.media3.common.util.UnstableApi
internal class AssNulSanitizingDataSource(
    private val upstream: DataSource,
    private val assUris: Set<String>,
) : DataSource {
    private var sanitizeAss = false
    private var encodingDetected = false
    private var utf16 = false
    private val probeBytes = ByteArray(2)
    private var probeRead = 0
    private var prefix = ByteArray(0)
    private var prefixOffset = 0

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        sanitizeAss = isAssUri(dataSpec.uri)
        encodingDetected = false
        utf16 = false
        probeRead = 0
        prefix = ByteArray(0)
        prefixOffset = 0
        return upstream.open(dataSpec)
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!sanitizeAss) return upstream.read(buffer, offset, length)

        if (!encodingDetected && !probeEncoding()) return 0
        if (prefixOffset < prefix.size) {
            val count = minOf(length, prefix.size - prefixOffset)
            prefix.copyInto(buffer, offset, prefixOffset, prefixOffset + count)
            if (!utf16) sanitizeNulBytes(buffer, offset, count)
            prefixOffset += count
            return count
        }

        val count = upstream.read(buffer, offset, length)
        if (count > 0 && !utf16) sanitizeNulBytes(buffer, offset, count)
        return count
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    @Throws(IOException::class)
    override fun close() {
        probeRead = 0
        prefix = ByteArray(0)
        prefixOffset = 0
        upstream.close()
    }

    private fun probeEncoding(): Boolean {
        while (probeRead < probeBytes.size) {
            val count = upstream.read(probeBytes, probeRead, probeBytes.size - probeRead)
            if (count == C.RESULT_END_OF_INPUT) break
            if (count == 0) return false
            probeRead += count
        }
        utf16 =
            probeRead >= 2 &&
                ((probeBytes[0] == 0xFF.toByte() && probeBytes[1] == 0xFE.toByte()) ||
                    (probeBytes[0] == 0xFE.toByte() && probeBytes[1] == 0xFF.toByte()))
        prefix = probeBytes.copyOf(probeRead)
        encodingDetected = true
        return true
    }

    private fun isAssUri(uri: Uri): Boolean {
        val path = uri.path.orEmpty().lowercase()
        return uri.toString() in assUris || path.endsWith(".ass") || path.endsWith(".ssa")
    }

    private fun sanitizeNulBytes(buffer: ByteArray, offset: Int, length: Int) {
        for (index in offset until offset + length) {
            if (buffer[index] == 0.toByte()) buffer[index] = SPACE_BYTE
        }
    }

    internal class Factory(
        private val upstreamFactory: DataSource.Factory,
    ) : DataSource.Factory {
        @Volatile
        private var assUris: Set<String> = emptySet()

        fun setAssUris(uris: Collection<String>) {
            assUris = uris.toSet()
        }

        override fun createDataSource(): DataSource = AssNulSanitizingDataSource(upstreamFactory.createDataSource(), assUris)
    }

    private companion object {
        const val SPACE_BYTE = 0x20.toByte()
    }
}
