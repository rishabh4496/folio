package com.folio.feature.browse.ui

import com.folio.core.domain.model.SourceContentRating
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
