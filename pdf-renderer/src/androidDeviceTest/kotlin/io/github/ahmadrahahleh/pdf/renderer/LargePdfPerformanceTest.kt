package io.github.ahmadrahahleh.pdf.renderer

import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfPageRegion
import io.github.ahmadrahahleh.pdf.core.PdfRenderQuality
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTileRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTiledDocument
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device-only regression test for a large, public PDF fixture.
 *
 * The default fixture is the 100-page test file maintained for this repository. CI can supply a
 * different redistributable file and optional budgets with instrumentation arguments. Download
 * time is deliberately not included in the rendering timings.
 */
@RunWith(AndroidJUnit4::class)
class LargePdfPerformanceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val arguments get() = InstrumentationRegistry.getArguments()
    private var activeFixture: File? = null
    private var downloadedFixture: File? = null

    @After
    fun removeDownloadedFixture() {
        downloadedFixture?.delete()
        File(context.cacheDir, "large-pdf-performance-fixture.pdf.part").delete()
    }

    @Test
    fun largePdf_opensRendersDistantPagesAndTiles_thenReleasesResources() {
        runBlocking {
            val fixture = resolveFixture()
            assertTrue(
                "Fixture is unexpectedly small: ${fixture.length()} bytes",
                fixture.length() >= minBytes,
            )

            val nativeHeapBefore = Debug.getNativeHeapAllocatedSize()
            val engine = AndroidPdfRenderEngine(context)
            var document: PdfDocument? = null
            try {
                val openStartedAt = SystemClock.elapsedRealtime()
                document = engine.open(PdfDocumentSource.File(fixture))
                val openMillis = SystemClock.elapsedRealtime() - openStartedAt
                assertTrue(
                    "Fixture has ${document.pageCount} pages; expected at least $minPages.",
                    document.pageCount >= minPages,
                )

                val pageMeasurements = pagesToRender(document.pageCount).map { page ->
                    renderPage(document, page)
                }
                val tileMeasurement = renderTile(document, document.pageCount / 2)
                val nativeHeapPeak = maxOf(
                    nativeHeapBefore,
                    pageMeasurements.maxOf(RenderMeasurement::nativeHeapBytes),
                    tileMeasurement.nativeHeapBytes,
                )
                val largestRenderMillis = pageMeasurements.maxOf(RenderMeasurement::durationMillis)

                report(
                    openMillis = openMillis,
                    largestRenderMillis = largestRenderMillis,
                    tileMillis = tileMeasurement.durationMillis,
                    nativeHeapBefore = nativeHeapBefore,
                    nativeHeapPeak = nativeHeapPeak,
                    nativeHeapAfterClose = null,
                )
                assertWithinOptionalBudget("maxOpenMillis", openMillis)
                assertWithinOptionalBudget("maxRenderMillis", largestRenderMillis)
                assertWithinOptionalBudget("maxTileMillis", tileMeasurement.durationMillis)
                assertWithinOptionalBudget(
                    "maxPeakNativeHeapDeltaBytes",
                    (nativeHeapPeak - nativeHeapBefore).coerceAtLeast(0L),
                )
            } finally {
                document?.close()
            }

            Runtime.getRuntime().gc()
            val nativeHeapAfterClose = Debug.getNativeHeapAllocatedSize()
            val retainedNativeHeap = (nativeHeapAfterClose - nativeHeapBefore).coerceAtLeast(0L)
            report(
                openMillis = null,
                largestRenderMillis = null,
                tileMillis = null,
                nativeHeapBefore = nativeHeapBefore,
                nativeHeapPeak = null,
                nativeHeapAfterClose = nativeHeapAfterClose,
            )
            assertWithinOptionalBudget("maxRetainedNativeHeapBytes", retainedNativeHeap)
        }
    }

    /**
     * Repeats the lifecycle exercised by a paged viewer and reports post-close native heap drift.
     * The optional budget is intentionally supplied by the device lab because native heap
     * accounting differs materially across Android versions and device vendors.
     */
    @Test
    fun repeatedOpenRenderClose_doesNotExceedOptionalRetainedHeapGrowthBudget() {
        runBlocking {
            val fixture = resolveFixture()
            assertTrue(
                "Fixture is unexpectedly small: ${fixture.length()} bytes",
                fixture.length() >= minBytes,
            )

            val engine = AndroidPdfRenderEngine(context)
            val heapAfterEachClose = buildList {
                repeat(openCloseIterations) { iteration ->
                    var document: PdfDocument? = null
                    try {
                        document = engine.open(PdfDocumentSource.File(fixture))
                        renderPage(document, iteration % document.pageCount)
                    } finally {
                        document?.close()
                    }
                    Runtime.getRuntime().gc()
                    add(Debug.getNativeHeapAllocatedSize())
                }
            }
            val nativeHeapAfterFirstClose = heapAfterEachClose.first()
            val nativeHeapAfterLastClose = heapAfterEachClose.last()
            val highestNativeHeapAfterClose = heapAfterEachClose.max()
            val retainedNativeHeapGrowth =
                (highestNativeHeapAfterClose - nativeHeapAfterFirstClose).coerceAtLeast(0L)

            reportRepeatedLifecycle(
                iterations = openCloseIterations,
                nativeHeapAfterFirstClose = nativeHeapAfterFirstClose,
                nativeHeapAfterLastClose = nativeHeapAfterLastClose,
                highestNativeHeapAfterClose = highestNativeHeapAfterClose,
                retainedNativeHeapGrowth = retainedNativeHeapGrowth,
            )
            assertWithinOptionalBudget(
                "maxRetainedNativeHeapGrowthBytes",
                retainedNativeHeapGrowth,
            )
        }
    }

    private suspend fun renderPage(document: PdfDocument, page: Int): RenderMeasurement {
        val info = document.pageInfo(page)
        val widthPx = info.widthPoints.coerceIn(MIN_RENDER_WIDTH_PX, MAX_RENDER_WIDTH_PX)
        val heightPx = (widthPx.toFloat() / info.widthPoints * info.heightPoints)
            .roundToInt()
            .coerceAtLeast(1)
            .coerceAtMost(MAX_RENDER_HEIGHT_PX)
        val startedAt = SystemClock.elapsedRealtime()
        val rendered = document.renderPage(
            page = page,
            request = PdfRenderRequest(
                widthPx = widthPx,
                heightPx = heightPx,
                quality = PdfRenderQuality.High,
            ),
        )
        val measurement = RenderMeasurement(
            durationMillis = SystemClock.elapsedRealtime() - startedAt,
            nativeHeapBytes = Debug.getNativeHeapAllocatedSize(),
        )
        rendered.bitmap.recycle()
        return measurement
    }

    private suspend fun renderTile(document: PdfDocument, page: Int): RenderMeasurement {
        val tiledDocument = document as? PdfTiledDocument
            ?: error("AndroidPdfRenderEngine must expose PdfTiledDocument.")
        val info = document.pageInfo(page)
        val region = PdfPageRegion(
            leftPoints = info.widthPoints * 0.25f,
            topPoints = info.heightPoints * 0.25f,
            rightPoints = info.widthPoints * 0.75f,
            bottomPoints = info.heightPoints * 0.75f,
        )
        val startedAt = SystemClock.elapsedRealtime()
        val rendered = tiledDocument.renderTile(
            page = page,
            request = PdfTileRenderRequest(
                region = region,
                widthPx = TILE_SIZE_PX,
                heightPx = TILE_SIZE_PX,
                quality = PdfRenderQuality.High,
            ),
        )
        val measurement = RenderMeasurement(
            durationMillis = SystemClock.elapsedRealtime() - startedAt,
            nativeHeapBytes = Debug.getNativeHeapAllocatedSize(),
        )
        rendered.bitmap.recycle()
        return measurement
    }

    private fun pagesToRender(pageCount: Int): List<Int> = listOf(0, pageCount / 2, pageCount - 1)
        .distinct()

    private fun downloadFixture(): File {
        val outputFile = File(context.cacheDir, "large-pdf-performance-fixture.pdf")
        val partialFile = File(context.cacheDir, "large-pdf-performance-fixture.pdf.part")
        outputFile.delete()
        partialFile.delete()
        val connection = (URL(fixtureUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = NETWORK_TIMEOUT_MILLIS
            readTimeout = NETWORK_TIMEOUT_MILLIS
            instanceFollowRedirects = false
            requestMethod = "GET"
        }
        try {
            require(connection.responseCode in HTTP_SUCCESS_CODES) {
                "Unable to download performance fixture: HTTP ${connection.responseCode}."
            }
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(partialFile).buffered().use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    var downloadedBytes = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloadedBytes += count
                        require(downloadedBytes <= maxFixtureBytes) {
                            "Performance fixture exceeds maxFixtureBytes=$maxFixtureBytes."
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(partialFile.renameTo(outputFile)) { "Unable to finalize performance fixture." }
            return outputFile
        } finally {
            connection.disconnect()
            partialFile.delete()
        }
    }

    private fun resolveFixture(): File {
        val localPath = arguments.getString("pdfFixturePath")
        if (localPath != null) {
            return File(localPath).also { fixture ->
                require(fixture.isFile && fixture.canRead()) {
                    "pdfFixturePath must reference a readable file: $localPath"
                }
                activeFixture = fixture
            }
        }
        return downloadFixture().also { fixture ->
            activeFixture = fixture
            downloadedFixture = fixture
        }
    }

    private fun assertWithinOptionalBudget(argument: String, measuredValue: Long) {
        val budget = arguments.getString(argument)?.toLongOrNull() ?: return
        assertTrue("$argument exceeded: $measuredValue > $budget", measuredValue <= budget)
    }

    private fun report(
        openMillis: Long?,
        largestRenderMillis: Long?,
        tileMillis: Long?,
        nativeHeapBefore: Long,
        nativeHeapPeak: Long?,
        nativeHeapAfterClose: Long?,
    ) {
        val values = buildMap<String, Any> {
            put("fixtureBytes", fixtureByteCountHint)
            put("pageCountMinimum", minPages)
            put("nativeHeapBefore", nativeHeapBefore)
            openMillis?.let { put("openMillis", it) }
            largestRenderMillis?.let { put("largestRenderMillis", it) }
            tileMillis?.let { put("tileMillis", it) }
            nativeHeapPeak?.let { put("nativeHeapPeak", it) }
            nativeHeapAfterClose?.let { put("nativeHeapAfterClose", it) }
        }
        Log.i(TAG, values.entries.joinToString(prefix = "PDF_PERF ") { "${it.key}=${it.value}" })
        instrumentation.sendStatus(0, Bundle().apply {
            values.forEach { (key, value) -> putString(key, value.toString()) }
        })
    }

    private fun reportRepeatedLifecycle(
        iterations: Int,
        nativeHeapAfterFirstClose: Long,
        nativeHeapAfterLastClose: Long,
        highestNativeHeapAfterClose: Long,
        retainedNativeHeapGrowth: Long,
    ) {
        val values = mapOf(
            "fixtureBytes" to fixtureByteCountHint,
            "openCloseIterations" to iterations,
            "nativeHeapAfterFirstClose" to nativeHeapAfterFirstClose,
            "nativeHeapAfterLastClose" to nativeHeapAfterLastClose,
            "highestNativeHeapAfterClose" to highestNativeHeapAfterClose,
            "retainedNativeHeapGrowth" to retainedNativeHeapGrowth,
        )
        Log.i(TAG, values.entries.joinToString(prefix = "PDF_LEAK ") { "${it.key}=${it.value}" })
        instrumentation.sendStatus(0, Bundle().apply {
            values.forEach { (key, value) -> putString(key, value.toString()) }
        })
    }

    private val fixtureUrl: String
        get() = arguments.getString("pdfFixtureUrl") ?: DEFAULT_FIXTURE_URL

    private val minPages: Int
        get() = arguments.getString("minPages")?.toIntOrNull() ?: DEFAULT_MIN_PAGE_COUNT

    private val minBytes: Long
        get() = arguments.getString("minBytes")?.toLongOrNull() ?: DEFAULT_MIN_FIXTURE_BYTES

    private val maxFixtureBytes: Long
        get() = arguments.getString("maxFixtureBytes")?.toLongOrNull() ?: DEFAULT_MAX_FIXTURE_BYTES

    private val openCloseIterations: Int
        get() = arguments.getString("openCloseIterations")?.toIntOrNull()
            ?.coerceAtLeast(1)
            ?: DEFAULT_OPEN_CLOSE_ITERATIONS

    private val fixtureByteCountHint: Long
        get() = activeFixture?.length() ?: 0L

    private data class RenderMeasurement(
        val durationMillis: Long,
        val nativeHeapBytes: Long,
    )

    private companion object {
        const val TAG: String = "PdfViewerPerformance"
        const val DEFAULT_FIXTURE_URL: String =
            "https://pub-5ea671879c154aac9028d8a43062ba45.r2.dev/network-test.pdf"
        const val DEFAULT_MIN_PAGE_COUNT: Int = 100
        const val DEFAULT_MIN_FIXTURE_BYTES: Long = 35L * 1024L * 1024L
        const val DEFAULT_MAX_FIXTURE_BYTES: Long = 128L * 1024L * 1024L
        const val NETWORK_TIMEOUT_MILLIS: Int = 30_000
        const val COPY_BUFFER_BYTES: Int = 16 * 1024
        const val MIN_RENDER_WIDTH_PX: Int = 720
        const val MAX_RENDER_WIDTH_PX: Int = 1_080
        const val MAX_RENDER_HEIGHT_PX: Int = 2_400
        const val TILE_SIZE_PX: Int = 512
        const val DEFAULT_OPEN_CLOSE_ITERATIONS: Int = 10
        val HTTP_SUCCESS_CODES: IntRange = 200..299
    }
}
