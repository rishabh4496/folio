package com.folio.feature.browse.ui

import com.folio.core.domain.model.MediaType
import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.SourceKind
import com.folio.core.domain.model.UnifiedSourceDescriptor
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseModelsTest {
    @Test
    fun filtersByNameLanguageAndRatingInStableNameOrder() {
        val entries = listOf(
            listing("pkg.zeta", "Zeta Reader", "en", SourceContentRating.SAFE),
            listing("pkg.alpha", "Alpha Reader", "en", SourceContentRating.SAFE),
            listing("pkg.adult", "Alpha Adult", "en", SourceContentRating.ADULT),
            listing("pkg.ja", "Alpha Japanese", "ja", SourceContentRating.SAFE),
        )

        val result = filterExtensionListings(
            entries,
            query = " alpha ",
            languages = setOf("en"),
            ratings = setOf(SourceContentRating.SAFE),
        )

        assertEquals(listOf("pkg.alpha"), result.map(BrowseExtensionListing::packageName))
    }

    @Test
    fun actionsReflectInstallUpdateAndBusyStates() {
        assertEquals(
            listOf(ExtensionAction.INSTALL),
            extensionActions(listing("pkg.new", "New", installed = false)),
        )
        assertEquals(
            listOf(ExtensionAction.UPDATE, ExtensionAction.UNINSTALL),
            extensionActions(listing("pkg.update", "Update", installed = true, updateAvailable = true)),
        )
        assertEquals(
            listOf(ExtensionAction.UNINSTALL),
            extensionActions(listing("pkg.ready", "Ready", installed = true)),
        )
        assertEquals(
            emptyList<ExtensionAction>(),
            extensionActions(listing("pkg.busy", "Busy", state = ExtensionActionState.INSTALLING)),
        )
    }

    @Test
    fun filtersBuiltInSourcesByQueryLanguageAndEnabledState() {
        val sources = listOf(
            source("en").copy(id = 1L, name = "MangaDex", enabled = false),
            source("en").copy(id = 2L, name = "Comizy.io", enabled = true),
            source("it").copy(id = 3L, name = "MangaWorld", enabled = false),
        )

        assertEquals(
            listOf("Comizy.io", "MangaDex"),
            filterBuiltInSources(sources, languages = setOf("en")).map(UnifiedSourceDescriptor::name),
        )
        assertEquals(
            listOf("MangaDex"),
            filterBuiltInSources(sources, query = "manga", languages = setOf("en")).map(UnifiedSourceDescriptor::name),
        )
        assertEquals(
            listOf("Comizy.io"),
            filterBuiltInSources(sources, enabledOnly = true).map(UnifiedSourceDescriptor::name),
        )
        assertEquals(
            listOf("MangaWorld"),
            filterBuiltInSources(sources, query = "world").map(UnifiedSourceDescriptor::name),
        )
    }

    @Test
    fun preferredLanguageCodesMatchLocaleTagsAndDescriptorLabels() {
        val descriptors = listOf(
            source("en-US"),
            source("French"),
            source("ja"),
        )

        assertEquals(
            listOf("en-US", "French"),
            preferredSearchLanguageNames(setOf("en", "fr"), descriptors),
        )
    }

    private fun source(language: String) = UnifiedSourceDescriptor(
        id = language.hashCode().toLong(),
        name = language,
        language = language,
        mediaType = MediaType.MANGA,
        kind = SourceKind.BUILT_IN_MANGA,
    )

    private fun listing(
        packageName: String,
        name: String,
        language: String = "en",
        rating: SourceContentRating = SourceContentRating.SAFE,
        installed: Boolean = false,
        updateAvailable: Boolean = false,
        state: ExtensionActionState = ExtensionActionState.READY,
    ) = BrowseExtensionListing(
        packageName = packageName,
        name = name,
        versionName = "1.0",
        versionCode = 1,
        language = language,
        contentRating = rating,
        sourceCount = 1,
        signingFingerprint = "a".repeat(64),
        isInstalled = installed,
        updateAvailable = updateAvailable,
        actionState = state,
    )
}
