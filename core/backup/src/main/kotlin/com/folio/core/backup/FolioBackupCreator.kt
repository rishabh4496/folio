package com.folio.core.backup

import com.hippo.unifile.UniFile
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.BufferedSink
import okio.GzipSink
import okio.buffer
import okio.sink

data class BackupWriteProgress(val writtenMessages: Int, val estimatedMessages: Int)

class FolioBackupCreator(private val mapper: BackupProtoMapper) {
    suspend fun create(
        backup: FolioBackup,
        target: ExportTargetProfile,
        directory: UniFile,
        now: LocalDateTime = LocalDateTime.now(),
        onProgress: suspend (BackupWriteProgress) -> Unit = {},
    ): UniFile = withContext(Dispatchers.IO) {
        require(directory.isDirectory) { "Backup destination is not a directory" }
        if (target == ExportTargetProfile.KOTATSU_ZIP) {
            return@withContext createKotatsuBackup(backup, directory, now, onProgress)
        }
        val name = "app.folio_${now.format(FILE_TIME)}.tachibk"
        val stagingName = ".$name.${UUID.randomUUID()}.tmp"
        val file = requireNotNull(directory.createFile(stagingName)) { "Unable to create backup file" }
        val estimated = backup.recordCountEstimate()
        try {
            val rawSink = file.openOutputStream().sink()
            GzipSink(rawSink).buffer().use { sink ->
                var written = 0
                for (message in mapper.messages(backup, target)) {
                    require(message.rootFieldNumber in 1..MAX_FIELD_NUMBER)
                    require(message.wireType in SUPPORTED_WIRE_TYPES)
                    sink.writeVarint((message.rootFieldNumber.toLong() shl 3) or message.wireType.toLong())
                    when (message.wireType) {
                        VARINT -> sink.write(message.payload)
                        FIXED_64 -> {
                            require(message.payload.size == FIXED_64_BYTES.toInt())
                            sink.write(message.payload)
                        }
                        LENGTH_DELIMITED -> {
                            sink.writeVarint(message.payload.size.toLong())
                            sink.write(message.payload)
                        }
                        FIXED_32 -> {
                            require(message.payload.size == FIXED_32_BYTES.toInt())
                            sink.write(message.payload)
                        }
                    }
                    written++
                    if (written % PROGRESS_BATCH == 0) {
                        sink.flush()
                        onProgress(BackupWriteProgress(written, estimated))
                    }
                }
                if (written % PROGRESS_BATCH != 0) onProgress(BackupWriteProgress(written, estimated))
            }
            BackupFileValidator.requireValid(file)
            val previous = directory.findFile(name)
            val previousName = ".$name.${UUID.randomUUID()}.old"
            if (previous != null) check(previous.renameTo(previousName)) { "Unable to preserve the previous backup file" }
            if (!file.renameTo(name)) {
                previous?.renameTo(name)
                throw IOException("Unable to publish the completed backup file")
            }
            previous?.delete()
            file
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private suspend fun createKotatsuBackup(
        backup: FolioBackup,
        directory: UniFile,
        now: LocalDateTime,
        onProgress: suspend (BackupWriteProgress) -> Unit,
    ): UniFile {
        val name = "app.folio_${now.format(FILE_TIME)}.kotatsu.zip"
        val file = requireNotNull(directory.createFile(".$name.${UUID.randomUUID()}.tmp")) {
            "Unable to create Kotatsu backup file"
        }
        try {
            KotatsuBackupCodec().write(backup, file.openOutputStream())
            file.openInputStream().use { KotatsuBackupCodec().read(it) }
            onProgress(BackupWriteProgress(1, backup.recordCountEstimate()))
            val previous = directory.findFile(name)
            val previousName = ".$name.${UUID.randomUUID()}.old"
            if (previous != null) check(previous.renameTo(previousName)) { "Unable to preserve the previous Kotatsu backup" }
            if (!file.renameTo(name)) {
                previous?.renameTo(name)
                throw IOException("Unable to publish the Kotatsu backup file")
            }
            previous?.delete()
            return file
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun FolioBackup.recordCountEstimate(): Int = media.size + categories.size + animeCategories.size +
        sources.size + animeSources.size + extensionStores.size + animeExtensionStores.size + extensions.size +
        preferences.size + sourcePreferences.size + savedSearches.size + feeds.size + customButtons.size

    private companion object {
        const val VARINT = 0
        const val FIXED_64 = 1
        const val LENGTH_DELIMITED = 2
        const val FIXED_32 = 5
        const val FIXED_64_BYTES = 8L
        const val FIXED_32_BYTES = 4L
        val SUPPORTED_WIRE_TYPES = setOf(VARINT, FIXED_64, LENGTH_DELIMITED, FIXED_32)
        const val PROGRESS_BATCH = 100
        const val MAX_FIELD_NUMBER = 0x1fffffff
        val FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm", Locale.ROOT)
    }
}

private fun BufferedSink.writeVarint(value: Long) {
    require(value >= 0)
    var remaining = value
    while (remaining >= 0x80) {
        writeByte(((remaining and 0x7f) or 0x80).toInt())
        remaining = remaining ushr 7
    }
    writeByte(remaining.toInt())
}
