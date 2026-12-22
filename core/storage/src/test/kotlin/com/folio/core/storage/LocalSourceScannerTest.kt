package com.folio.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalSourceScannerTest {
    private val scanner = LocalSourceScanner()

    @Test
    fun resolvesMihonDownloadPathWithUnicodeAndHashDisambiguator() {
        assertEquals(
            MihonDownloadPath("Manga 社", "銀河の彼方", "第 12 話", "a1b2c3"),
            scanner.resolveMihonDownloadPath("downloads/Manga 社/銀河の彼方/第 12 話_a1B2c3.cbz"),
        )
    }

    @Test
    fun rejectsNonMihonOrAmbiguousPaths() {
        assertNull(scanner.resolveMihonDownloadPath("local/Series/Chapter.cbz"))
        assertNull(scanner.resolveMihonDownloadPath("downloads/Source/Series/Chapter_deadbee.cbz"))
    }
}
