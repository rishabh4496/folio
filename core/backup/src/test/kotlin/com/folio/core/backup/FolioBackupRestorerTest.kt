package com.folio.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.folio.core.database.FolioDatabase
import com.folio.core.domain.model.Category
import com.folio.core.domain.model.MangaItem
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolioBackupRestorerTest {
    @Test
    fun restoreTachibkParsesExplicitKindAndEmitsRoomProgress() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val backup = FolioBackup(
                media = listOf(BackupMedia(MangaItem(1, 42, "series/one", "One"))),
                sources = listOf(BackupSource(42, "MangaDex", "en")),
            )
            val restorer = FolioBackupRestorer(BackupProtoMapperImpl(), RoomBackupStore(database))

            val progress = restorer.restoreTachibk(
                ByteArrayInputStream(gzip(encode(backup))),
                BackupWireKind.MIHON,
            ).toList()

            assertEquals(1, progress.size)
            assertEquals("One", database.mediaDao().all().single().title)
        } finally {
            database.close()
        }
    }

    @Test
    fun restoreKotatsuReturnsSummaryAndPersistsImportedRows() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, FolioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val backup = FolioBackup(
                media = listOf(
                    BackupMedia(
                        MangaItem(1, 42, "series/one", "One", favorite = true),
                        categoryIds = setOf(7),
                    ),
                ),
                categories = listOf(Category(7, "Library")),
                sources = listOf(BackupSource(42, "MangaDex")),
            )
            val codec = KotatsuBackupCodec(clock = { 0 })
            val restorer = FolioBackupRestorer(
                BackupProtoMapperImpl(),
                RoomBackupStore(database),
                codec,
            )

            val session = restorer.restoreKotatsu(ByteArrayInputStream(codec.encode(backup))) { 42L }
            val progress = session.progress.toList()

            assertEquals(1, session.summary.importedMedia)
            assertEquals("One", database.mediaDao().all().single().title)
            assertEquals("Restore complete", progress.single().message)
        } finally {
            database.close()
        }
    }

    private fun encode(backup: FolioBackup): ByteArray = ByteArrayOutputStream().also { output ->
        BackupProtoMapperImpl().messages(backup, ExportTargetProfile.MIHON).forEach { message ->
            output.writeVarint((message.rootFieldNumber.toLong() shl 3) or message.wireType.toLong())
            if (message.wireType == 2) output.writeVarint(message.payload.size.toLong())
            output.write(message.payload)
        }
    }.toByteArray()

    private fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { output ->
        GZIPOutputStream(output).use { it.write(bytes) }
    }.toByteArray()

    private fun OutputStream.writeVarint(value: Long) {
        var remaining = value
        while (remaining >= 0x80) {
            write(((remaining and 0x7f) or 0x80).toInt())
            remaining = remaining ushr 7
        }
        write(remaining.toInt())
    }
}
