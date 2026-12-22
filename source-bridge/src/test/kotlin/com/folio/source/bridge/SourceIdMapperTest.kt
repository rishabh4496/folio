package com.folio.source.bridge

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceIdMapperTest {
    @Test
    fun kotatsuAliasWinsRegardlessOfExtensionRegistrationOrder() {
        val name = "Cross Fork Alias ${System.nanoTime()}"
        val language = "en-US"
        val legacyId = -7_100_001L
        val extensionId = -7_100_002L
        val kotatsuId = SourceIdMapper.forKotatsu(name)

        SourceIdMapper.register("$name!", "en_us", extensionId, legacyId)
        SourceIdMapper.register(name, language, kotatsuId, preferKotatsu = true)

        assertEquals(kotatsuId, SourceIdMapper.resolve(legacyId, name, language))
        assertEquals(kotatsuId, SourceIdMapper.forMihon(legacyId))
    }

    @Test
    fun aliasesRequireMatchingLanguageAndFallBackToOriginalId() {
        val name = "Language Scoped Alias ${System.nanoTime()}"
        val englishId = -7_200_001L
        val spanishId = -7_200_002L
        SourceIdMapper.register(name, "en", englishId, preferKotatsu = true)
        SourceIdMapper.register(name, "es", spanishId, preferKotatsu = true)

        assertEquals(englishId, SourceIdMapper.resolve(99, name, "en"))
        assertEquals(spanishId, SourceIdMapper.resolve(99, name, "es"))
        assertEquals(99L, SourceIdMapper.resolve(99, name, "fr"))
    }
}
