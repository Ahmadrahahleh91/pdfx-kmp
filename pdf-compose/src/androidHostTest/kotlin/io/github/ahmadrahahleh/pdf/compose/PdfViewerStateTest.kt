package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfPageInfo
import io.github.ahmadrahahleh.pdf.core.PdfLoadState
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentCapabilities
import io.github.ahmadrahahleh.pdf.core.PdfDestination
import io.github.ahmadrahahleh.pdf.core.PdfEvent
import io.github.ahmadrahahleh.pdf.core.PdfLink
import io.github.ahmadrahahleh.pdf.core.PdfOutlineDocument
import io.github.ahmadrahahleh.pdf.core.PdfOutlineItem
import io.github.ahmadrahahleh.pdf.core.PdfRenderedPage
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfSearchMatch
import io.github.ahmadrahahleh.pdf.core.PdfTextContent
import io.github.ahmadrahahleh.pdf.core.PdfTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfTextBounds
import io.github.ahmadrahahleh.pdf.core.PdfTextPoint
import io.github.ahmadrahahleh.pdf.core.PdfTextSelection
import io.github.ahmadrahahleh.pdf.core.PdfSelectableTextDocument
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfViewerStateTest {

    @Test
    fun configuration_updates_the_viewing_mode_exposed_by_state() {
        val state = PdfViewerState()

        state.configure(
            PdfViewerConfig(
                scrollDirection = PdfScrollDirection.Horizontal,
                pageMode = PdfPageMode.PageSnap,
            ),
        )

        assertEquals(PdfScrollDirection.Horizontal, state.scrollDirection)
        assertEquals(PdfPageMode.PageSnap, state.pageMode)
    }

    @Test
    fun page_fit_keeps_page_inside_the_viewport_before_zoom() {
        val metrics = PdfPageInfo(page = 0, widthPoints = 100, heightPoints = 200)
            .toViewportMetrics(
                viewportWidthPx = 1_000,
                viewportHeightPx = 800,
                zoom = 1f,
                config = PdfViewerConfig(pageFit = PdfPageFit.Page),
            )

        assertEquals(400, metrics.layoutWidthPx)
        assertEquals(800, metrics.layoutHeightPx)
    }

    @Test
    fun horizontal_snap_width_fit_uses_available_reader_height() {
        val page = PdfPageInfo(page = 0, widthPoints = 595, heightPoints = 842)
        val config = PdfViewerConfig(
            scrollDirection = PdfScrollDirection.Horizontal,
            pageMode = PdfPageMode.PageSnap,
            pageFit = PdfPageFit.Width,
        )
        val metrics = page.toViewportMetrics(832, 993, 1f, config)
        assertEquals(993, metrics.layoutHeightPx)
        assertTrue(metrics.layoutWidthPx < 832)
        val zoomed = page.toViewportMetrics(832, 993, 2f, config)
        assertEquals(1986, zoomed.layoutHeightPx)
    }

    @Test
    fun oversized_zoom_is_rendered_with_a_bounded_bitmap() {
        val metrics = PdfPageInfo(page = 0, widthPoints = 100, heightPoints = 300)
            .toViewportMetrics(
                viewportWidthPx = 2_000,
                viewportHeightPx = 3_000,
                zoom = 5f,
                config = PdfViewerConfig(pageFit = PdfPageFit.Width),
            )

        assertTrue(metrics.renderRequest.widthPx.toLong() * metrics.renderRequest.heightPx <= 8_388_608L)
    }

    @Test
    fun large_page_uses_bounded_visible_tiles_instead_of_one_full_bitmap() {
        val pageInfo = PdfPageInfo(page = 0, widthPoints = 1_000, heightPoints = 10_000)
        val config = PdfViewerConfig(
            tileRenderingThresholdPixels = 1_048_576L,
            tileSizePx = 512,
            maxVisibleTiles = 16,
        )
        val metrics = pageInfo.toViewportMetrics(
            viewportWidthPx = 2_000,
            viewportHeightPx = 3_000,
            zoom = 5f,
            config = config,
        )

        assertTrue(metrics.shouldUseTiles(config))
        val tiles = pageInfo.visibleTilePlacements(
            metrics = metrics,
            visibleBounds = PdfPageVisibleBounds(
                leftPx = 4_000,
                topPx = 10_000,
                rightPx = 6_000,
                bottomPx = 13_000,
            ),
            config = config,
        )

        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.size <= config.maxVisibleTiles)
        assertTrue(tiles.all { tile ->
                tile.request.widthPx <= config.tileSizePx &&
                tile.request.heightPx <= config.tileSizePx &&
                tile.request.region.rightPoints <= pageInfo.widthPoints.toFloat() &&
                tile.request.region.bottomPoints <= pageInfo.heightPoints.toFloat()
        })
    }

    @Test
    fun preview_is_smaller_than_the_final_page_request() {
        val config = PdfViewerConfig(previewRenderScale = 0.25f)
        val metrics = PdfPageInfo(page = 0, widthPoints = 800, heightPoints = 1_000)
            .toViewportMetrics(
                viewportWidthPx = 2_000,
                viewportHeightPx = 3_000,
                zoom = 1f,
                config = config,
            )

        val preview = metrics.previewRenderRequest(config)

        assertTrue(preview.widthPx < metrics.renderRequest.widthPx)
        assertTrue(preview.heightPx < metrics.renderRequest.heightPx)
    }

    @Test
    fun password_is_consumed_once_and_invalid_password_state_is_reported() {
        val state = PdfViewerState()
        state.submitPassword(charArrayOf('1', '2', '3', '4'))

        assertArrayEquals(charArrayOf('1', '2', '3', '4'), state.consumePasswordForOpen())
        assertEquals(null, state.consumePasswordForOpen())

        state.onPasswordRequired(previousPasswordWasInvalid = true)

        assertEquals(
            PdfLoadState.PasswordRequired(previousPasswordWasInvalid = true),
            state.loadState.value,
        )
    }

    @Test
    fun search_stops_at_the_result_limit_and_reports_more_results() = runBlocking {
        val state = PdfViewerState()
        state.onDocumentOpened(FakeTextDocument())

        state.search(query = "compose", maxResults = 2)

        assertEquals(
            PdfSearchState.Results(
                query = "compose",
                matches = listOf(
                    PdfSearchMatch(page = 0, startIndex = 0, length = 7),
                    PdfSearchMatch(page = 1, startIndex = 3, length = 7),
                ),
                hasMore = true,
            ),
            state.searchState.value,
        )
    }

    @Test
    fun search_navigation_updates_the_active_match_and_requests_its_page() = runBlocking {
        val state = PdfViewerState()
        state.onDocumentOpened(FakeTextDocument())
        state.search(query = "compose")

        val nextNavigation = async { state.navigationRequests.first() }
        assertTrue(state.nextSearchResult())
        assertEquals(PdfNavigationTarget(page = 1, scrollOffset = 0, animate = true), nextNavigation.await())
        assertEquals(
            1,
            (state.searchState.value as PdfSearchState.Results).selectedResultIndex,
        )

        val previousNavigation = async { state.navigationRequests.first() }
        assertTrue(state.previousSearchResult())
        assertEquals(PdfNavigationTarget(page = 0, scrollOffset = 0, animate = true), previousNavigation.await())
        assertEquals(
            0,
            (state.searchState.value as PdfSearchState.Results).selectedResultIndex,
        )
    }

    @Test
    fun direct_page_jump_skips_scroll_animation() = runBlocking {
        val state = PdfViewerState()

        val navigation = async { state.navigationRequests.first() }
        state.jumpToPage(42)

        assertEquals(PdfNavigationTarget(page = 42, scrollOffset = 0, animate = false), navigation.await())
    }

    @Test
    fun outline_selection_navigates_to_its_internal_destination() = runBlocking {
        val state = PdfViewerState()
        val outlineItem = PdfOutlineItem(title = "Chapter", destination = PdfDestination(page = 1))
        state.onDocumentOpened(FakeOutlineDocument(outlineItem))

        state.loadOutline()
        assertEquals(PdfOutlineState.Items(listOf(outlineItem)), state.outlineState.value)

        val navigation = async { state.navigationRequests.first() }
        assertTrue(state.selectOutlineItem(outlineItem))
        assertEquals(PdfNavigationTarget(page = 1, scrollOffset = 0, animate = false), navigation.await())
    }

    @Test
    fun external_link_is_emitted_without_automatic_navigation() = runBlocking {
        val state = PdfViewerState()
        val link = PdfLink.External(page = 0, bounds = emptyList(), uri = "https://example.com")
        state.onDocumentOpened(FakeTextDocument(linkSupport = true))

        val event = async(start = CoroutineStart.UNDISPATCHED) { state.events.first() }
        state.activateLink(link)

        assertEquals(PdfEvent.LinkClicked(link), event.await())
    }

    @Test
    fun highlight_bounds_scale_to_the_page_and_never_escape_it() {
        val highlight = PdfTextBounds(
            left = -10f,
            top = 100f,
            right = 700f,
            bottom = 900f,
        ).toHighlightBounds(
            pageInfo = PdfPageInfo(page = 0, widthPoints = 600, heightPoints = 800),
            layoutWidthPx = 300f,
            layoutHeightPx = 400f,
        )

        assertEquals(0f, highlight.left, 0.001f)
        assertEquals(50f, highlight.top, 0.001f)
        assertEquals(300f, highlight.right, 0.001f)
        assertEquals(400f, highlight.bottom, 0.001f)
    }

    @Test
    fun word_selection_is_exposed_and_can_be_copied_by_the_host() = runBlocking {
        val state = PdfViewerState()
        state.onDocumentOpened(FakeTextDocument())

        state.selectWord(page = 1, point = PdfTextPoint(x = 20f, y = 20f))

        assertEquals(
            PdfSelectionState.Selected(
                PdfTextSelection(
                    page = 1,
                    text = "Compose",
                    bounds = listOf(PdfTextBounds(10f, 10f, 60f, 25f)),
                ),
            ),
            state.selectionState.value,
        )
        var copiedText: String? = null
        assertTrue(state.copySelectionTo { copiedText = it })
        assertEquals("Compose", copiedText)
    }

    @Test
    fun unavailable_or_disabled_optional_features_are_ignored_without_an_error() = runBlocking {
        val state = PdfViewerState()
        state.configure(
            PdfViewerConfig(
                enableTextSearch = true,
                enableTextSelection = true,
            ),
        )
        state.onDocumentOpened(FakeTextDocument(supportsTextFeatures = false))

        assertFalse(state.capabilities.supportsTextSearch)
        assertFalse(state.capabilities.supportsTextSelection)

        state.search(query = "compose")
        state.selectWord(page = 0, point = PdfTextPoint(x = 20f, y = 20f))

        assertEquals(PdfSearchState.Idle, state.searchState.value)
        assertEquals(PdfSelectionState.Idle, state.selectionState.value)
    }

    @Test
    fun config_can_disable_optional_features_that_the_renderer_supports() = runBlocking {
        val state = PdfViewerState()
        state.configure(
            PdfViewerConfig(
                enableTextSearch = false,
                enableTextSelection = false,
            ),
        )
        state.onDocumentOpened(FakeTextDocument())

        assertFalse(state.capabilities.supportsTextSearch)
        assertFalse(state.capabilities.supportsTextSelection)

        state.search(query = "compose")
        state.selectWord(page = 0, point = PdfTextPoint(x = 20f, y = 20f))

        assertEquals(PdfSearchState.Idle, state.searchState.value)
        assertEquals(PdfSelectionState.Idle, state.selectionState.value)
    }

    private class FakeTextDocument(
        private val supportsTextFeatures: Boolean = true,
        private val linkSupport: Boolean = false,
    ) : PdfSelectableTextDocument, PdfDocumentCapabilities {
        override val pageCount: Int = 2
        override val supportsTextSearch: Boolean = supportsTextFeatures
        override val supportsTextSelection: Boolean = supportsTextFeatures
        override val supportsLinks: Boolean = linkSupport
        override val supportsOutline: Boolean = false

        override suspend fun pageInfo(page: Int): PdfPageInfo = PdfPageInfo(page, 100, 100)

        override suspend fun renderPage(page: Int, request: PdfRenderRequest): PdfRenderedPage =
            error("Rendering is not used by this state test.")

        override suspend fun close() = Unit

        override suspend fun textContents(page: Int): List<PdfTextContent> = emptyList()

        override suspend fun searchText(page: Int, query: String): List<PdfSearchMatch> = when (page) {
            0 -> listOf(PdfSearchMatch(page = 0, startIndex = 0, length = query.length))
            else -> listOf(
                PdfSearchMatch(page = 1, startIndex = 3, length = query.length),
                PdfSearchMatch(page = 1, startIndex = 21, length = query.length),
            )
        }

        override suspend fun selectWord(page: Int, point: PdfTextPoint): PdfTextSelection? =
            PdfTextSelection(
                page = page,
                text = "Compose",
                bounds = listOf(PdfTextBounds(10f, 10f, 60f, 25f)),
            )
    }

    private class FakeOutlineDocument(
        private val items: List<PdfOutlineItem>,
    ) : PdfOutlineDocument {
        constructor(item: PdfOutlineItem) : this(listOf(item))

        override val pageCount: Int = 2

        override suspend fun pageInfo(page: Int): PdfPageInfo = PdfPageInfo(page, 100, 100)

        override suspend fun renderPage(page: Int, request: PdfRenderRequest): PdfRenderedPage =
            error("Rendering is not used by this state test.")

        override suspend fun outline(): List<PdfOutlineItem> = items

        override suspend fun close() = Unit
    }
}
