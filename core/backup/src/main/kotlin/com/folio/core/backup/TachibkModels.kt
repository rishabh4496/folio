package com.folio.core.backup

import com.folio.core.domain.model.AnimeItem
import com.folio.core.domain.model.ChapterItem
import com.folio.core.domain.model.EpisodeItem
import com.folio.core.domain.model.MangaItem
import com.folio.core.domain.model.MediaItem
import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.ReadingHistory
import com.folio.core.domain.model.TrackingRecord
import java.io.IOException
import java.io.InputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber

/** Repeated opaque children preserve legacy/non-compliant fields and disambiguate root field 106. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkBackupWire(
    @ProtoNumber(1) val backupManga: List<TachibkMangaWire> = emptyList(),
    @ProtoNumber(2) val backupCategories: List<TachibkCategoryWire> = emptyList(),
    @ProtoNumber(3) val anikkuBackupAnime: List<TachibkAnimeWire> = emptyList(),
    @ProtoNumber(4) val anikkuBackupAnimeCategories: List<TachibkCategoryWire> = emptyList(),
    @ProtoNumber(100) val backupBrokenSources: List<ByteArray> = emptyList(),
    @ProtoNumber(101) val backupSources: List<TachibkSourceWire> = emptyList(),
    @ProtoNumber(103) val anikkuBackupAnimeSources: List<TachibkSourceWire> = emptyList(),
    @ProtoNumber(104) val backupPreferences: List<TachibkPreferenceWire> = emptyList(),
    @ProtoNumber(105) val backupSourcePreferences: List<TachibkSourcePreferencesWire> = emptyList(),
    /** Mihon/modern Aniyomi: BackupExtensionRepos. Legacy Aniyomi/Anikku: BackupExtension. */
    @ProtoNumber(106) val field106: List<ByteArray> = emptyList(),
    @ProtoNumber(107) val anikkuAnimeExtensionRepos: List<TachibkExtensionRepoWire> = emptyList(),
    @ProtoNumber(109) val anikkuCustomButtons: List<TachibkCustomButtonWire> = emptyList(),
    @ProtoNumber(501) val backupAnime: List<TachibkAnimeWire> = emptyList(),
    @ProtoNumber(502) val backupAnimeCategories: List<TachibkCategoryWire> = emptyList(),
    @ProtoNumber(503) val backupAnimeSources: List<TachibkSourceWire> = emptyList(),
    @ProtoNumber(504) val backupExtensions: List<TachibkExtensionWire> = emptyList(),
    @ProtoNumber(505) val backupAnimeExtensionRepos: List<TachibkExtensionRepoWire> = emptyList(),
    @ProtoNumber(506) val backupCustomButtons: List<TachibkCustomButtonWire> = emptyList(),
    @ProtoNumber(600) val backupSavedSearches: List<TachibkSavedSearchWire> = emptyList(),
    @ProtoNumber(610) val backupFeeds: List<TachibkFeedWire> = emptyList(),
    /** Present in Aniyomi forks; null distinguishes formats that predate the marker. */
    @ProtoNumber(500) val isLegacy: Boolean? = null,
    @ProtoNumber(108) val backupMangaExtensionRepos: List<TachibkExtensionRepoWire> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkMangaWire(
    @ProtoNumber(1) val source: Long = 0,
    @ProtoNumber(2) val url: String = "",
    @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) val artist: String? = null,
    @ProtoNumber(5) val author: String? = null,
    @ProtoNumber(6) val description: String? = null,
    @ProtoNumber(7) val genre: List<String> = emptyList(),
    @ProtoNumber(8) val status: Int = 0,
    @ProtoNumber(9) val thumbnailUrl: String? = null,
    @ProtoNumber(13) val dateAdded: Long = 0,
    @ProtoNumber(14) val viewer: Int = 0,
    @ProtoNumber(16) val chapters: List<TachibkChapterWire> = emptyList(),
    @ProtoNumber(17) val categories: List<Long> = emptyList(),
    @ProtoNumber(18) val tracking: List<TachibkTrackingWire> = emptyList(),
    @ProtoNumber(100) val favorite: Boolean = true,
    @ProtoNumber(101) val chapterFlags: Int = 0,
    /** Broken legacy history used an invalid nested field number; keep the payload opaque. */
    @ProtoNumber(102) val brokenHistory: List<ByteArray> = emptyList(),
    @ProtoNumber(103) val viewerFlags: Int? = null,
    @ProtoNumber(104) val history: List<TachibkHistoryWire> = emptyList(),
    @ProtoNumber(105) val updateStrategy: Int = 0,
    /** Reserved by current Mihon; retained for fork backups that still write it. */
    @ProtoNumber(106) val lastModifiedAt: Long = 0,
    @ProtoNumber(107) val favoriteModifiedAt: Long? = null,
    @ProtoNumber(108) val excludedScanlators: List<String> = emptyList(),
    @ProtoNumber(109) val version: Long = 0,
    @ProtoNumber(110) val notes: String = "",
    @ProtoNumber(111) val initialized: Boolean = false,
    @ProtoNumber(112) val memo: ByteArray = EMPTY_JSON_BYTES,
    @ProtoNumber(113) val nextUpdate: Long = 0,
    @ProtoNumber(114) val altTitles: List<String> = emptyList(),
    @ProtoNumber(115) val banner: String? = null,
    @ProtoNumber(116) val language: String? = null,
    @ProtoNumber(117) val contentRating: Int? = null,
    @ProtoNumber(118) val score: Int? = null,
    @ProtoNumber(119) val readingMode: Int? = null,
    @ProtoNumber(120) val votes: Int? = null,
    @ProtoNumber(121) val originalLanguage: String? = null,
    @ProtoNumber(122) val externalLinks: List<ByteArray> = emptyList(),
    @ProtoNumber(123) val trackers: List<TachibkStringPairWire> = emptyList(),
    @ProtoNumber(124) val views: Long? = null,
    @ProtoNumber(125) val likes: Long? = null,
    @ProtoNumber(126) val followers: Long? = null,
    @ProtoNumber(127) val extraInfo: List<ByteArray> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkChapterWire(
    @ProtoNumber(1) val url: String = "",
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val scanlator: String? = null,
    @ProtoNumber(4) val read: Boolean = false,
    @ProtoNumber(5) val bookmark: Boolean = false,
    @ProtoNumber(6) val lastPageRead: Long = 0,
    @ProtoNumber(7) val dateFetch: Long = 0,
    @ProtoNumber(8) val dateUpload: Long = 0,
    @ProtoNumber(9) val chapterNumber: Float = 0f,
    @ProtoNumber(10) val sourceOrder: Long = 0,
    @ProtoNumber(11) val lastModifiedAt: Long = 0,
    @ProtoNumber(12) val version: Long = 0,
    @ProtoNumber(13) val memo: ByteArray = EMPTY_JSON_BYTES,
    @ProtoNumber(14) val volume: String? = null,
    @ProtoNumber(15) val number: String? = null,
    @ProtoNumber(16) val scanlators: List<String> = emptyList(),
    @ProtoNumber(17) val language: String? = null,
    @ProtoNumber(18) val contentAccess: Int = 0,
    @ProtoNumber(19) val note: String? = null,
    @ProtoNumber(20) val unlockAt: Long? = null,
    @ProtoNumber(21) val thumbnailUrl: String? = null,
    @ProtoNumber(22) val thumbnailAspectRatio: Double = 1.0,
    @ProtoNumber(23) val views: Long? = null,
    @ProtoNumber(24) val likes: Long? = null,
    @ProtoNumber(25) val hasMusic: Boolean = false,
    @ProtoNumber(501) val fillermark: Boolean = false,
    @ProtoNumber(502) val summary: String? = null,
    @ProtoNumber(503) val previewUrl: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkAnimeWire(
    @ProtoNumber(1) val source: Long = 0,
    @ProtoNumber(2) val url: String = "",
    @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) val artist: String? = null,
    @ProtoNumber(5) val author: String? = null,
    @ProtoNumber(6) val description: String? = null,
    @ProtoNumber(7) val genre: List<String> = emptyList(),
    @ProtoNumber(8) val status: Int = 0,
    @ProtoNumber(9) val thumbnailUrl: String? = null,
    @ProtoNumber(13) val dateAdded: Long = 0,
    @ProtoNumber(16) val episodes: List<TachibkEpisodeWire> = emptyList(),
    @ProtoNumber(17) val categories: List<Long> = emptyList(),
    @ProtoNumber(18) val tracking: List<TachibkTrackingWire> = emptyList(),
    @ProtoNumber(100) val favorite: Boolean = true,
    @ProtoNumber(101) val episodeFlags: Int = 0,
    @ProtoNumber(103) val viewerFlags: Int = 0,
    @ProtoNumber(104) val history: List<TachibkHistoryWire> = emptyList(),
    @ProtoNumber(105) val updateStrategy: Int = 0,
    @ProtoNumber(106) val lastModifiedAt: Long = 0,
    @ProtoNumber(107) val favoriteModifiedAt: Long? = null,
    @ProtoNumber(108) val excludedScanlators: List<String> = emptyList(),
    @ProtoNumber(109) val version: Long = 0,
    @ProtoNumber(110) val notes: String = "",
    @ProtoNumber(111) val initialized: Boolean = false,
    @ProtoNumber(112) val memo: ByteArray = EMPTY_JSON_BYTES,
    @ProtoNumber(113) val nextUpdate: Long = 0,
    @ProtoNumber(114) val altTitles: List<String> = emptyList(),
    @ProtoNumber(115) val banner: String? = null,
    @ProtoNumber(116) val language: String? = null,
    @ProtoNumber(117) val contentRating: Int? = null,
    @ProtoNumber(118) val score: Int? = null,
    @ProtoNumber(119) val readingMode: Int? = null,
    @ProtoNumber(120) val votes: Int? = null,
    @ProtoNumber(121) val originalLanguage: String? = null,
    @ProtoNumber(122) val externalLinks: List<ByteArray> = emptyList(),
    @ProtoNumber(123) val trackers: List<TachibkStringPairWire> = emptyList(),
    @ProtoNumber(124) val views: Long? = null,
    @ProtoNumber(125) val likes: Long? = null,
    @ProtoNumber(126) val followers: Long? = null,
    @ProtoNumber(127) val extraInfo: List<ByteArray> = emptyList(),
    @ProtoNumber(500) val backgroundUrl: String? = null,
    @ProtoNumber(502) val parentId: Long? = null,
    @ProtoNumber(503) val id: Long? = null,
    @ProtoNumber(504) val seasonFlags: Long = 0,
    @ProtoNumber(505) val seasonNumber: Double = -1.0,
    @ProtoNumber(506) val seasonSourceOrder: Long = 0,
    @ProtoNumber(507) val fetchType: Int = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkEpisodeWire(
    @ProtoNumber(1) val url: String = "",
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val scanlator: String? = null,
    @ProtoNumber(4) val seen: Boolean = false,
    @ProtoNumber(5) val bookmark: Boolean = false,
    @ProtoNumber(6) val lastSecondSeen: Long = 0,
    @ProtoNumber(7) val dateFetch: Long = 0,
    @ProtoNumber(8) val dateUpload: Long = 0,
    @ProtoNumber(9) val episodeNumber: Float = 0f,
    @ProtoNumber(10) val sourceOrder: Long = 0,
    @ProtoNumber(11) val lastModifiedAt: Long = 0,
    @ProtoNumber(12) val version: Long = 0,
    @ProtoNumber(13) val memo: ByteArray = EMPTY_JSON_BYTES,
    @ProtoNumber(16) val totalSeconds: Long = 0,
    @ProtoNumber(501) val fillermark: Boolean = false,
    @ProtoNumber(502) val summary: String? = null,
    @ProtoNumber(503) val previewUrl: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkCategoryWire(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val order: Long = 0,
    @ProtoNumber(3) val id: Long = 0,
    @ProtoNumber(100) val flags: Long = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkTrackingWire(
    @ProtoNumber(1) val syncId: Int = 0,
    @ProtoNumber(2) val libraryId: Long = 0,
    @ProtoNumber(3) val mediaIdInt: Int = 0,
    @ProtoNumber(4) val trackingUrl: String = "",
    @ProtoNumber(5) val title: String = "",
    @ProtoNumber(6) val lastChapterRead: Float = 0f,
    @ProtoNumber(7) val totalChapters: Int = 0,
    @ProtoNumber(8) val score: Float = 0f,
    @ProtoNumber(9) val status: Int = 0,
    @ProtoNumber(10) val startedReadingDate: Long = 0,
    @ProtoNumber(11) val finishedReadingDate: Long = 0,
    @ProtoNumber(12) val private: Boolean = false,
    @ProtoNumber(100) val mediaId: Long = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkHistoryWire(
    @ProtoNumber(1) val url: String = "",
    @ProtoNumber(2) val lastRead: Long = 0,
    @ProtoNumber(3) val readDuration: Long = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkSourceWire(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val sourceId: Long = 0,
    @ProtoNumber(3) val language: String = "",
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkStringPairWire(
    @ProtoNumber(1) val key: String = "",
    @ProtoNumber(2) val value: String = "",
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkPreferenceWire(
    @ProtoNumber(1) val key: String = "",
    @ProtoNumber(2) val value: TachibkPreferenceValueWire = TachibkPreferenceValueWire(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkPreferenceValueWire(
    @ProtoNumber(1) val type: String = STRING_PREFERENCE_SERIAL_NAME,
    @ProtoNumber(2) val value: ByteArray = EMPTY_JSON_BYTES,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkSourcePreferencesWire(
    @ProtoNumber(1) val sourceKey: String = "",
    @ProtoNumber(2) val prefs: List<TachibkPreferenceWire> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkExtensionRepoWire(
    @ProtoNumber(1) val baseUrl: String = "",
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val shortName: String? = null,
    @ProtoNumber(4) val website: String = "",
    @ProtoNumber(5) val signingKeyFingerprint: String = "",
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkExtensionWire(
    @ProtoNumber(1) val packageName: String = "",
    @ProtoNumber(2) val apk: ByteArray = byteArrayOf(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkSavedSearchWire(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val query: String = "",
    @ProtoNumber(3) val filterList: String = "",
    @ProtoNumber(4) val source: Long = 0,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkFeedWire(
    @ProtoNumber(1) val source: Long = 0,
    @ProtoNumber(2) val global: Boolean = true,
    @ProtoNumber(9) val savedSearch: TachibkSavedSearchWire? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TachibkCustomButtonWire(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val script: String = "",
    @ProtoNumber(3) val position: Int = 0,
)

data class BackupProtoMessage(val rootFieldNumber: Int, val payload: ByteArray, val wireType: Int = WIRE_LENGTH_DELIMITED)

interface BackupProtoMapper {
    fun messages(backup: FolioBackup, target: ExportTargetProfile): Sequence<BackupProtoMessage>

    /** Reads an uncompressed protobuf stream one top-level child at a time. */
    fun read(input: InputStream, kindGuard: BackupWireKind = BackupWireKind.AUTO): FolioBackup =
        BackupProtoMapperImpl().read(input, kindGuard)
}

enum class BackupWireKind { AUTO, MIHON, ANIYOMI, LEGACY_ANIYOMI, ANIKKU }

typealias TachibkKindGuard = BackupWireKind

/**
 * Wire protocol mapper. Each sequence element is one independently encoded root child, allowing
 * callers to write large backups directly to a stream without materializing the root message.
 */
@OptIn(ExperimentalSerializationApi::class)
class BackupProtoMapperImpl : BackupProtoMapper {
    override fun messages(backup: FolioBackup, target: ExportTargetProfile): Sequence<BackupProtoMessage> = sequence {
        require(target != ExportTargetProfile.KOTATSU_ZIP) { "Kotatsu ZIP backups use KotatsuBackupCodec" }
        val includeAnime = target in ANIME_TARGETS || target == ExportTargetProfile.FOLIO_UNIVERSAL
        val includeAnimeRoot = includeAnime
        val isAnikku = target == ExportTargetProfile.ANIKKU

        if (target == ExportTargetProfile.ANIYOMI_ANIMETAIL || target == ExportTargetProfile.FOLIO_UNIVERSAL) {
            yield(BackupProtoMessage(rootFieldNumber = 500, payload = byteArrayOf(0), wireType = WIRE_VARINT))
        }

        backup.media.forEach { media ->
            when (val item = media.item) {
                is MangaItem -> yield(message(1, media.toMangaWire(item)))
                is AnimeItem -> if (includeAnimeRoot) {
                    yield(message(if (isAnikku) 3 else 501, media.toAnimeWire(item)))
                }
            }
        }

        backup.categories.forEach { yield(message(2, it.toWire())) }
        backup.sources.forEach { yield(message(101, it.toWire())) }
        if (target in MIHON_FAMILY_TARGETS) {
            backup.brokenSources.forEach { yield(BackupProtoMessage(100, it)) }
        }

        val supportsPreferences = target in PREFERENCE_TARGETS
        if (supportsPreferences) {
            backup.preferences.forEach { yield(message(104, it.toWire())) }
            backup.sourcePreferences.forEach { yield(message(105, it.toWire())) }
        }

        if (target in EXTENSION_STORE_TARGETS && target != ExportTargetProfile.ANIKKU) {
            backup.extensionStores.forEach { yield(message(106, it.toWire())) }
        }

        if (target == ExportTargetProfile.TACHIYOMI_SY || target == ExportTargetProfile.KOMIKKU || target == ExportTargetProfile.FOLIO_UNIVERSAL) {
            backup.savedSearches.forEach { search ->
                yield(message(600, search.toWire()))
            }
        }
        if (target == ExportTargetProfile.KOMIKKU || target == ExportTargetProfile.FOLIO_UNIVERSAL) {
            backup.feeds.forEach { feed ->
                yield(message(610, feed.toWire()))
            }
        }

        if (includeAnimeRoot) {
            backup.animeCategories.forEach { yield(message(if (isAnikku) 4 else 502, it.toWire())) }
            backup.animeSources.forEach { yield(message(if (isAnikku) 103 else 503, it.toWire())) }
            val animeRepoField = if (isAnikku) 107 else 505
            backup.animeExtensionStores.forEach { yield(message(animeRepoField, it.toWire())) }

            if (target == ExportTargetProfile.ANIYOMI_ANIMETAIL || target == ExportTargetProfile.FOLIO_UNIVERSAL) {
                backup.extensions.forEach { yield(message(504, it.toWire())) }
                backup.customButtons.forEach { yield(message(506, it.toWire())) }
            } else if (isAnikku) {
                backup.extensions.forEach { yield(message(106, it.toWire())) }
                backup.customButtons.forEach { yield(message(109, it.toWire())) }
            }
        }
    }

    override fun read(input: InputStream, kindGuard: BackupWireKind): FolioBackup {
        val protobufInput = input.maybeGunzip()
        val backupManga = mutableListOf<TachibkMangaWire>()
        val backupCategories = mutableListOf<TachibkCategoryWire>()
        val brokenSources = mutableListOf<ByteArray>()
        val anikkuAnime = mutableListOf<TachibkAnimeWire>()
        val anikkuAnimeCategories = mutableListOf<TachibkCategoryWire>()
        val backupSources = mutableListOf<TachibkSourceWire>()
        val anikkuAnimeSources = mutableListOf<TachibkSourceWire>()
        val preferences = mutableListOf<TachibkPreferenceWire>()
        val sourcePreferences = mutableListOf<TachibkSourcePreferencesWire>()
        val field106 = mutableListOf<ByteArray>()
        val anikkuAnimeRepos = mutableListOf<TachibkExtensionRepoWire>()
        val anikkuButtons = mutableListOf<TachibkCustomButtonWire>()
        val anime = mutableListOf<TachibkAnimeWire>()
        val animeCategories = mutableListOf<TachibkCategoryWire>()
        val animeSources = mutableListOf<TachibkSourceWire>()
        val extensions = mutableListOf<TachibkExtensionWire>()
        val animeRepos = mutableListOf<TachibkExtensionRepoWire>()
        val buttons = mutableListOf<TachibkCustomButtonWire>()
        val savedSearches = mutableListOf<TachibkSavedSearchWire>()
        val feeds = mutableListOf<TachibkFeedWire>()
        val mangaRepos = mutableListOf<TachibkExtensionRepoWire>()
        var isLegacy: Boolean? = null

        while (true) {
            val tag = protobufInput.readVarintOrEof() ?: break
            val field = (tag ushr 3).toInt()
            val wireType = (tag and 7).toInt()
            if (field !in 1..MAX_PROTO_FIELD_NUMBER) throw IOException("Invalid protobuf field number: $field")
            if (field == 500 && wireType == WIRE_VARINT) {
                isLegacy = protobufInput.readVarintOrEof()?.let { it != 0L }
                    ?: throw IOException("Missing legacy discriminator value")
                continue
            }
            if (wireType != WIRE_LENGTH_DELIMITED) {
                protobufInput.skipWireValue(field, wireType)
                continue
            }

            if (field !in HANDLED_ROOT_FIELDS) {
                protobufInput.skipLengthDelimited()
                continue
            }

            val payload = protobufInput.readLengthDelimited()
            if (field == 100) {
                brokenSources += payload
                continue
            }
            when (field) {
                1 -> decodePayload(payload, TachibkMangaWire.serializer())?.let(backupManga::add)
                2 -> decodePayload(payload, TachibkCategoryWire.serializer())?.let(backupCategories::add)
                3 -> decodePayload(payload, TachibkAnimeWire.serializer())?.let(anikkuAnime::add)
                4 -> decodePayload(payload, TachibkCategoryWire.serializer())?.let(anikkuAnimeCategories::add)
                101 -> decodePayload(payload, TachibkSourceWire.serializer())?.let(backupSources::add)
                103 -> decodePayload(payload, TachibkSourceWire.serializer())?.let(anikkuAnimeSources::add)
                104 -> decodePayload(payload, TachibkPreferenceWire.serializer())?.let(preferences::add)
                105 -> decodePayload(payload, TachibkSourcePreferencesWire.serializer())?.let(sourcePreferences::add)
                106 -> field106 += payload
                107 -> decodePayload(payload, TachibkExtensionRepoWire.serializer())?.let(anikkuAnimeRepos::add)
                108 -> decodePayload(payload, TachibkExtensionRepoWire.serializer())?.let(mangaRepos::add)
                109 -> decodePayload(payload, TachibkCustomButtonWire.serializer())?.let(anikkuButtons::add)
                501 -> decodePayload(payload, TachibkAnimeWire.serializer())?.let(anime::add)
                502 -> decodePayload(payload, TachibkCategoryWire.serializer())?.let(animeCategories::add)
                503 -> decodePayload(payload, TachibkSourceWire.serializer())?.let(animeSources::add)
                504 -> decodePayload(payload, TachibkExtensionWire.serializer())?.let(extensions::add)
                505 -> decodePayload(payload, TachibkExtensionRepoWire.serializer())?.let(animeRepos::add)
                506 -> decodePayload(payload, TachibkCustomButtonWire.serializer())?.let(buttons::add)
                600 -> decodePayload(payload, TachibkSavedSearchWire.serializer())?.let(savedSearches::add)
                610 -> decodePayload(payload, TachibkFeedWire.serializer())?.let(feeds::add)
                else -> Unit
            }
        }

        return decode(
            TachibkBackupWire(
                backupManga = backupManga,
                backupCategories = backupCategories,
                backupBrokenSources = brokenSources,
                anikkuBackupAnime = anikkuAnime,
                anikkuBackupAnimeCategories = anikkuAnimeCategories,
                backupSources = backupSources,
                anikkuBackupAnimeSources = anikkuAnimeSources,
                backupPreferences = preferences,
                backupSourcePreferences = sourcePreferences,
                field106 = field106,
                anikkuAnimeExtensionRepos = anikkuAnimeRepos,
                anikkuCustomButtons = anikkuButtons,
                backupAnime = anime,
                backupAnimeCategories = animeCategories,
                backupAnimeSources = animeSources,
                backupExtensions = extensions,
                backupAnimeExtensionRepos = animeRepos,
                backupCustomButtons = buttons,
                backupSavedSearches = savedSearches,
                backupFeeds = feeds,
                isLegacy = isLegacy,
                backupMangaExtensionRepos = mangaRepos,
            ),
            kindGuard,
        )
    }

    fun decode(wire: TachibkBackupWire, kindGuard: TachibkKindGuard = TachibkKindGuard.AUTO): FolioBackup {
        val kind = resolveKind(wire, kindGuard)
        val lowTagAnimeLayout = kind == TachibkKindGuard.ANIKKU || kind == TachibkKindGuard.LEGACY_ANIYOMI
        val animeWire = if (lowTagAnimeLayout) wire.anikkuBackupAnime else wire.backupAnime
        val animeCategoriesWire = if (lowTagAnimeLayout) wire.anikkuBackupAnimeCategories else wire.backupAnimeCategories
        val animeSourcesWire = if (lowTagAnimeLayout) wire.anikkuBackupAnimeSources else wire.backupAnimeSources
        val animeReposWire = if (lowTagAnimeLayout) {
            wire.anikkuAnimeExtensionRepos
        } else {
            wire.backupAnimeExtensionRepos
        }
        val mangaStores = wire.backupMangaExtensionRepos.map { it.toDomain("MANGA_MIHON") } +
            if (kind == TachibkKindGuard.LEGACY_ANIYOMI || kind == TachibkKindGuard.ANIKKU) {
                emptyList()
            } else {
                wire.field106.mapNotNull { decodeRepo(it) }.map { it.toDomain("MANGA_MIHON") }
            }
        val legacyExtensions = if (kind == TachibkKindGuard.LEGACY_ANIYOMI || kind == TachibkKindGuard.ANIKKU) {
            wire.field106.mapNotNull { decodeExtension(it) }.map { it.toDomain() }
        } else {
            emptyList()
        }
        val extensions = if (kind == TachibkKindGuard.ANIKKU || kind == TachibkKindGuard.LEGACY_ANIYOMI) {
            legacyExtensions
        } else {
            wire.backupExtensions.map { it.toDomain() }
        }
        val animeBackups = animeWire.map { it.toDomain() }

        return FolioBackup(
            media = wire.backupManga.map { it.toDomain() } + animeBackups,
            categories = wire.backupCategories.map { it.toDomain() },
            animeCategories = animeCategoriesWire.map { it.toDomain() },
            sources = wire.backupSources.map { it.toDomain() },
            animeSources = animeSourcesWire.map { it.toDomain() },
            extensionStores = mangaStores,
            animeExtensionStores = animeReposWire.map { it.toDomain("ANIME_ANIYOMI") },
            extensions = extensions,
            preferences = wire.backupPreferences.mapNotNull { it.toDomain() },
            sourcePreferences = wire.backupSourcePreferences.map { it.toDomain() },
            savedSearches = wire.backupSavedSearches.map { it.toDomain() },
            feeds = wire.backupFeeds.map { it.toDomain() },
            customButtons = when {
                lowTagAnimeLayout -> wire.anikkuCustomButtons
                else -> wire.backupCustomButtons
            }.map { it.toDomain() },
            brokenSources = wire.backupBrokenSources,
            isLegacyAnimeFormat = kind == TachibkKindGuard.ANIKKU || kind == TachibkKindGuard.LEGACY_ANIYOMI,
        )
    }

    private fun resolveKind(wire: TachibkBackupWire, guard: TachibkKindGuard): TachibkKindGuard {
        if (guard != TachibkKindGuard.AUTO) return guard
        if (wire.isLegacy == true) return TachibkKindGuard.LEGACY_ANIYOMI
        if (wire.isLegacy == false) return TachibkKindGuard.ANIYOMI
        if (wire.anikkuBackupAnime.isNotEmpty() || wire.anikkuBackupAnimeCategories.isNotEmpty() ||
            wire.anikkuBackupAnimeSources.isNotEmpty() || wire.anikkuAnimeExtensionRepos.isNotEmpty() ||
            wire.anikkuCustomButtons.isNotEmpty()
        ) {
            return TachibkKindGuard.ANIKKU
        }
        if (wire.backupAnime.isNotEmpty() || wire.backupAnimeCategories.isNotEmpty() || wire.backupAnimeSources.isNotEmpty() ||
            wire.backupExtensions.isNotEmpty() || wire.backupAnimeExtensionRepos.isNotEmpty()
        ) {
            return TachibkKindGuard.ANIYOMI
        }
        if (wire.field106.any { decodeExtension(it) != null } && wire.field106.none { decodeRepo(it) != null }) {
            return TachibkKindGuard.LEGACY_ANIYOMI
        }
        return TachibkKindGuard.MIHON
    }

    private fun <T> decodePayload(payload: ByteArray, deserializer: DeserializationStrategy<T>): T? =
        runCatching { ProtoBuf.decodeFromByteArray(deserializer, payload) }.getOrNull()

    private fun message(field: Int, value: TachibkMangaWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkMangaWire.serializer(), value))
    private fun message(field: Int, value: TachibkAnimeWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkAnimeWire.serializer(), value))
    private fun message(field: Int, value: TachibkCategoryWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkCategoryWire.serializer(), value))
    private fun message(field: Int, value: TachibkSourceWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkSourceWire.serializer(), value))
    private fun message(field: Int, value: TachibkPreferenceWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkPreferenceWire.serializer(), value))
    private fun message(field: Int, value: TachibkSourcePreferencesWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkSourcePreferencesWire.serializer(), value))
    private fun message(field: Int, value: TachibkExtensionRepoWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkExtensionRepoWire.serializer(), value))
    private fun message(field: Int, value: TachibkExtensionWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkExtensionWire.serializer(), value))
    private fun message(field: Int, value: TachibkSavedSearchWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkSavedSearchWire.serializer(), value))
    private fun message(field: Int, value: TachibkFeedWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkFeedWire.serializer(), value))
    private fun message(field: Int, value: TachibkCustomButtonWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkCustomButtonWire.serializer(), value))

    private fun BackupMedia.toMangaWire(item: MangaItem) = TachibkMangaWire(
        source = item.sourceId,
        url = item.url,
        title = item.title,
        artist = item.artist,
        author = item.author,
        description = item.description,
        genre = item.genres,
        status = item.status,
        thumbnailUrl = item.thumbnailUrl,
        dateAdded = item.dateAdded,
        viewer = item.viewerFlags,
        chapters = chapters.map { it.toWire(chapterWireMetadata[it.id]) },
        categories = categoryIds.toList(),
        tracking = tracking.map { it.toWire() },
        favorite = item.favorite,
        chapterFlags = item.chapterFlags,
        viewerFlags = item.viewerFlags,
        history = history.mapNotNull { it.toWire(chapters, episodes) },
        updateStrategy = item.updateStrategy,
        lastModifiedAt = item.lastModifiedAt,
        favoriteModifiedAt = item.favoriteModifiedAt,
        excludedScanlators = item.excludedScanlators.toList(),
        notes = item.notes.orEmpty(),
        initialized = item.initialized,
        memo = memoBytes(item.memoJson),
        nextUpdate = item.nextUpdate,
        contentRating = mangaWireMetadata?.contentRating ?: item.contentRating?.toIntOrNull(),
        altTitles = mangaWireMetadata?.altTitles.orEmpty(),
        banner = mangaWireMetadata?.banner,
        language = mangaWireMetadata?.language,
        score = mangaWireMetadata?.score,
        readingMode = mangaWireMetadata?.readingMode,
        votes = mangaWireMetadata?.votes,
        originalLanguage = mangaWireMetadata?.originalLanguage,
        externalLinks = mangaWireMetadata?.externalLinks.orEmpty(),
        trackers = mangaWireMetadata?.trackers.orEmpty().map { TachibkStringPairWire(it.key, it.value) },
        views = mangaWireMetadata?.views,
        likes = mangaWireMetadata?.likes,
        followers = mangaWireMetadata?.followers,
        extraInfo = mangaWireMetadata?.extraInfo.orEmpty(),
    )

    private fun BackupMedia.toAnimeWire(item: AnimeItem) = TachibkAnimeWire(
        source = item.sourceId,
        url = item.url,
        title = item.title,
        artist = item.artist,
        author = item.author,
        description = item.description,
        genre = item.genres,
        status = item.status,
        thumbnailUrl = item.thumbnailUrl,
        dateAdded = item.dateAdded,
        episodes = episodes.map { it.toWire() },
        categories = categoryIds.toList(),
        tracking = tracking.map { it.toWire() },
        favorite = item.favorite,
        episodeFlags = item.chapterFlags,
        viewerFlags = item.viewerFlags,
        history = history.mapNotNull { it.toWire(chapters, episodes) },
        updateStrategy = item.updateStrategy,
        initialized = item.initialized,
        notes = item.notes.orEmpty(),
        excludedScanlators = item.excludedScanlators.toList(),
        lastModifiedAt = item.lastModifiedAt,
        favoriteModifiedAt = item.favoriteModifiedAt,
        memo = memoBytes(item.memoJson),
        nextUpdate = item.nextUpdate,
        contentRating = animeWireMetadata?.contentRating ?: item.contentRating?.toIntOrNull(),
        altTitles = animeWireMetadata?.altTitles.orEmpty(),
        banner = animeWireMetadata?.banner,
        language = animeWireMetadata?.language,
        score = animeWireMetadata?.score,
        readingMode = animeWireMetadata?.readingMode,
        votes = animeWireMetadata?.votes,
        originalLanguage = animeWireMetadata?.originalLanguage,
        externalLinks = animeWireMetadata?.externalLinks.orEmpty(),
        trackers = animeWireMetadata?.trackers.orEmpty().map { TachibkStringPairWire(it.key, it.value) },
        views = animeWireMetadata?.views,
        likes = animeWireMetadata?.likes,
        followers = animeWireMetadata?.followers,
        extraInfo = animeWireMetadata?.extraInfo.orEmpty(),
        backgroundUrl = backgroundUrl ?: item.backgroundUrl,
        parentId = parentId ?: item.parentId,
        id = item.id,
        seasonFlags = if (seasonFlags != 0) seasonFlags.toLong() else item.seasonFlags.toLong(),
        seasonNumber = if (seasonNumber != 0f) seasonNumber.toDouble() else item.seasonNumber.toDouble(),
        seasonSourceOrder = if (seasonSourceOrder != 0L) seasonSourceOrder else item.seasonSourceOrder,
        fetchType = if (fetchType != 0) fetchType else item.fetchType,
    )

    private fun MangaItem.toWireChapter(chapter: ChapterItem) = chapter.toWire()

    private fun ChapterItem.toWire(metadata: BackupChapterWireMetadata? = null) = TachibkChapterWire(
        url = url,
        name = name,
        scanlator = scanlator,
        read = read,
        bookmark = bookmark,
        lastPageRead = lastPageRead.toLong(),
        dateFetch = dateFetch,
        dateUpload = dateUpload,
        chapterNumber = chapterNumber,
        sourceOrder = sourceOrder,
        lastModifiedAt = lastModifiedAt,
        volume = metadata?.volume,
        number = metadata?.number,
        scanlators = metadata?.scanlators ?: scanlator?.let(::listOf).orEmpty(),
        language = metadata?.language,
        contentAccess = metadata?.contentAccess ?: 0,
        note = metadata?.note,
        unlockAt = metadata?.unlockAt,
        thumbnailUrl = metadata?.thumbnailUrl ?: thumbnailUrl,
        thumbnailAspectRatio = metadata?.thumbnailAspectRatio ?: 1.0,
        views = metadata?.views,
        likes = metadata?.likes,
        hasMusic = metadata?.hasMusic ?: false,
    )

    private fun EpisodeItem.toWire() = TachibkEpisodeWire(
        url = url,
        name = name,
        scanlator = scanlator,
        seen = seen,
        bookmark = bookmark,
        lastSecondSeen = lastSecondSeen,
        dateFetch = dateFetch,
        dateUpload = dateUpload,
        episodeNumber = chapterNumber,
        sourceOrder = sourceOrder,
        lastModifiedAt = lastModifiedAt,
        fillermark = fillermark,
        summary = summary,
        previewUrl = previewUrl,
        totalSeconds = totalSeconds,
    )

    private fun TrackingRecord.toWire() = TachibkTrackingWire(
        syncId = syncId.toInt(),
        libraryId = libraryId,
        mediaIdInt = mediaId.toInt(),
        mediaId = mediaId,
        trackingUrl = trackingUrl,
        title = title,
        lastChapterRead = lastProgress,
        totalChapters = totalUnits,
        score = score,
        status = status,
        startedReadingDate = startedDate,
        finishedReadingDate = finishedDate,
    )

    private fun ReadingHistory.toWire(chapters: List<ChapterItem>, episodes: List<EpisodeItem>): TachibkHistoryWire? {
        val url = when (mediaType) {
            MediaType.MANGA -> chapters.firstOrNull { it.id == chapterOrEpisodeId }?.url
            MediaType.ANIME -> episodes.firstOrNull { it.id == chapterOrEpisodeId }?.url
        } ?: return null
        return TachibkHistoryWire(url = url, lastRead = lastReadEpochMs, readDuration = readDurationMs)
    }

    private fun BackupMedia.toDomainManga(item: TachibkMangaWire): BackupMedia {
        val mediaId = stableId("${item.source}:${item.url}")
        val manga = MangaItem(
            id = mediaId,
            sourceId = item.source,
            url = item.url,
            title = item.title,
            artist = item.artist,
            author = item.author,
            description = item.description,
            genres = item.genre,
            status = item.status,
            thumbnailUrl = item.thumbnailUrl,
            favorite = item.favorite,
            dateAdded = item.dateAdded,
            favoriteModifiedAt = item.favoriteModifiedAt ?: 0,
            lastModifiedAt = item.lastModifiedAt,
            viewerFlags = item.viewerFlags ?: item.viewer,
            chapterFlags = item.chapterFlags,
            updateStrategy = item.updateStrategy,
            initialized = item.initialized,
            notes = item.notes,
            memoJson = safeMemoJson(item.memo),
            nextUpdate = item.nextUpdate,
            excludedScanlators = item.excludedScanlators.toSet(),
            contentRating = item.contentRating?.toString(),
        )
        val chapters = item.chapters.map { it.toDomain(mediaId, item.source) }
        return BackupMedia(
            item = manga,
            chapters = chapters,
            categoryIds = item.categories.toSet(),
            tracking = item.tracking.map { it.toDomain(mediaId) },
            history = item.history.mapNotNull { it.toDomain(mediaId, chapters, emptyList(), MediaType.MANGA) },
            mangaWireMetadata = item.toBackupMetadata(),
            chapterWireMetadata = item.chapters.zip(chapters).associate { (wire, chapter) ->
                chapter.id to wire.toBackupMetadata()
            },
        )
    }

    private fun TachibkAnimeWire.toDomain(): BackupMedia {
        val mediaId = id?.takeIf { it != 0L } ?: stableId("$source:$url")
        val anime = AnimeItem(
            id = mediaId,
            sourceId = source,
            url = url,
            title = title,
            artist = artist,
            author = author,
            description = description,
            genres = genre,
            status = status,
            thumbnailUrl = thumbnailUrl,
            favorite = favorite,
            dateAdded = dateAdded,
            favoriteModifiedAt = favoriteModifiedAt ?: 0,
            lastModifiedAt = lastModifiedAt,
            viewerFlags = viewerFlags,
            chapterFlags = episodeFlags,
            updateStrategy = updateStrategy,
            initialized = initialized,
            notes = notes,
            memoJson = safeMemoJson(memo),
            nextUpdate = nextUpdate,
            excludedScanlators = excludedScanlators.toSet(),
            contentRating = contentRating?.toString(),
            backgroundUrl = backgroundUrl,
            seasonFlags = seasonFlags.toInt(),
            seasonNumber = seasonNumber.toFloat(),
            seasonSourceOrder = seasonSourceOrder,
            fetchType = fetchType,
            parentId = parentId,
        )
        val episodes = episodes.map { it.toDomain(mediaId) }
        return BackupMedia(
            item = anime,
            episodes = episodes,
            categoryIds = categories.toSet(),
            tracking = tracking.map { it.toDomain(mediaId) },
            history = history.mapNotNull { it.toDomain(mediaId, emptyList(), episodes, MediaType.ANIME) },
            backgroundUrl = backgroundUrl,
            seasonFlags = seasonFlags.toInt(),
            seasonNumber = seasonNumber.toFloat(),
            seasonSourceOrder = seasonSourceOrder,
            fetchType = fetchType,
            parentId = parentId,
            animeWireMetadata = toBackupMetadata(),
        )
    }

    private fun TachibkMangaWire.toDomain() = BackupMedia(
        item = MangaItem(id = stableId("$source:$url"), sourceId = source, url = url, title = title),
    ).toDomainManga(this)

    private fun TachibkMangaWire.toBackupMetadata() = BackupMihonMediaWireMetadata(
        altTitles = altTitles,
        banner = banner,
        language = language,
        contentRating = contentRating,
        score = score,
        readingMode = readingMode,
        votes = votes,
        originalLanguage = originalLanguage,
        externalLinks = externalLinks,
        trackers = trackers.map { BackupStringPair(it.key, it.value) },
        views = views,
        likes = likes,
        followers = followers,
        extraInfo = extraInfo,
    )

    private fun TachibkChapterWire.toBackupMetadata() = BackupChapterWireMetadata(
        volume = volume,
        number = number,
        scanlators = scanlators,
        language = language,
        contentAccess = contentAccess,
        note = note,
        unlockAt = unlockAt,
        thumbnailUrl = thumbnailUrl,
        thumbnailAspectRatio = thumbnailAspectRatio,
        views = views,
        likes = likes,
        hasMusic = hasMusic,
    )

    private fun TachibkAnimeWire.toBackupMetadata() = BackupMihonMediaWireMetadata(
        altTitles = altTitles,
        banner = banner,
        language = language,
        contentRating = contentRating,
        score = score,
        readingMode = readingMode,
        votes = votes,
        originalLanguage = originalLanguage,
        externalLinks = externalLinks,
        trackers = trackers.map { BackupStringPair(it.key, it.value) },
        views = views,
        likes = likes,
        followers = followers,
        extraInfo = extraInfo,
    )

    private fun TachibkChapterWire.toDomain(mediaId: Long, sourceId: Long) = ChapterItem(
        id = stableId("$sourceId:$url"),
        mediaId = mediaId,
        url = url,
        name = name,
        scanlator = scanlator ?: scanlators.takeIf { it.isNotEmpty() }?.joinToString(", "),
        read = read,
        bookmark = bookmark,
        lastPageRead = lastPageRead.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
        dateFetch = dateFetch,
        dateUpload = dateUpload,
        chapterNumber = chapterNumber,
        sourceOrder = sourceOrder,
        lastModifiedAt = lastModifiedAt,
        thumbnailUrl = thumbnailUrl,
    )

    private fun TachibkEpisodeWire.toDomain(mediaId: Long) = EpisodeItem(
        id = stableId("$mediaId:$url"),
        mediaId = mediaId,
        url = url,
        name = name,
        scanlator = scanlator,
        read = seen,
        bookmark = bookmark,
        lastSecondSeen = lastSecondSeen,
        totalSeconds = totalSeconds,
        dateFetch = dateFetch,
        dateUpload = dateUpload,
        chapterNumber = episodeNumber,
        sourceOrder = sourceOrder,
        lastModifiedAt = lastModifiedAt,
        seen = seen,
        fillermark = fillermark,
        summary = summary,
        previewUrl = previewUrl,
    )

    private fun TachibkHistoryWire.toDomain(
        mediaId: Long,
        chapters: List<ChapterItem>,
        episodes: List<EpisodeItem>,
        mediaType: MediaType,
    ): ReadingHistory? {
        val readingUnitId = when (mediaType) {
            MediaType.MANGA -> chapters.firstOrNull { it.url == url }?.id
            MediaType.ANIME -> episodes.firstOrNull { it.url == url }?.id
        } ?: return null
        return ReadingHistory(mediaId, readingUnitId, lastRead, readDuration, mediaType)
    }

    private fun TachibkTrackingWire.toDomain(mediaId: Long) = TrackingRecord(
        syncId = syncId.toLong(),
        libraryId = libraryId,
        mediaId = mediaId,
        trackingUrl = trackingUrl,
        title = title,
        lastProgress = lastChapterRead,
        totalUnits = totalChapters,
        score = score,
        status = status,
        startedDate = startedReadingDate,
        finishedDate = finishedReadingDate,
    )

    private fun TachibkCategoryWire.toDomain() = com.folio.core.domain.model.Category(
        id = id,
        name = name,
        order = order.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
        flags = flags.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
    )
    private fun com.folio.core.domain.model.Category.toWire() = TachibkCategoryWire(
        name = name,
        order = order.toLong(),
        id = id,
        flags = flags.toLong(),
    )

    private fun BackupSource.toWire() = TachibkSourceWire(name = name, sourceId = id, language = language)
    private fun TachibkSourceWire.toDomain() = BackupSource(sourceId, name, language)

    private fun BackupPreference.toWire(): TachibkPreferenceWire {
        val value = ProtoBuf.encodeToByteArray(TachibkPreferenceStringWire.serializer(), TachibkPreferenceStringWire(value))
        return TachibkPreferenceWire(
            key = key,
            value = TachibkPreferenceValueWire(type = STRING_PREFERENCE_SERIAL_NAME, value = value),
        )
    }

    private fun TachibkPreferenceWire.toDomain(): BackupPreference? {
        val decoded = runCatching {
            when {
                value.type.endsWith("StringPreferenceValue") -> ProtoBuf.decodeFromByteArray(TachibkPreferenceStringWire.serializer(), value.value).value
                value.type.endsWith("BooleanPreferenceValue") -> ProtoBuf.decodeFromByteArray(TachibkPreferenceBooleanWire.serializer(), value.value).value.toString()
                value.type.endsWith("IntPreferenceValue") -> ProtoBuf.decodeFromByteArray(TachibkPreferenceIntWire.serializer(), value.value).value.toString()
                value.type.endsWith("LongPreferenceValue") -> ProtoBuf.decodeFromByteArray(TachibkPreferenceLongWire.serializer(), value.value).value.toString()
                value.type.endsWith("FloatPreferenceValue") -> ProtoBuf.decodeFromByteArray(TachibkPreferenceFloatWire.serializer(), value.value).value.toString()
                else -> value.value.decodeToString()
            }
        }.getOrNull() ?: return null
        return BackupPreference(key, decoded)
    }

    private fun BackupSourcePreferences.toWire() = TachibkSourcePreferencesWire(
        sourceKey = sourceId.toString(),
        prefs = values.map { it.toWire() },
    )

    private fun TachibkSourcePreferencesWire.toDomain() = BackupSourcePreferences(
        sourceId = sourceKey.toLongOrNull() ?: stableId(sourceKey),
        values = prefs.mapNotNull { it.toDomain() },
    )

    private fun BackupSavedSearch.toWire() = TachibkSavedSearchWire(name, query, filterList, source)

    private fun TachibkSavedSearchWire.toDomain() = BackupSavedSearch(name, query, filterList, source)

    private fun BackupFeed.toWire() = TachibkFeedWire(source, global, savedSearch?.toWire())

    private fun TachibkFeedWire.toDomain() = BackupFeed(source, global, savedSearch?.toDomain())

    private fun BackupExtensionStore.toWire() = TachibkExtensionRepoWire(
        baseUrl = url,
        name = name,
        shortName = shortName,
        website = website ?: url,
        signingKeyFingerprint = signingKeyFingerprint.orEmpty(),
    )

    private fun TachibkExtensionRepoWire.toDomain(type: String) = BackupExtensionStore(
        url = baseUrl,
        name = name,
        type = type,
        shortName = shortName,
        website = website,
        signingKeyFingerprint = signingKeyFingerprint.takeIf(String::isNotBlank),
    )

    private fun BackupExtension.toWire() = TachibkExtensionWire(packageName, apk ?: byteArrayOf())
    private fun TachibkExtensionWire.toDomain() = BackupExtension(packageName, apk)

    private fun BackupCustomButton.toWire() = TachibkCustomButtonWire(name, script, position)
    private fun TachibkCustomButtonWire.toDomain() = BackupCustomButton(name, script, position)

    private fun decodeRepo(payload: ByteArray) = runCatching {
        ProtoBuf.decodeFromByteArray(TachibkExtensionRepoWire.serializer(), payload)
    }.getOrNull()?.takeIf { it.baseUrl.isNotBlank() }

    private fun decodeExtension(payload: ByteArray) = runCatching {
        ProtoBuf.decodeFromByteArray(TachibkExtensionWire.serializer(), payload)
    }.getOrNull()?.takeIf { it.packageName.isNotBlank() }

    private fun memoBytes(value: String?): ByteArray = value?.takeIf { it.isNotBlank() }?.toByteArray(Charsets.UTF_8) ?: EMPTY_JSON_BYTES

    private fun safeMemoJson(bytes: ByteArray): String {
        val value = bytes.decodeToString().trim()
        return value.ifBlank { "{}" }
    }

    private fun stableId(value: String): Long {
        val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return ByteBuffer.wrap(bytes, 0, Long.SIZE_BYTES).long
    }

    private fun message(field: Int, value: TachibkChapterWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkChapterWire.serializer(), value))
    private fun message(field: Int, value: TachibkEpisodeWire) = BackupProtoMessage(field, ProtoBuf.encodeToByteArray(TachibkEpisodeWire.serializer(), value))
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class TachibkPreferenceStringWire(@ProtoNumber(1) val value: String = "")

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class TachibkPreferenceBooleanWire(@ProtoNumber(1) val value: Boolean = false)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class TachibkPreferenceIntWire(@ProtoNumber(1) val value: Int = 0)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class TachibkPreferenceLongWire(@ProtoNumber(1) val value: Long = 0)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class TachibkPreferenceFloatWire(@ProtoNumber(1) val value: Float = 0f)

private val ANIME_TARGETS = setOf(ExportTargetProfile.ANIYOMI_ANIMETAIL, ExportTargetProfile.ANIKKU)
private val EXTENSION_STORE_TARGETS = setOf(
    ExportTargetProfile.FOLIO_UNIVERSAL,
    ExportTargetProfile.MIHON,
    ExportTargetProfile.KOMIKKU,
    ExportTargetProfile.TACHIYOMI_SY,
    ExportTargetProfile.ANIYOMI_ANIMETAIL,
)
private val PREFERENCE_TARGETS = setOf(
    ExportTargetProfile.FOLIO_UNIVERSAL,
    ExportTargetProfile.MIHON,
    ExportTargetProfile.KOMIKKU,
    ExportTargetProfile.TACHIYOMI_SY,
    ExportTargetProfile.YOKAI_J2K,
    ExportTargetProfile.ANIYOMI_ANIMETAIL,
    ExportTargetProfile.ANIKKU,
)
private val MIHON_FAMILY_TARGETS = setOf(
    ExportTargetProfile.FOLIO_UNIVERSAL,
    ExportTargetProfile.MIHON,
    ExportTargetProfile.KOMIKKU,
    ExportTargetProfile.TACHIYOMI_SY,
    ExportTargetProfile.YOKAI_J2K,
)
private val EMPTY_JSON_BYTES = "{}".toByteArray(Charsets.UTF_8)
private const val STRING_PREFERENCE_SERIAL_NAME = "eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue"
private const val WIRE_VARINT = 0
private const val WIRE_FIXED64 = 1
private const val WIRE_LENGTH_DELIMITED = 2
private const val WIRE_START_GROUP = 3
private const val WIRE_END_GROUP = 4
private const val WIRE_FIXED32 = 5
private const val GZIP_HEADER_SIZE = 2
private const val GZIP_MAGIC_1 = 0x1f
private const val GZIP_MAGIC_2 = 0x8b
private const val MAX_PROTO_FIELD_NUMBER = 0x1fffffff
private const val MAX_NESTED_MESSAGE_BYTES = 64 * 1024 * 1024
private val HANDLED_ROOT_FIELDS = setOf(1, 2, 3, 4, 100, 101, 103, 104, 105, 106, 107, 108, 109, 501, 502, 503, 504, 505, 506, 600, 610)

private fun InputStream.readVarintOrEof(): Long? {
    val first = read()
    if (first < 0) return null
    return readVarint(first)
}

private fun InputStream.maybeGunzip(): InputStream {
    val pushback = PushbackInputStream(this, GZIP_HEADER_SIZE)
    val first = pushback.read()
    val second = pushback.read()
    if (second >= 0) pushback.unread(second)
    if (first >= 0) pushback.unread(first)
    return if (first == GZIP_MAGIC_1 && second == GZIP_MAGIC_2) GZIPInputStream(pushback) else pushback
}

private fun InputStream.readVarint(firstByte: Int): Long {
    var value = (firstByte and 0x7f).toLong()
    if ((firstByte and 0x80) == 0) return value
    var shift = 7
    while (shift < 64) {
        val next = read()
        if (next < 0) throw IOException("Truncated protobuf varint")
        if (shift == 63 && (next and 0xfe) != 0) throw IOException("Protobuf varint exceeds 64 bits")
        value = value or ((next and 0x7f).toLong() shl shift)
        if ((next and 0x80) == 0) return value
        shift += 7
    }
    throw IOException("Malformed protobuf varint")
}

private fun InputStream.readLengthDelimited(): ByteArray {
    val length = readVarintOrEof() ?: throw IOException("Missing protobuf length")
    if (length < 0 || length > MAX_NESTED_MESSAGE_BYTES) throw IOException("Unsupported protobuf message length: $length")
    val payload = ByteArray(length.toInt())
    var offset = 0
    while (offset < payload.size) {
        val count = read(payload, offset, payload.size - offset)
        if (count < 0) throw IOException("Truncated protobuf message")
        if (count == 0) continue
        offset += count
    }
    return payload
}

private fun InputStream.skipLengthDelimited() {
    val length = readVarintOrEof() ?: throw IOException("Missing protobuf length")
    if (length < 0) throw IOException("Negative protobuf length")
    skipFully(length)
}

private fun InputStream.skipWireValue(fieldNumber: Int, wireType: Int, depth: Int = 0) {
    when (wireType) {
        WIRE_VARINT -> readVarintOrEof() ?: throw IOException("Truncated protobuf varint")
        WIRE_FIXED64 -> skipFully(Long.SIZE_BYTES.toLong())
        WIRE_LENGTH_DELIMITED -> skipLengthDelimited()
        WIRE_START_GROUP -> skipGroup(fieldNumber, depth + 1)
        WIRE_END_GROUP -> Unit
        WIRE_FIXED32 -> skipFully(Int.SIZE_BYTES.toLong())
        else -> throw IOException("Invalid protobuf wire type: $wireType")
    }
}

private fun InputStream.skipGroup(startFieldNumber: Int, depth: Int = 1) {
    if (depth > MAX_PROTO_GROUP_DEPTH) throw IOException("Protobuf group nesting limit exceeded")
    while (true) {
        val tag = readVarintOrEof() ?: throw IOException("Unterminated protobuf group")
        val fieldNumber = (tag ushr 3).toInt()
        val wireType = (tag and 7).toInt()
        if (fieldNumber == 0) throw IOException("Invalid protobuf field number 0")
        if (wireType == WIRE_END_GROUP) {
            if (fieldNumber != startFieldNumber) throw IOException("Mismatched protobuf end group")
            return
        }
        skipWireValue(fieldNumber, wireType, depth)
    }
}

private const val MAX_PROTO_GROUP_DEPTH = 64

private fun InputStream.skipFully(byteCount: Long) {
    var remaining = byteCount
    val buffer = ByteArray(8192)
    while (remaining > 0) {
        val skipped = skip(remaining)
        if (skipped > 0) {
            remaining -= skipped
            continue
        }
        val readCount = read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (readCount < 0) throw IOException("Truncated protobuf field")
        remaining -= if (readCount == 0) {
            if (read() < 0) throw IOException("Truncated protobuf field")
            1
        } else {
            readCount.toLong()
        }
    }
}
