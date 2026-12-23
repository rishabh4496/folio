package com.folio.app.posture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature as TestFoldingFeature
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import com.folio.app.MainActivity
import com.folio.feature.player.ui.PlayerCallbacks
import com.folio.feature.player.ui.PlayerPosture
import com.folio.feature.player.ui.PlayerScreen
import com.folio.feature.player.ui.PlayerUiState
import com.folio.feature.player.ui.usesSeparateControlDeck
import com.folio.feature.reader.FolioReaderLayout
import com.folio.feature.reader.FolioReaderPage
import com.folio.feature.reader.FolioReaderScreen
import com.folio.feature.reader.FolioReaderSettings
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FoldableLayoutInstrumentedTest {
    private val composeRule = createAndroidComposeRule<MainActivity>()
    private val windowLayoutRule = WindowLayoutInfoPublisherRule()

    @get:Rule
    val rules: TestRule = RuleChain.outerRule(windowLayoutRule).around(composeRule)

    @Test
    fun halfOpenedVerticalHingeMapsToBookAndEnablesReaderSpread() {
        composeRule.setTestContent { FoldableLayoutProbe(composeRule.activity) }
        composeRule.waitForIdle()
        val feature = testFold(FoldingFeature.Orientation.VERTICAL)
        windowLayoutRule.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(feature)))
        composeRule.waitForIdle()

        composeRule.waitUntil(POSTURE_TIMEOUT_MILLIS) {
            runCatching { composeRule.onNodeWithTag(POSTURE_TAG).assertTextEquals("Book"); true }.getOrDefault(false)
        }

        val expectedBounds = feature.bounds.toDeviceHingeBounds()
        composeRule.onNodeWithTag(POSTURE_TAG).assertTextEquals("Book")
        composeRule.onNodeWithTag(HINGE_TAG).assertTextEquals(expectedBounds.toTestLabel())
        composeRule.onNodeWithTag(PAGE_ONE_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(PAGE_TWO_TAG).assertIsDisplayed()
        composeRule.setTestContent { FoldablePlayerProbe(PlayerPosture.BOOK) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OVERLAY_PLAYER_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Play").assertIsDisplayed()
        composeRule.onNodeWithText("Visual tuning").assertIsDisplayed()
        assertPlayButtonUsesOverlayCenter(OVERLAY_PLAYER_TAG)
        composeRule.runOnIdle {
            val mapped = mapDevicePosture(
                listOf(
                    DeviceHingeFeature(expectedBounds, DeviceHingeOrientation.VERTICAL, isSeparating = true),
                ),
            )
            org.junit.Assert.assertEquals(DevicePosture.Book(expectedBounds), mapped)
        }
    }

    @Test
    fun halfOpenedHorizontalHingeMapsToTabletopAndSeparatesVideoDeck() {
        composeRule.setTestContent { FoldableLayoutProbe(composeRule.activity) }
        composeRule.waitForIdle()
        val feature = testFold(FoldingFeature.Orientation.HORIZONTAL)
        windowLayoutRule.overrideWindowLayoutInfo(WindowLayoutInfo(listOf(feature)))
        composeRule.waitForIdle()

        composeRule.waitUntil(POSTURE_TIMEOUT_MILLIS) {
            runCatching {
                composeRule.onNodeWithTag(POSTURE_TAG).assertTextEquals("Tabletop")
                true
            }.getOrDefault(false)
        }

        val expectedBounds = feature.bounds.toDeviceHingeBounds()
        composeRule.onNodeWithTag(POSTURE_TAG).assertTextEquals("Tabletop")
        composeRule.onNodeWithTag(HINGE_TAG).assertTextEquals(expectedBounds.toTestLabel())
        composeRule.onNodeWithTag(PAGE_ONE_TAG).assertIsDisplayed()
        composeRule.onAllNodesWithTag(PAGE_TWO_TAG).assertCountEquals(0)
        composeRule.setTestContent { FoldablePlayerProbe(PlayerPosture.TABLETOP) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TABLETOP_PLAYER_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("Play").assertIsDisplayed()
        composeRule.onNodeWithText("Visual tuning").assertIsDisplayed()
        assertPlayButtonUsesUpperVideoPanel(TABLETOP_PLAYER_TAG)
        composeRule.runOnIdle {
            val mapped = mapDevicePosture(
                listOf(
                    DeviceHingeFeature(expectedBounds, DeviceHingeOrientation.HORIZONTAL, isSeparating = true),
                ),
            )
            org.junit.Assert.assertEquals(DevicePosture.Tabletop(expectedBounds), mapped)
        }
    }

    private fun assertPlayButtonUsesOverlayCenter(playerTag: String) {
        val screenBounds = composeRule.onNodeWithTag(playerTag).fetchSemanticsNode().boundsInRoot
        val playBounds = composeRule.onNodeWithText("Play").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(
            "Normal/book controls should be centered over the full player surface",
            kotlin.math.abs(playBounds.center.y - screenBounds.center.y) < screenBounds.height * 0.12f,
        )
    }

    private fun assertPlayButtonUsesUpperVideoPanel(playerTag: String) {
        val screenBounds = composeRule.onNodeWithTag(playerTag).fetchSemanticsNode().boundsInRoot
        val playBounds = composeRule.onNodeWithText("Play").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(
            "Tabletop transport should be centered in the upper video panel",
            playBounds.center.y < screenBounds.top + screenBounds.height * 0.45f,
        )
    }

    private fun testFold(orientation: FoldingFeature.Orientation) =
        TestFoldingFeature(
            activity = composeRule.activity,
            size = 20,
            state = FoldingFeature.State.HALF_OPENED,
            orientation = orientation,
        )
}

private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, MainActivity>.setTestContent(content: @Composable () -> Unit) {
    runOnUiThread {
        activity.setContentView(ComposeView(activity).apply { setContent(content) })
    }
}

@Composable
private fun FoldableLayoutProbe(activity: MainActivity) {
    val posture by rememberDevicePostureState(activity).collectAsState()
    val hingeBounds = when (posture) {
        DevicePosture.Normal -> null
        is DevicePosture.Book -> (posture as DevicePosture.Book).hingeBounds
        is DevicePosture.Tabletop -> (posture as DevicePosture.Tabletop).hingeBounds
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        FolioReaderScreen(
            mediaTitle = "Fold test",
            unitTitle = "First spread",
            pages = listOf(FolioReaderPage("one", "Page 1"), FolioReaderPage("two", "Page 2")),
            modifier = Modifier.fillMaxSize(),
            initialSettings = FolioReaderSettings(layout = FolioReaderLayout.DUAL_PAGE_SPREAD),
            hingeBounds = hingeBounds?.toComposeRect(),
            isBookPosture = posture is DevicePosture.Book,
            pageContent = { page, modifier, _ ->
                Box(modifier.testTag(pageTag(page.key)).background(Color.White))
            },
        )
        Text(posture.toTestLabel(), modifier = Modifier.testTag(POSTURE_TAG))
        Text(hingeBounds?.toTestLabel() ?: "none", modifier = Modifier.testTag(HINGE_TAG))
    }
}

@Composable
private fun FoldablePlayerProbe(playerPosture: PlayerPosture) {
    PlayerScreen(
        player = null,
        state = PlayerUiState(title = "Foldable test"),
        callbacks = PlayerCallbacks(),
        posture = playerPosture,
        modifier = Modifier.fillMaxSize().testTag(
            if (playerPosture.usesSeparateControlDeck()) TABLETOP_PLAYER_TAG else OVERLAY_PLAYER_TAG,
        ),
    )
}

private fun android.graphics.Rect.toDeviceHingeBounds() = DeviceHingeBounds(left, top, right, bottom)

private fun DeviceHingeBounds.toComposeRect() = Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun DevicePosture.toTestLabel(): String =
    when (this) {
        DevicePosture.Normal -> "Normal"
        is DevicePosture.Book -> "Book"
        is DevicePosture.Tabletop -> "Tabletop"
    }

private fun DeviceHingeBounds.toTestLabel() = "$left,$top,$right,$bottom"

private fun pageTag(key: String) = "reader-page-$key"

private const val POSTURE_TAG = "device-posture"
private const val HINGE_TAG = "device-hinge"
private const val OVERLAY_PLAYER_TAG = "player-overlay-layout"
private const val TABLETOP_PLAYER_TAG = "player-tabletop-layout"
private const val PAGE_ONE_TAG = "reader-page-one"
private const val PAGE_TWO_TAG = "reader-page-two"
private const val POSTURE_TIMEOUT_MILLIS = 5_000L
