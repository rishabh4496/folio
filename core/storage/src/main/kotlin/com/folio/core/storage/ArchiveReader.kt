package com.folio.core.storage

import com.hippo.unifile.UniFile
import com.hippo.unifile.UniRandomAccessFile
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.math.min

class ArchiveEntry internal constructor(
    val name: String,
    val uncompressedSize: Long,
    val compressedSize: Long,
    val isDirectory: Boolean,
    internal val method: Int,
    internal val localHeaderOffset: Long,
)

class ArchiveReader(private val archive: UniFile) : Closeable {
    private val entries by lazy(::readDirectory)

    fun listEntries(): List<ArchiveEntry> = entries

    fun listImages(): List<ArchiveEntry> = entries.filter { !it.isDirectory && it.name.isImageName() }

    fun openEntry(name: String): InputStream? = entries.firstOrNull { it.name == name }?.let(::openEntry)

    fun openEntry(entry: ArchiveEntry): InputStream {
        require(entries.any { it == entry }) { "Entry does not belong to this archive." }
        val file = archive.createRandomAccessFile("r")
        try {
            file.seek(entry.localHeaderOffset)
            val header = ByteArray(30)
            file.readExactly(header)
            if (header.u32(0) != LOCAL_FILE_HEADER) throw IOException("Invalid ZIP local header")
            val dataOffset = entry.localHeaderOffset + 30 + header.u16(26) + header.u16(28)
            file.seek(dataOffset)
            val source = BoundedRandomAccessInputStream(file, entry.compressedSize)
            return when (entry.method) {
                STORED -> source
                DEFLATED -> {
                    val inflater = Inflater(true)
                    object : InflaterInputStream(source, inflater, BUFFER_SIZE) {
                        override fun close() {
                            try {
                                super.close()
                            } finally {
                                inflater.end()
                            }
                        }
                    }
                }
                else -> throw IOException("Unsupported ZIP compression method: ${entry.method}")
            }
        } catch (error: Throwable) {
            file.close()
            throw error
        }
    }

    fun extractEntry(entry: ArchiveEntry, destination: UniFile): UniFile {
        val relativePath = safeEntrySegments(entry.name).joinToString(File.separator)
        require(relativePath.isNotEmpty() && !entry.isDirectory) { "Entry is not an extractable file." }
        destination.filePath?.let { canonicalDestination(File(it), relativePath) }

        val segments = relativePath.split(File.separatorChar)
        var parent = destination
        segments.dropLast(1).forEach { parent = parent.directory(it) }
        val output = parent.findFile(segments.last()) ?: parent.createFile(segments.last())
        require(output != null && output.isFile) { "Unable to create archive destination." }
        openEntry(entry).use { input -> output.openOutputStream().use { outputStream -> input.copyTo(outputStream) } }
        return output
    }

    override fun close() = Unit

    private fun readDirectory(): List<ArchiveEntry> {
        archive.createRandomAccessFile("r").useFile { file ->
            val fileLength = file.length()
            if (fileLength < 22) throw IOException("Not a ZIP archive")
            val tailLength = min(fileLength, MAX_EOCD_SCAN.toLong()).toInt()
            file.seek(fileLength - tailLength)
            val tail = ByteArray(tailLength)
            file.readExactly(tail)
            val eocd = (tail.size - 22 downTo 0).firstOrNull {
                tail.u32(it) == END_OF_CENTRAL_DIRECTORY && it + 22 + tail.u16(it + 20) <= tail.size
            } ?: throw IOException("ZIP end record was not found")
            val count = tail.u16(eocd + 10)
            val directoryOffset = tail.u32(eocd + 16)
            // shortcut: Zip64 archives are rejected; add Zip64 records if local archives exceed 4 GiB.
            if (count == UINT16_MAX || directoryOffset == UINT32_MAX) throw IOException("Zip64 archives are unsupported")

            file.seek(directoryOffset)
            return List(count) {
                val header = ByteArray(46)
                file.readExactly(header)
                if (header.u32(0) != CENTRAL_DIRECTORY_HEADER) throw IOException("Invalid ZIP central directory")
                val flags = header.u16(8)
                val nameLength = header.u16(28)
                val extraLength = header.u16(30)
                val commentLength = header.u16(32)
                val compressedSize = header.u32(20)
                val uncompressedSize = header.u32(24)
                val localHeaderOffset = header.u32(42)
                if (compressedSize == UINT32_MAX || uncompressedSize == UINT32_MAX || localHeaderOffset == UINT32_MAX) {
                    throw IOException("Zip64 entries are unsupported")
                }
                val nameBytes = ByteArray(nameLength)
                file.readExactly(nameBytes)
                file.skipBytes(extraLength + commentLength)
                val name = String(nameBytes, if (flags and UTF8_FLAG != 0) Charsets.UTF_8 else CP437)
                safeEntrySegments(name)
                ArchiveEntry(
                    name = name,
                    uncompressedSize = uncompressedSize,
                    compressedSize = compressedSize,
                    isDirectory = name.endsWith('/'),
                    method = header.u16(10),
                    localHeaderOffset = localHeaderOffset,
                )
            }
        }
    }

    companion object {
        private const val END_OF_CENTRAL_DIRECTORY = 0x06054b50L
        private const val CENTRAL_DIRECTORY_HEADER = 0x02014b50L
        private const val LOCAL_FILE_HEADER = 0x04034b50L
        private const val UTF8_FLAG = 0x0800
        private const val STORED = 0
        private const val DEFLATED = 8
        private const val UINT16_MAX = 0xffff
        private const val UINT32_MAX = 0xffffffffL
        private const val MAX_EOCD_SCAN = 65_557
        private const val BUFFER_SIZE = 64 * 1024
        private val CP437 = Charset.forName("CP437")

        fun listFolderImages(folder: UniFile): List<UniFile> = folder.listFiles().orEmpty()
            .filter { it.isFile && it.name.orEmpty().isImageName() }
            .sortedBy { it.name.orEmpty().lowercase() }

        fun canonicalDestination(root: File, relativePath: String): File {
            val segments = safeEntrySegments(relativePath)
            require(segments.isNotEmpty()) { "Archive path must name a file." }
            val canonicalRoot = root.canonicalFile
            val destination = File(canonicalRoot, segments.joinToString(File.separator)).canonicalFile
            val prefix = canonicalRoot.path.trimEnd(File.separatorChar) + File.separator
            if (!destination.path.startsWith(prefix)) throw SecurityException("Archive entry escapes its destination.")
            return destination
        }

        private fun safeEntrySegments(name: String): List<String> {
            val normalized = name.replace('\\', '/')
            if (normalized.startsWith('/') || Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
                throw SecurityException("Absolute archive paths are forbidden.")
            }
            val segments = normalized.split('/').filter(String::isNotEmpty)
            if (segments.any { it == ".." || it == "." }) throw SecurityException("Archive path traversal is forbidden.")
            return segments
        }
    }
}

private class BoundedRandomAccessInputStream(
    private val file: UniRandomAccessFile,
    private var remaining: Long,
) : InputStream() {
    override fun read(): Int {
        if (remaining <= 0) return -1
        val byte = ByteArray(1)
        try {
            file.read(byte)
        } catch (_: EOFException) {
            return -1
        }
        remaining--
        return byte[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (offset < 0 || length < 0 || length > buffer.size - offset) throw IndexOutOfBoundsException()
        if (length == 0) return 0
        if (remaining <= 0) return -1
        val count = min(remaining, length.toLong()).toInt()
        try {
            file.read(buffer, offset, count)
        } catch (_: EOFException) {
            return -1
        }
        remaining -= count
        return count
    }

    override fun close() = file.close()
}

private inline fun <T> UniRandomAccessFile.useFile(block: (UniRandomAccessFile) -> T): T = try {
    block(this)
} finally {
    close()
}

private fun UniRandomAccessFile.readExactly(bytes: ByteArray) {
    read(bytes)
}

private fun ByteArray.u16(offset: Int): Int = (this[offset].toInt() and 0xff) or ((this[offset + 1].toInt() and 0xff) shl 8)

private fun ByteArray.u32(offset: Int): Long =
    (u16(offset).toLong()) or (u16(offset + 2).toLong() shl 16)

private fun String.isImageName(): Boolean = lowercase().endsWithAny(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp")

private fun String.endsWithAny(vararg suffixes: String): Boolean = suffixes.any(::endsWith)
