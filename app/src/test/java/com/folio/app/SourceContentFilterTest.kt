package com.folio.app

import com.folio.core.domain.model.SourceContentRating
import com.folio.feature.settings.ContentFilter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceContentFilterTest {
    @Test
    fun safeAndMixedFiltersApplyToEverySourceRating() {
        assertTrue(ContentFilter.SAFE.allows(SourceContentRating.SAFE, familyMode = false))
        assertFalse(ContentFilter.SAFE.allows(SourceContentRating.SUGGESTIVE, familyMode = false))
        assertTrue(ContentFilter.MIXED.allows(SourceContentRating.MIXED, familyMode = false))
        assertTrue(ContentFilter.MIXED.allows(SourceContentRating.SUGGESTIVE, familyMode = false))
        assertFalse(ContentFilter.MIXED.allows(SourceContentRating.ADULT, familyMode = false))
    }

    @Test
    fun familyModeAlwaysHidesAdultRating() {
        assertFalse(ContentFilter.ADULT.allows(SourceContentRating.ADULT, familyMode = true))
        assertTrue(ContentFilter.ADULT.allows(SourceContentRating.MIXED, familyMode = true))
        assertTrue(ContentFilter.ADULT.allows(SourceContentRating.ADULT, familyMode = false))
    }
}
