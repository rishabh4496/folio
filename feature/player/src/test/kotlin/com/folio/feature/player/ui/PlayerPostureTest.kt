package com.folio.feature.player.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerPostureTest {
    @Test
    fun onlyTabletopUsesSeparatedControlDeck() {
        assertFalse(PlayerPosture.NORMAL.usesSeparateControlDeck())
        assertFalse(PlayerPosture.BOOK.usesSeparateControlDeck())
        assertTrue(PlayerPosture.TABLETOP.usesSeparateControlDeck())
    }
}
