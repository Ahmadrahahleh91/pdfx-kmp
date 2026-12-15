package io.github.ahmadrahahleh.pdf.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMacrobenchmarkApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Release-mode UI timings for the real PdfViewer composable in the standalone sample.
 *
 * Page scrolling is measured with frame timing. The zoom benchmark measures the time to display
 * the first page at an initial 2.5x zoom, which avoids OEM-specific pinch gesture injection while
 * still exercising the zoomed rendering path. Use a real device for decision-making. Emulator
 * output is only a wiring/regression signal.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalMacrobenchmarkApi::class)
class PdfViewerGestureBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun pageSwipe_frameTiming() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        // Samsung's package verifier can time out when Macrobenchmark reinstalls the target.
        // The Gradle task installs the non-debuggable release target before this test; keeping its
        // compilation state is therefore a valid steady-state UI measurement.
        compilationMode = CompilationMode.Ignore(),
        startupMode = StartupMode.WARM,
        iterations = ITERATIONS,
        setupBlock = {
            launchLargeFixtureAndWaitUntilFirstPageIsRendered()
        },
    ) {
        device.swipe(
            device.displayWidth / 2,
            device.displayHeight * 3 / 4,
            device.displayWidth / 2,
            device.displayHeight / 4,
            SWIPE_STEPS,
        )
    }

    @Test
    fun zoomedPageRender_startupTiming() = benchmarkRule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Ignore(),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = {
            pressHome()
        },
    ) {
        launchLargeFixtureAndWaitUntilFirstPageIsRendered(initialZoom = BENCHMARK_ZOOM)
    }

    private fun androidx.benchmark.macro.MacrobenchmarkScope
        .launchLargeFixtureAndWaitUntilFirstPageIsRendered(initialZoom: Float = 1f) {
        startActivityAndWait { intent ->
            intent.putExtra(EXTRA_PDF_FILE_PATH, fixtureFilePath)
            intent.putExtra(EXTRA_ENABLE_MACROBENCHMARK_DIAGNOSTICS, true)
            intent.putExtra(EXTRA_INITIAL_ZOOM, initialZoom)
        }
        check(
            device.wait(
                Until.hasObject(By.descContains("PDF page 1")),
                FIRST_PAGE_TIMEOUT_MILLIS,
            ),
        ) { "Timed out waiting for the first PDF page to render." }
        if (initialZoom > 1f) {
            check(
                device.wait(Until.hasObject(By.text("Benchmark zoomed: true")), ZOOM_TIMEOUT_MILLIS),
            ) { "Zoomed document did not reach its requested initial zoom." }
        }
    }

    private companion object {
        const val TARGET_PACKAGE = "io.github.ahmadrahahleh.pdf.sample"
        const val EXTRA_PDF_FILE_PATH =
            "io.github.ahmadrahahleh.pdf.sample.extra.PDF_FILE_PATH"
        const val EXTRA_ENABLE_MACROBENCHMARK_DIAGNOSTICS =
            "io.github.ahmadrahahleh.pdf.sample.extra.ENABLE_MACROBENCHMARK_DIAGNOSTICS"
        const val EXTRA_INITIAL_ZOOM =
            "io.github.ahmadrahahleh.pdf.sample.extra.INITIAL_ZOOM"
        const val DEFAULT_FIXTURE_FILE_PATH =
            "/data/local/tmp/compose-pdf-viewer-network-test.pdf"
        const val FIRST_PAGE_TIMEOUT_MILLIS = 45_000L
        const val ZOOM_TIMEOUT_MILLIS = 2_000L
        const val BENCHMARK_ZOOM = 2.5f
        const val ITERATIONS = 5
        const val SWIPE_STEPS = 18
    }

    private val fixtureFilePath: String
        get() = androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("pdfFixturePath")
            ?: DEFAULT_FIXTURE_FILE_PATH
}
