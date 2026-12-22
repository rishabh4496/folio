package com.folio.core.storage

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.io.StringWriter

data class ComicInfo(
    val series: String? = null,
    val title: String? = null,
    val number: String? = null,
    val summary: String? = null,
    val writer: String? = null,
    val penciller: String? = null,
    val genre: String? = null,
    val manga: String? = null,
    val year: Int? = null,
    val publishingStatusTachiyomi: String? = null,
)

object ComicInfoParser {
    fun parse(xml: String): ComicInfo? {
        if ("<!DOCTYPE" in xml.uppercase()) return null
        return runCatching {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        var series: String? = null
        var title: String? = null
        var number: String? = null
        var summary: String? = null
        var writer: String? = null
        var penciller: String? = null
        var genre: String? = null
        var manga: String? = null
        var year: Int? = null
        var publishingStatusTachiyomi: String? = null
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            val name = parser.name
            if (name.lowercase() !in TAGS) continue
            val value = parser.nextText().trim().takeIf(String::isNotEmpty) ?: continue
            when (name.lowercase()) {
                "series" -> series = value
                "title" -> title = value
                "number" -> number = value
                "summary" -> summary = value
                "writer" -> writer = value
                "penciller" -> penciller = value
                "genre" -> genre = value
                "manga" -> manga = value
                "year" -> year = value.toIntOrNull()
                "publishingstatustachiyomi" -> publishingStatusTachiyomi = value
            }
        }
        ComicInfo(series, title, number, summary, writer, penciller, genre, manga, year, publishingStatusTachiyomi)
        }.getOrNull()
    }

    fun write(info: ComicInfo): String {
        val writer = StringWriter()
        val serializer = Xml.newSerializer()
        serializer.setOutput(writer)
        serializer.startDocument("UTF-8", true)
        serializer.startTag(null, "ComicInfo")
        info.series.writeTag(serializer, "Series")
        info.title.writeTag(serializer, "Title")
        info.number.writeTag(serializer, "Number")
        info.summary.writeTag(serializer, "Summary")
        info.writer.writeTag(serializer, "Writer")
        info.penciller.writeTag(serializer, "Penciller")
        info.genre.writeTag(serializer, "Genre")
        info.manga.writeTag(serializer, "Manga")
        info.year?.toString().writeTag(serializer, "Year")
        info.publishingStatusTachiyomi.writeTag(serializer, "PublishingStatusTachiyomi")
        serializer.endTag(null, "ComicInfo")
        serializer.endDocument()
        return writer.toString()
    }

    private fun String?.writeTag(serializer: org.xmlpull.v1.XmlSerializer, tag: String) {
        if (this == null) return
        serializer.startTag(null, tag)
        serializer.text(this)
        serializer.endTag(null, tag)
    }

    private val TAGS = setOf("series", "title", "number", "summary", "writer", "penciller", "genre", "manga", "year", "publishingstatustachiyomi")
}
