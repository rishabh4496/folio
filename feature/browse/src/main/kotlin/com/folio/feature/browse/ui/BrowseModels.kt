package com.folio.feature.browse.ui

import com.folio.core.domain.model.SourceContentRating
import com.folio.core.domain.model.UnifiedSourceDescriptor
import java.util.Locale

enum class ExtensionAction { INSTALL, UPDATE, UNINSTALL }

enum class ExtensionActionState { READY, INSTALLING, UPDATING, UNINSTALLING, FAILED }

data class BrowseExtensionListing(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val language: String,
    val contentRating: SourceContentRating,
    val sourceCount: Int,
    val signingFingerprint: String?,
    val isInstalled: Boolean = false,
    val updateAvailable: Boolean = false,
    val actionState: ExtensionActionState = ExtensionActionState.READY,
    val repositoryName: String? = null,
) {
    init {
        require(packageName.isNotBlank())
        require(sourceCount >= 0)
        require(!updateAvailable || isInstalled)
    }
}

fun filterExtensionListings(
    listings: List<BrowseExtensionListing>,
    query: String = "",
    languages: Set<String> = emptySet(),
    ratings: Set<SourceContentRating> = emptySet(),
): List<BrowseExtensionListing> {
    val normalizedQuery = query.trim().lowercase(Locale.ROOT)
    return listings.filter { listing ->
        (
            normalizedQuery.isEmpty() ||
                listing.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                listing.packageName.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                listing.language.lowercase(Locale.ROOT).contains(normalizedQuery)
            ) &&
            (languages.isEmpty() || listing.language in languages) &&
            (ratings.isEmpty() || listing.contentRating in ratings)
    }.sortedBy { it.name.lowercase(Locale.ROOT) }
}

fun filterBuiltInSources(
    sources: List<UnifiedSourceDescriptor>,
    query: String = "",
    languages: Set<String> = emptySet(),
    enabledOnly: Boolean = false,
): List<UnifiedSourceDescriptor> {
    val normalizedQuery = query.trim().lowercase(Locale.ROOT)
    return sources.filter { source ->
        (!enabledOnly || source.enabled) &&
            (
                normalizedQuery.isEmpty() ||
                    source.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                    source.language.lowercase(Locale.ROOT).contains(normalizedQuery)
                ) &&
            (languages.isEmpty() || source.language in languages)
    }.sortedWith(compareByDescending<UnifiedSourceDescriptor> { it.enabled }.thenBy { it.name.lowercase(Locale.ROOT) })
}

fun extensionActions(listing: BrowseExtensionListing): List<ExtensionAction> = when (listing.actionState) {
    ExtensionActionState.INSTALLING, ExtensionActionState.UPDATING, ExtensionActionState.UNINSTALLING -> emptyList()
    ExtensionActionState.READY, ExtensionActionState.FAILED -> if (listing.isInstalled) {
        buildList {
            if (listing.updateAvailable) add(ExtensionAction.UPDATE)
            add(ExtensionAction.UNINSTALL)
        }
    } else {
        listOf(ExtensionAction.INSTALL)
    }
}
