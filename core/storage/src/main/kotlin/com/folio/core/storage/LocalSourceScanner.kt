package com.folio.core.storage

import android.net.Uri
import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaItem
import com.hippo.unifile.UniFile
import java.nio.ByteBuffer
import java.security.MessageDigest

data class MihonDownloadPath(
    val sourceName: String,
    val seriesTitle: String,
    val chapterName: String,
    val disambiguator: String,
)

data class LocalLibraryEntry(
    val media: MediaItem,
    val chapters: List<ChapterItem> = emptyList(),
    val episodes: List<EpisodeItem> = emptyList(),
)

class LocalSourceScanner {
    fun scan(root: UniFile): List<LocalLibraryEntry> = buildList {
        root.findFile("local")?.takeIf(UniFile::isDirectory)?.let { addAll(scanManga(it, LOCAL_MANGA_SOURCE_ID, "local")) }
        root.findFile("downloads")?.takeIf(UniFile::isDirectory)?.let { addAll(scanMihonDownloads(it)) }
        root.findFile("local_video")?.takeIf(UniFile::isDirectory)?.let { addAll(scanVideos(it)) }
    }

    fun scanManga(localRoot: UniFile, sourceId: Long = LOCAL_MANGA_SOURCE_ID, namespace: String = "local"): List<LocalLibraryEntry> =
        localRoot.childDirectories().mapNotNull { series ->
            val details = LocalDetailsJsonParser.parse(series)
            val media = MangaItem(
                id = stableId("$namespace:${series.uri}"),
                sourceId = sourceId,
                url = "$namespace://${Uri.encode(series.name.orEmpty())}",
                title = details.title.ifBlank { series.name.orEmpty() },
                artist = details.artist,
                author = details.author,
                description = details.description,
                genres = details.genres,
                status = details.status,
                thumbnailUrl = details.thumbnailUrl,
                dateAdded = series.lastModified().coerceAtLeast(0),
                lastModifiedAt = series.lastModified().coerceAtLeast(0),
            )
            val chapters = series.listFiles().orEmpty().filter { (it.isFile && it.name.orEmpty().endsWith(".cbz", true)) || it.isDirectory }
                .filterNot { it.name.equals("cover.jpg", true) || it.name.equals("details.json", true) }
                .sortedBy { it.name.orEmpty().lowercase() }
                .mapIndexed { index, chapter -> chapter(media.id, chapter, index.toLong()) }
            LocalLibraryEntry(media, chapters)
        }

    fun scanMihonDownloads(downloadsRoot: UniFile): List<LocalLibraryEntry> = buildList {
        downloadsRoot.childDirectories().forEach { sourceDirectory ->
            val sourceName = sourceDirectory.name.orEmpty()
            val sourceId = stableId("mihon-source:$sourceName")
            sourceDirectory.childDirectories().forEach { series ->
                val path = "downloads/$sourceName/${series.name.orEmpty()}"
                val mediaId = stableId(path)
                val details = LocalDetailsJsonParser.parse(series)
                val chapters = series.listFiles().orEmpty()
                    .filter { it.isFile && it.name.orEmpty().endsWith(".cbz", true) }
                    .mapNotNull { file -> resolveMihonDownloadPath("downloads/$sourceName/${series.name}/${file.name}")?.let { file to it } }
                    .sortedBy { it.second.chapterName.lowercase() }
                    .mapIndexed { index, (file, name) ->
                        ChapterItem(
                            id = stableId("$path/${file.name}"),
                            mediaId = mediaId,
                            url = file.uri.toString(),
                            name = name.chapterName,
                            dateFetch = file.lastModified().coerceAtLeast(0),
                            dateUpload = file.lastModified().coerceAtLeast(0),
                            chapterNumber = name.chapterName.toFloatOrNull() ?: -1f,
                            sourceOrder = index.toLong(),
                            lastModifiedAt = file.lastModified().coerceAtLeast(0),
                        )
                    }
                add(
                    LocalLibraryEntry(
                        media = MangaItem(
                            id = mediaId,
                            sourceId = sourceId,
                            url = "mihon-download://${Uri.encode(sourceName)}/${Uri.encode(series.name.orEmpty())}",
                            title = details.title.ifBlank { series.name.orEmpty() },
                            artist = details.artist,
                            author = details.author,
                            description = details.description,
                            genres = details.genres,
                            status = details.status,
                            thumbnailUrl = details.thumbnailUrl,
                            notes = "Mihon download: $sourceName",
                            dateAdded = series.lastModified().coerceAtLeast(0),
                            lastModifiedAt = series.lastModified().coerceAtLeast(0),
                        ),
                        chapters = chapters,
                    ),
                )
            }
        }
    }

    fun scanVideos(videoRoot: UniFile): List<LocalLibraryEntry> = videoRoot.childDirectories().map { series ->
        val mediaId = stableId("local-video:${series.uri}")
        val details = LocalDetailsJsonParser.parse(series)
        val episodes = series.listFiles().orEmpty()
            .filter { it.isFile && it.name.orEmpty().extension().lowercase() in VIDEO_EXTENSIONS }
            .sortedBy { it.name.orEmpty().lowercase() }
            .mapIndexed { index, file ->
                EpisodeItem(
                    id = stableId("local-video:${file.uri}"),
                    mediaId = mediaId,
                    url = file.uri.toString(),
                    name = file.name.orEmpty().withoutExtension(),
                    sourceOrder = index.toLong(),
                    dateFetch = file.lastModified().coerceAtLeast(0),
                    dateUpload = file.lastModified().coerceAtLeast(0),
                    lastModifiedAt = file.lastModified().coerceAtLeast(0),
                    previewUrl = details.thumbnailUrl,
                )
            }
        LocalLibraryEntry(
            media = AnimeItem(
                id = mediaId,
                sourceId = LOCAL_VIDEO_SOURCE_ID,
                url = "local-video://${Uri.encode(series.name.orEmpty())}",
                title = details.title.ifBlank { series.name.orEmpty() },
                artist = details.artist,
                author = details.author,
                description = details.description,
                genres = details.genres,
                status = details.status,
                thumbnailUrl = details.thumbnailUrl,
                dateAdded = series.lastModified().coerceAtLeast(0),
                lastModifiedAt = series.lastModified().coerceAtLeast(0),
            ),
            episodes = episodes,
        )
    }

    fun resolveMihonDownloadPath(path: String): MihonDownloadPath? {
        val segments = path.replace('\\', '/').trim('/').split('/')
        if (segments.size != 4 || !segments[0].equals("downloads", true)) return null
        val match = MIHON_CHAPTER_NAME.matchEntire(segments[3]) ?: return null
        return MihonDownloadPath(segments[1], segments[2], match.groupValues[1], match.groupValues[2].lowercase())
    }

    private fun chapter(mediaId: Long, file: UniFile, order: Long): ChapterItem {
        val name = file.name.orEmpty().withoutExtension()
        val details = if (file.isDirectory) null else runCatching {
            ArchiveReader(file).use { reader -> reader.openEntry("ComicInfo.xml")?.bufferedReader()?.use { ComicInfoParser.parse(it.readText()) } }
        }.getOrNull()
        val folderCover = file.takeIf(UniFile::isDirectory)?.imageFiles()?.firstOrNull()?.uri?.toString()
        return ChapterItem(
            id = stableId(file.uri.toString()),
            mediaId = mediaId,
            url = file.uri.toString(),
            name = details?.title?.takeIf(String::isNotBlank) ?: details?.number?.let { "Chapter $it" } ?: name,
            lastPageRead = 0,
            dateFetch = file.lastModified().coerceAtLeast(0),
            dateUpload = file.lastModified().coerceAtLeast(0),
            chapterNumber = details?.number?.toFloatOrNull() ?: name.toFloatOrNull() ?: -1f,
            sourceOrder = order,
            lastModifiedAt = file.lastModified().coerceAtLeast(0),
            thumbnailUrl = folderCover,
        )
    }

    private fun UniFile.childDirectories(): List<UniFile> = listFiles().orEmpty()
        .filter(UniFile::isDirectory)
        .filterNot { it.name.orEmpty().startsWith('.') }
        .sortedBy { it.name.orEmpty().lowercase() }

    private fun String.extension(): String = substringAfterLast('.', "")
    private fun String.withoutExtension(): String = substringBeforeLast('.', this)

    companion object {
        const val LOCAL_MANGA_SOURCE_ID = 0L
        const val LOCAL_VIDEO_SOURCE_ID = 1L
        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "webm")
        private val MIHON_CHAPTER_NAME = Regex("^(.+)_([a-fA-F0-9]{6})\\.cbz$", RegexOption.IGNORE_CASE)

        private fun stableId(value: String): Long =
            ByteBuffer.wrap(MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8)), 0, Long.SIZE_BYTES).long
    }
}

private fun UniFile.imageFiles(): List<UniFile> = ArchiveReader.listFolderImages(this)
