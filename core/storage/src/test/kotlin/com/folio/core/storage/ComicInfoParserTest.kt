package com.folio.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ComicInfoParserTest {
    @Test
    fun roundTripsComicInfoFields() {
        val expected = ComicInfo(
            series = "豆腐の日",
            title = "The <Beginning>",
            number = "12.5",
            summary = "A & B",
            writer = "Writer",
            penciller = "Penciller",
            genre = "Action, Drama",
            manga = "YesAndRightToLeft",
            year = 2026,
            publishingStatusTachiyomi = "Ongoing",
        )
        val xml = ComicInfoParser.write(expected)
        assertEquals(expected, ComicInfoParser.parse(xml))
    }

    @Test
    fun malformedXmlReturnsNull() {
        assertNull(ComicInfoParser.parse("<ComicInfo><Series>unfinished"))
    }
}
