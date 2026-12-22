@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.folio.source.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import okhttp3.OkHttpClient

class ExtensionRepoClientTest {
    private val client = ExtensionRepoClient(OkHttpClient())

    @Test
    fun parsesRepoJsonAndSigningFingerprint() {
        val fingerprint = "a".repeat(64)
        val metadata = client.parseRepoJson(
            """{"name":"Keiyoushi","index_v2":"https://example.org/index.pb","meta":{"signingKeyFingerprint":"$fingerprint"}}""",
        )

        assertEquals("Keiyoushi", metadata.name)
        assertEquals("https://example.org/index.pb", metadata.indexV2)
        assertEquals(fingerprint, metadata.signingKeyFingerprint)
    }

    @Test
    fun parsesMihonProtobufAndResolvesRelativeApkUrl() {
        val bytes = ProtoBuf.encodeToByteArray(
            StoreProto(
                name = "Keiyoushi",
                extensionList = ExtensionListProto(
                    listOf(
                        ExtensionProto(
                            name = "Example",
                            packageName = "eu.kanade.tachiyomi.extension.en.example",
                            resources = ResourcesProto("apk/example.apk", "icon.png"),
                            versionCode = 42,
                            versionName = "1.2.3",
                            contentWarning = WarningProto.NSFW,
                            sources = listOf(SourceProto(77, "Example", "en", "https://example.org")),
                        ),
                    ),
                ),
            ),
        )

        val result = client.parseProtobuf(bytes, "https://example.org/index.pb", "https://example.org/index.pb")

        assertEquals(1, result.size)
        assertEquals("eu.kanade.tachiyomi.extension.en.example", result.single().packageName)
        assertEquals("https://example.org/apk/example.apk", result.single().apkUrl)
        assertEquals(42L, result.single().versionCode)
        assertEquals(ContentRating.ADULT, result.single().contentRating)
        assertEquals(77L, result.single().sources.single().id)
    }

    @Test
    fun parsesLegacyIndexAndRatingFlags() {
        val index = """[{"name":"Safe","pkg":"example.safe","apk":"safe.apk","version":"1.0","code":1,"lang":"en","nsfw":0,"sources":[{"id":9,"name":"Safe source","lang":"en","baseUrl":"https://example.org"}]}]"""

        val result = client.parseLegacyJson(index, "https://example.org/index.min.json", "https://example.org/index.min.json")

        assertEquals(1, result.size)
        assertEquals("https://example.org/safe.apk", result.single().apkUrl)
        assertEquals(ContentRating.SAFE, result.single().contentRating)
        assertTrue(client.allowedByRating(result.single(), allowMixed = false, allowAdult = false))
    }

    @Test
    fun rejectsRepositorySigningKeyMismatchAndFiltersRatings() {
        assertThrows(IllegalArgumentException::class.java) {
            client.verifyFingerprint("a".repeat(64), "b".repeat(64))
        }
        val candidate = ExtensionCandidate(
            "example.adult", "Adult", "https://example.org/a.apk", 1, "1", ContentRating.ADULT,
            "en", emptyList(), "a".repeat(64), "https://example.org/index.pb",
        )
        assertFalse(client.allowedByRating(candidate, allowMixed = true, allowAdult = false))
        assertTrue(client.allowedByRating(candidate, allowMixed = false, allowAdult = true))
    }

    @Test
    fun parsesDefaultParserPluginManifest() {
        val parsed = ParserPluginManifestReader.parse(
            """{"repositories":[{"name":"Keiyoushi","url":"https://example.org/index.pb","type":"MANGA_MIHON"}],"parserPlugins":[{"name":"UMA","repository":"InvalidDavid/UMA","releaseApi":"https://api.github.com/repos/InvalidDavid/UMA/releases/latest","mirrors":["https://mirror.example/uma"]}]}""",
        )

        assertEquals("MANGA_MIHON", parsed.repositories.single().type)
        assertEquals("UMA", parsed.parserPlugins.single().name)
        assertEquals("https://mirror.example/uma", parsed.parserPlugins.single().mirrors.single())
        assertThrows(IllegalArgumentException::class.java) {
            ParserPluginManifestReader.parse(
                """{"repositories":[],"parserPlugins":[{"name":"Bad","repository":"bad","releaseApi":"http://bad","mirrors":[]}]}""",
            )
        }
    }
}

@Serializable
private data class StoreProto(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(101) val extensionList: ExtensionListProto? = null,
)

@Serializable
private data class ExtensionListProto(@ProtoNumber(1) val extensions: List<ExtensionProto> = emptyList())

@Serializable
private data class ExtensionProto(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val packageName: String = "",
    @ProtoNumber(3) val resources: ResourcesProto = ResourcesProto(),
    @ProtoNumber(5) val versionCode: Long = 0,
    @ProtoNumber(6) val versionName: String = "",
    @ProtoNumber(7) val contentWarning: WarningProto = WarningProto.UNSPECIFIED,
    @ProtoNumber(8) val sources: List<SourceProto> = emptyList(),
)

@Serializable
private data class ResourcesProto(@ProtoNumber(1) val apkUrl: String = "", @ProtoNumber(2) val iconUrl: String = "")

@Serializable
private data class SourceProto(
    @ProtoNumber(1) val id: Long = 0,
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val language: String = "und",
    @ProtoNumber(4) val homeUrl: String = "",
)

@Serializable
private enum class WarningProto { UNSPECIFIED, SAFE, MIXED, NSFW }
