package com.folio.app

import com.folio.core.domain.model.SourceContentRating
import com.folio.feature.settings.ContentFilter

internal fun ContentFilter.allows(
    rating: SourceContentRating,
    familyMode: Boolean,
): Boolean {
    if (familyMode && rating == SourceContentRating.ADULT) return false
    return when (this) {
        ContentFilter.SAFE -> rating == SourceContentRating.SAFE
        ContentFilter.MIXED -> rating != SourceContentRating.ADULT
        ContentFilter.ADULT -> true
    }
}
