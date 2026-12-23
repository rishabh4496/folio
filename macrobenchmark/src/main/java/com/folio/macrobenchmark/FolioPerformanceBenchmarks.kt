package com.folio.macrobenchmark

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assume.assumeFalse
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FolioStartupAndScrollBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Before
    fun prepareStableLibraryFixture() {
        BenchmarkFixture.seed(InstrumentationRegistry.getInstrumentation().context)
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun coldStartup() {
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            startupMode = StartupMode.COLD,
            iterations = STARTUP_ITERATIONS,
            setupBlock = { pressHome() },
            measureBlock = { startActivityAndWait() },
        )
    }

    @Test
    @SdkSuppress(minSdkVersion = 31)
    fun librarySearchAndScroll() {
        assumeFalse(
            "This emulator did not emit frameDurationCpuMs samples; run the scroll benchmark on a physical device.",
            Build.MODEL.contains("sdk_gphone", ignoreCase = true),
        )
        // FrameTimingMetric exports frameDurationCpuMs P95 in benchmark JSON. MacrobenchmarkRule
        // does not expose the sample distribution to the test, so compare the exported P95 with
        // the 16.6 ms target when reviewing the generated benchmark result.
        benchmarkRule.measureRepeated(
            packageName = TARGET_PACKAGE,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.None(),
            startupMode = StartupMode.COLD,
            iterations = SCROLL_ITERATIONS,
            setupBlock = {
                pressHome()
                startActivityAndWait()
                openBenchmarkResults()
            },
            measureBlock = { flingBenchmarkResults() },
        )
    }
}

@RunWith(AndroidJUnit4::class)
class FolioBaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Before
    fun prepareStableLibraryFixture() {
        BenchmarkFixture.seed(InstrumentationRegistry.getInstrumentation().context)
    }

    @Test
    @SdkSuppress(minSdkVersion = 33)
    fun generateStartupAndLibraryScrollProfile() {
        baselineProfileRule.collect(
            packageName = TARGET_PACKAGE,
            maxIterations = PROFILE_ITERATIONS,
            stableIterations = 3,
            includeInStartupProfile = true,
            outputFilePrefix = "folio-startup-library",
        ) {
            pressHome()
            startActivityAndWait()
            openBenchmarkResults()
            flingBenchmarkResults()
            openBenchmarkSeriesDetail()

            // Unavailable today: Library/SeriesDetail does not wire Read/Watch to FolioReaderScreen,
            // so a real 4K reader page fling/zoom journey cannot be reached from the app UI.
            // Unavailable today: FolioNavigation has no player route, so there is no real player HUD journey.
        }
    }
}

private fun MacrobenchmarkScope.openBenchmarkResults() {
    var searchField = device.wait(Until.findObject(By.clazz(EDIT_TEXT_CLASS)), UI_WAIT_TIMEOUT_MILLIS)
    if (searchField == null) {
        device.wait(Until.findObject(By.text(SETUP_SKIP_LABEL)), UI_WAIT_TIMEOUT_MILLIS)?.let { skip ->
            val bounds = skip.visibleBounds
            device.click(bounds.centerX(), bounds.centerY())
        }
        searchField = device.wait(Until.findObject(By.clazz(EDIT_TEXT_CLASS)), UI_WAIT_TIMEOUT_MILLIS)
    }
    val librarySearchField = checkNotNull(searchField) {
        "The library search field did not appear after first-run setup. Visible text: ${visibleText()}"
    }
    librarySearchField.click()
    librarySearchField.setText(BenchmarkFixture.TITLE_PREFIX)
    device.pressBack()
    check(device.wait(Until.hasObject(By.text(BenchmarkFixture.firstTitle)), UI_WAIT_TIMEOUT_MILLIS)) {
        "The benchmark library fixture did not appear after search. Visible text: ${visibleText()}"
    }
}

private fun MacrobenchmarkScope.visibleText(): String =
    device.findObjects(By.pkg(TARGET_PACKAGE))
        .mapNotNull { it.text ?: it.contentDescription }
        .distinct()
        .take(VISIBLE_TEXT_LIMIT)
        .joinToString(" | ")

private fun MacrobenchmarkScope.flingBenchmarkResults() {
    val width = device.displayWidth
    val height = device.displayHeight
    repeat(SCROLL_FLINGS) {
        check(
            device.swipe(
                width / 2,
                height * FOUR_FIFTHS_NUMERATOR / FOUR_FIFTHS_DENOMINATOR,
                width / 2,
                height / THIRD_SCREEN_DIVISOR,
                SWIPE_STEPS,
            ),
        ) {
            "Unable to scroll the benchmark library fixture."
        }
        device.waitForIdle()
    }
}

private fun MacrobenchmarkScope.openBenchmarkSeriesDetail() {
    val selector = By.textStartsWith(BenchmarkFixture.TITLE_PREFIX)
    repeat(DETAIL_CLICK_ATTEMPTS) {
        val series = device.wait(Until.findObject(selector), UI_WAIT_TIMEOUT_MILLIS)
            ?: error("No benchmark series row was visible. Visible text: ${visibleText()}")
        try {
            series.click()
        } catch (_: StaleObjectException) {
            device.waitForIdle()
            return@repeat
        }
        if (device.wait(Until.hasObject(By.text("Download all")), UI_WAIT_TIMEOUT_MILLIS)) return
    }
    error("The benchmark Series Detail screen did not open. Visible text: ${visibleText()}")
}

private object BenchmarkFixture {
    const val TITLE_PREFIX = "Folio Benchmark"
    val firstTitle: String = "$TITLE_PREFIX 000"

    fun seed(context: Context) {
        val result = context.contentResolver.call(
            Uri.parse("content://$TARGET_PACKAGE.benchmarkfixture"),
            SEED_FIXTURE_METHOD,
            null,
            null,
        )
        check(result?.getInt(SEEDED_COUNT_KEY) == FIXTURE_MEDIA_COUNT) {
            "Unable to seed the Folio app database for Macrobenchmark."
        }
    }

}

private const val TARGET_PACKAGE = "com.folio"
private const val UI_WAIT_TIMEOUT_MILLIS = 10_000L
private const val STARTUP_ITERATIONS = 10
private const val SCROLL_ITERATIONS = 8
private const val PROFILE_ITERATIONS = 10
private const val SCROLL_FLINGS = 5
private const val SWIPE_STEPS = 14
private const val FOUR_FIFTHS_NUMERATOR = 4
private const val FOUR_FIFTHS_DENOMINATOR = 5
private const val THIRD_SCREEN_DIVISOR = 3
private const val FIXTURE_TITLE_INDEX_WIDTH = 3
private const val SETUP_SKIP_LABEL = "Skip"
private const val EDIT_TEXT_CLASS = "android.widget.EditText"
private const val SEED_FIXTURE_METHOD = "seed"
private const val SEEDED_COUNT_KEY = "seededCount"
private const val FIXTURE_MEDIA_COUNT = 500
private const val VISIBLE_TEXT_LIMIT = 30
private const val DETAIL_CLICK_ATTEMPTS = 3
