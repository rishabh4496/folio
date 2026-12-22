package com.folio.source.bridge

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionContentRatingPreferencesTest {
    @Test
    fun eachPreferenceAllowsOnlyItsRatingCeiling() {
        assertTrue(ExtensionContentRatingPreferences.allows(ContentRating.SAFE, ExtensionContentRatingLevel.SAFE))
        assertFalse(ExtensionContentRatingPreferences.allows(ContentRating.MIXED, ExtensionContentRatingLevel.SAFE))
        assertFalse(ExtensionContentRatingPreferences.allows(ContentRating.ADULT, ExtensionContentRatingLevel.MIXED))
        assertTrue(ExtensionContentRatingPreferences.allows(ContentRating.MIXED, ExtensionContentRatingLevel.MIXED))
        assertTrue(ExtensionContentRatingPreferences.allows(ContentRating.ADULT, ExtensionContentRatingLevel.ADULT))
    }
}
