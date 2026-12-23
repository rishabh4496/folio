package com.folio.feature.settings

import com.folio.core.domain.model.SourceContentRating
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstRunSetupPolicyTest {
    @Test
    fun setupRequiresAtLeastOneLanguage() {
        assertFalse(FirstRunSetupPolicy.canComplete(emptySet()))
        assertTrue(FirstRunSetupPolicy.canComplete(setOf("en")))
    }

    @Test
    fun contentFilterNeverWidensPastSelectedMaximum() {
        assertTrue(FirstRunSetupPolicy.allows(SourceContentRating.SAFE, ContentFilter.SAFE))
        assertFalse(FirstRunSetupPolicy.allows(SourceContentRating.MIXED, ContentFilter.SAFE))
        assertTrue(FirstRunSetupPolicy.allows(SourceContentRating.SUGGESTIVE, ContentFilter.MIXED))
        assertFalse(FirstRunSetupPolicy.allows(SourceContentRating.ADULT, ContentFilter.MIXED))
        assertTrue(FirstRunSetupPolicy.allows(SourceContentRating.ADULT, ContentFilter.ADULT))
    }
}
