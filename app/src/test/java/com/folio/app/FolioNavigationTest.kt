package com.folio.app

import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@OptIn(ExperimentalTestApi::class)
class FolioNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun serializableBackStackSurvivesSavedStateRestore() {
        val restorationTester = StateRestorationTester(composeRule)
        var restoredDestinations by mutableStateOf<List<NavKey>>(emptyList())

        restorationTester.setContent {
            val backStack = rememberNavBackStack(FolioDestination.Library, FolioDestination.Discover)
            SideEffect { restoredDestinations = backStack.toList() }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(listOf(FolioDestination.Library, FolioDestination.Discover), restoredDestinations)
        }

        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(listOf(FolioDestination.Library, FolioDestination.Discover), restoredDestinations)
        }
    }
}
