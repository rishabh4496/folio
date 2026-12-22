package com.folio.core.storage

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.hippo.unifile.UniFile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ArchiveReaderTest {
    @Test
    fun readsZipEntriesByRandomAccessWithoutExtraction() {
        val file = zip("pages.cbz", mapOf("2.jpg" to "second", "ComicInfo.xml" to "<ComicInfo/>", "1.jpg" to "first"))
        ArchiveReader(requireNotNull(UniFile.fromFile(file))).use { reader ->
            assertEquals(listOf("1.jpg", "2.jpg"), reader.listImages().map(ArchiveEntry::name).sorted())
            assertEquals("second", reader.openEntry("2.jpg")!!.bufferedReader().use { it.readText() })
        }
    }

    @Test
    fun rejectsZipSlipEntriesAndCanonicalPathEscape() {
        val file = zip("unsafe.cbz", mapOf("../../escape.txt" to "blocked"))
        assertThrows(SecurityException::class.java) {
            ArchiveReader(requireNotNull(UniFile.fromFile(file))).listEntries()
        }
        assertThrows(SecurityException::class.java) {
            ArchiveReader.canonicalDestination(requireNotNull(file.parentFile), "../escape.txt")
        }
    }

    @Test
    fun listsFolderChapterPagesThroughUniFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val folder = File(context.cacheDir, "chapter-folder").apply { mkdirs() }
        File(folder, "2.jpg").writeText("page two")
        File(folder, "1.png").writeText("page one")
        File(folder, "notes.txt").writeText("not a page")
        val pages = ArchiveReader.listFolderImages(requireNotNull(UniFile.fromFile(folder)))
        assertEquals(listOf("1.png", "2.jpg"), pages.map { it.name })
        assertTrue(pages.all(UniFile::isFile))
    }

    private fun zip(name: String, entries: Map<String, String>): File {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, name)
        ZipOutputStream(file.outputStream()).use { output ->
            entries.forEach { (path, contents) ->
                output.putNextEntry(ZipEntry(path))
                output.write(contents.toByteArray())
                output.closeEntry()
            }
        }
        return file
    }
}
