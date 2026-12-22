package com.folio.core.backup

import com.hippo.unifile.UniFile
import com.folio.core.domain.model.MangaItem
import java.nio.file.Files
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolioBackupCreatorTest {
    @Test
    fun writesLazyMessagesAndReportsProgressInBatchesOfOneHundred() = runBlocking {
        val directory = Files.createTempDirectory("folio-backup-test").toFile()
        try {
            val folder = requireNotNull(UniFile.fromFile(directory))
            var produced = 0
            val mapper = object : BackupProtoMapper {
                override fun messages(
                    backup: FolioBackup,
                    target: ExportTargetProfile,
                ): Sequence<BackupProtoMessage> = sequence {
                    repeat(205) { index ->
                        produced++
                        yield(BackupProtoMessage(rootFieldNumber = 1, payload = byteArrayOf(0x08, index.toByte())))
                    }
                }
            }
            val progress = mutableListOf<BackupWriteProgress>()

            val file = FolioBackupCreator(mapper).create(
                backup = FolioBackup(),
                target = ExportTargetProfile.FOLIO_UNIVERSAL,
                directory = folder,
                now = LocalDateTime.of(2026, 12, 22, 14, 5),
                onProgress = { progress.add(it) },
            )

            assertEquals("app.folio_2026-12-22_14-05.tachibk", file.name)
            assertEquals(205, produced)
            assertEquals(listOf(100, 200, 205), progress.map(BackupWriteProgress::writtenMessages))
            assertEquals(205, BackupFileValidator.validate(file).rootMessageCount)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun validatorRejectsTruncatedGzipInput() {
        val directory = Files.createTempDirectory("folio-backup-invalid").toFile()
        try {
            val backup = directory.resolve("bad.tachibk")
            backup.writeBytes(byteArrayOf(0x1f.toByte(), 0x8b.toByte(), 0x08.toByte()))

            val result = BackupFileValidator.validate(requireNotNull(UniFile.fromFile(backup)))

            assertFalse(result.valid)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun writerValidatesAndCountsTheAniyomiLegacyDiscriminator() = runBlocking {
        val directory = Files.createTempDirectory("folio-backup-marker").toFile()
        try {
            val folder = requireNotNull(UniFile.fromFile(directory))
            val file = FolioBackupCreator(BackupProtoMapperImpl()).create(
                backup = FolioBackup(),
                target = ExportTargetProfile.ANIYOMI_ANIMETAIL,
                directory = folder,
                now = LocalDateTime.of(2026, 12, 22, 14, 5),
            )
            val restored = file.openInputStream().use { BackupProtoMapperImpl().read(it) }

            assertEquals("app.folio_2026-12-22_14-05.tachibk", file.name)
            assertEquals(1, BackupFileValidator.validate(file).rootMessageCount)
            assertEquals(0, restored.media.size)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun kotatsuProfileWritesAndReopensZipInsteadOfProtobuf() = runBlocking {
        val directory = Files.createTempDirectory("folio-kotatsu-backup").toFile()
        try {
            val folder = requireNotNull(UniFile.fromFile(directory))
            val backup = FolioBackup(
                media = listOf(BackupMedia(MangaItem(1, 2, "series/one", "One", favorite = true))),
            )
            val file = FolioBackupCreator(BackupProtoMapperImpl()).create(
                backup = backup,
                target = ExportTargetProfile.KOTATSU_ZIP,
                directory = folder,
                now = LocalDateTime.of(2026, 12, 22, 14, 5),
            )
            val entries = file.openInputStream().use { input ->
                buildSet<String> {
                    ZipInputStream(input).use { zip ->
                        while (true) add(zip.nextEntry?.name ?: break)
                    }
                }
            }

            assertEquals("app.folio_2026-12-22_14-05.kotatsu.zip", file.name)
            assertTrue(entries.containsAll(setOf("index", "categories", "sources", "favourites", "history", "bookmarks")))
        } finally {
            directory.deleteRecursively()
        }
    }
}
