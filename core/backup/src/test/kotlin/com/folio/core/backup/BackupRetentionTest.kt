package com.folio.core.backup

import com.hippo.unifile.UniFile
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupRetentionTest {
    @Test
    fun keepsNewestRetentionCountAndDeletesOlderArchives() {
        val directory = Files.createTempDirectory("folio-backup-retention").toFile()
        try {
            val oldest = createArchive(directory, "app.folio_2026-12-20_12-00.tachibk", 1_000_000L)
            val middle = createArchive(directory, "app.folio_2026-12-21_12-00.tachibk", 2_000_000L)
            val newest = createArchive(directory, "app.folio_2026-12-22_12-00.tachibk", 3_000_000L)
            val unrelated = createArchive(directory, "notes.tachibk", 500_000L)

            BackupRetention.prune(requireNotNull(UniFile.fromFile(directory)), retentionCount = 2)

            assertFalse(oldest.exists())
            assertTrue(middle.exists())
            assertTrue(newest.exists())
            assertTrue(unrelated.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun createArchive(directory: File, name: String, modifiedAt: Long): File =
        directory.resolve(name).apply {
            writeBytes(byteArrayOf(1))
            check(setLastModified(modifiedAt))
        }
}
