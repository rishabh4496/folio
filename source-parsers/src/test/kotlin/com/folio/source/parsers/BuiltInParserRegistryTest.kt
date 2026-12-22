package com.folio.source.parsers

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.network.FolioNetworkConfig
import com.folio.core.network.PersistentCookieJar
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BuiltInParserRegistryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun registryExposesEveryCompiledInSource() {
        val bundles = ParserBundleProvider()
        val loaderContext = FolioMangaLoaderContext(
            context,
            OkHttpClient(),
            PersistentCookieJar(context),
            FolioNetworkConfig(),
            bundles,
        )
        val sources = BuiltInParserRegistry(context, bundles, loaderContext).allSources(includeAdult = true)

        assertEquals(bundles.current.sources.size, sources.size)
        assertEquals(sources.size, sources.map { it.descriptor.id }.distinct().size)
        assertTrue("Expected 1,000+ compiled-in source entries", sources.size >= 1_000)
    }

    @Test
    fun languageDefaultsAndAdultGateAreApplied() {
        assertTrue(isEnabledByDefault("en", "fr"))
        assertTrue(isEnabledByDefault("fr", "fr"))
        assertFalse(isEnabledByDefault("all", "fr"))
        assertFalse(isEnabledByDefault("ja", "fr"))
        assertEquals(SourceContentRating.ADULT, sourceContentRating(org.koitharu.kotatsu.parsers.model.ContentType.HENTAI))
        assertEquals(SourceContentRating.SUGGESTIVE, sourceContentRating(org.koitharu.kotatsu.parsers.model.ContentType.DOUJINSHI))
        assertEquals(SourceContentRating.SAFE, sourceContentRating(org.koitharu.kotatsu.parsers.model.ContentType.MANGA))

        val bundles = ParserBundleProvider()
        val loaderContext = FolioMangaLoaderContext(
            context,
            OkHttpClient(),
            PersistentCookieJar(context),
            FolioNetworkConfig(),
            bundles,
        )
        val defaultSources = BuiltInParserRegistry(context, bundles, loaderContext).allSources()
        assertTrue(defaultSources.filter { it.descriptor.contentRating == SourceContentRating.ADULT }.none { it.descriptor.enabled })
        assertTrue(defaultSources.any { it.descriptor.language.equals("en", true) && it.descriptor.enabled })
    }

    @Test
    fun itemRatingPolicyBlocksAdultItemsAndDisabledSourcesAcrossOperations() {
        val enabledWithoutAdult = ParserSourceAccessPolicy(enabled = true, includeAdult = false)

        assertTrue(enabledWithoutAdult.canAccess("SAFE"))
        assertTrue(enabledWithoutAdult.canAccess(null))
        assertFalse(enabledWithoutAdult.canAccess("ADULT"))
        assertThrows(IllegalStateException::class.java) { enabledWithoutAdult.requireAccess("ADULT") }

        val disabledSource = ParserSourceAccessPolicy(enabled = false, includeAdult = true)
        assertFalse(disabledSource.canAccess("SAFE"))
        assertThrows(IllegalStateException::class.java) { disabledSource.requireAccess("SAFE") }

        val enabledWithAdult = ParserSourceAccessPolicy(enabled = true, includeAdult = true)
        assertTrue(enabledWithAdult.canAccess("ADULT"))
    }
}
