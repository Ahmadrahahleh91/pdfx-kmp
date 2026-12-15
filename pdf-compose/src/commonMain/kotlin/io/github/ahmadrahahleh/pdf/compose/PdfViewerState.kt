package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import io.github.ahmadrahahleh.pdf.core.PdfEvent
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentCapabilities
import io.github.ahmadrahahleh.pdf.core.PdfDestination
import io.github.ahmadrahahleh.pdf.core.PdfException
import io.github.ahmadrahahleh.pdf.core.PdfLink
import io.github.ahmadrahahleh.pdf.core.PdfLinkDocument
import io.github.ahmadrahahleh.pdf.core.PdfOutlineDocument
import io.github.ahmadrahahleh.pdf.core.PdfOutlineItem
import io.github.ahmadrahahleh.pdf.core.PdfRenderQuality
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfLoadState
import io.github.ahmadrahahleh.pdf.core.PdfSearchMatch
import io.github.ahmadrahahleh.pdf.core.PdfSelectableTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfTextPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * Stable state holder for [PdfViewer]. Pages exposed by this API are zero-based; the built-in UI
 * announces them as one-based page numbers.
 */
@Stable
public class PdfViewerState internal constructor(
    initialPage: Int = 0,
    initialZoom: Float = 1f,
) {
    private val navigationChannel = Channel<PdfNavigationTarget>(capacity = Channel.CONFLATED)
    private val _loadState = MutableStateFlow<PdfLoadState>(PdfLoadState.Idle)
    private val _events = MutableSharedFlow<PdfEvent>(extraBufferCapacity = 16)
    private val _searchState = MutableStateFlow<PdfSearchState>(PdfSearchState.Idle)
    private val _selectionState = MutableStateFlow<PdfSelectionState>(PdfSelectionState.Idle)
    private val _outlineState = MutableStateFlow<PdfOutlineState>(PdfOutlineState.Idle)
    private val _renderDiagnostics = MutableStateFlow(PdfRenderDiagnostics())
    public val renderDiagnostics: StateFlow<PdfRenderDiagnostics> = _renderDiagnostics.asStateFlow()
    internal fun reportRenderDiagnostics(value: PdfRenderDiagnostics) { _renderDiagnostics.value = value }
    private var rasterDiskCache: PdfRasterDiskCache? = null
    private val thumbnailMutex = Mutex()
    private val thumbnailCache = PdfThumbnailCache(DEFAULT_THUMBNAIL_CACHE_MB * BYTES_PER_MB)

    /** The first visible page, or the requested initial page before the document has loaded. */
    public var currentPage: Int by mutableIntStateOf(initialPage)
        private set

    /** The number of pages in the opened document. Zero while no document is ready. */
    public var pageCount: Int by mutableIntStateOf(0)
        private set

    /** The current viewport zoom factor. */
    public var zoom: Float by mutableFloatStateOf(initialZoom)
        private set

    /** The configured document scrolling direction. */
    public var scrollDirection: PdfScrollDirection by mutableStateOf(PdfScrollDirection.Vertical)
        private set

    /** The configured page arrangement mode. */
    public var pageMode: PdfPageMode by mutableStateOf(PdfPageMode.Continuous)
        private set

    /** Optional features available through the active renderer after applying the current config. */
    public var capabilities: PdfViewerCapabilities by mutableStateOf(PdfViewerCapabilities())
        private set

    /** Continuous document-opening state for non-Compose consumers. */
    public val loadState: StateFlow<PdfLoadState> = _loadState.asStateFlow()

    /** One-time page, zoom, load, and error events. */
    public val events: Flow<PdfEvent> = _events.asSharedFlow()

    /** Document-wide search state. Results are not saved across recreation. */
    public val searchState: StateFlow<PdfSearchState> = _searchState.asStateFlow()

    /** Current word-selection state. Selection is cleared when the document changes. */
    public val selectionState: StateFlow<PdfSelectionState> = _selectionState.asStateFlow()

    /** Current state of the optional document outline/bookmark hierarchy. */
    public val outlineState: StateFlow<PdfOutlineState> = _outlineState.asStateFlow()

    // Attached by the active viewer to preserve the viewport anchor for public zoom commands.
    internal var viewportZoomCommand: ((Float) -> Unit)? = null
    internal val navigationRequests: Flow<PdfNavigationTarget> = navigationChannel.receiveAsFlow()
    internal var retryGeneration: Int by mutableIntStateOf(0)
        private set
    private var minZoom: Float = 1f
    private var maxZoom: Float = 5f
    private var currentScrollOffset: Int by mutableIntStateOf(0)
    internal var pagedPan: Offset by mutableStateOf(Offset.Zero)
        private set
    private var pagedPanMaxHorizontalPx: Float = 0f
    private var pagedPanMaxVerticalPx: Float = 0f
    private var suppliedPassword: CharArray? = null
    private var textDocument: PdfTextDocument? = null
    private var selectableTextDocument: PdfSelectableTextDocument? = null
    private var renderDocument: PdfDocument? = null
    private var outlineDocument: PdfOutlineDocument? = null
    private var documentCapabilities: PdfViewerCapabilities = PdfViewerCapabilities()
    private var textSearchEnabled: Boolean = true
    private var textSelectionEnabled: Boolean = true
    private var linkInteractionEnabled: Boolean = true
    private var outlineEnabled: Boolean = true
    private var searchGeneration: Int by mutableIntStateOf(0)
    private var selectionGeneration: Int by mutableIntStateOf(0)

    /** Navigates to [page]. The request is applied when a document is ready. */
    public suspend fun goToPage(page: Int) {
        require(page >= 0) { "Page index must be non-negative." }
        navigationChannel.send(PdfNavigationTarget(page = page, scrollOffset = 0, animate = true))
    }

    /** Jumps directly to [page] without animating through all intervening pages. */
    public suspend fun jumpToPage(page: Int) {
        require(page >= 0) { "Page index must be non-negative." }
        navigationChannel.send(PdfNavigationTarget(page = page, scrollOffset = 0, animate = false))
    }

    /** Navigates to the next page when one exists. */
    public suspend fun nextPage() {
        if (pageCount > 0) goToPage((currentPage + 1).coerceAtMost(pageCount - 1))
    }

    /** Navigates to the previous page when one exists. */
    public suspend fun previousPage() {
        if (pageCount > 0) goToPage((currentPage - 1).coerceAtLeast(0))
    }

    /** Sets the zoom level within the configured range. */
    public suspend fun zoomTo(zoom: Float) {
        viewportZoomCommand?.invoke(zoom) ?: updateZoom(zoom)
    }

    /** Restores the configured minimum zoom. */
    public suspend fun resetZoom() {
        zoomTo(minZoom)
    }

    /** Loads the document outline when the active backend exposes one. */
    public suspend fun loadOutline() {
        if (!capabilities.supportsOutline) {
            _outlineState.value = PdfOutlineState.Idle
            return
        }
        val document = outlineDocument
        if (document == null) {
            _outlineState.value = PdfOutlineState.Idle
            return
        }
        _outlineState.value = PdfOutlineState.Loading
        try {
            val items = document.outline()
            _outlineState.value = if (items.isEmpty()) PdfOutlineState.Empty else PdfOutlineState.Items(items)
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            _outlineState.value = PdfOutlineState.Error(error)
        }
    }

    /** Navigates to [item]'s destination and emits a one-time outline-selection event. */
    public suspend fun selectOutlineItem(item: PdfOutlineItem): Boolean {
        if (!capabilities.supportsOutline) return false
        val destination = item.destination ?: return false
        _events.tryEmit(PdfEvent.OutlineItemSelected(item))
        goToDestination(destination, animate = false)
        return true
    }

    /** Emits a link event and handles only safe in-document navigation automatically. */
    public suspend fun activateLink(link: PdfLink) {
        if (!capabilities.supportsLinkInteraction) return
        _events.tryEmit(PdfEvent.LinkClicked(link))
        if (link is PdfLink.Internal) goToDestination(link.destination, animate = false)
    }

    /**
     * Renders a low-quality thumbnail through a dedicated bounded cache.
     *
     * The returned bitmap is owned by the viewer state and must not be recycled by callers.
     */
    public suspend fun renderThumbnail(page: Int, widthPx: Int = DEFAULT_THUMBNAIL_WIDTH_PX): PdfBitmap =
        thumbnailMutex.withLock {
            require(widthPx in MIN_THUMBNAIL_WIDTH_PX..MAX_THUMBNAIL_WIDTH_PX) {
                "Thumbnail width must be between 64 and 1,024 pixels."
            }
            val document = renderDocument ?: throw PdfException.UnsupportedFeature(
                "A PDF document must be loaded before rendering thumbnails.",
            )
            require(page in 0 until document.pageCount) { "Thumbnail page is outside the document range." }
            val key = PdfThumbnailKey(page, widthPx)
            thumbnailCache.get(key)?.let { return@withLock it }
            val pageInfo = document.pageInfo(page)
            val requestedHeight = (widthPx.toFloat() / pageInfo.widthPoints * pageInfo.heightPoints)
                .toInt()
                .coerceAtLeast(1)
            val scale = minOf(
                1f,
                kotlin.math.sqrt(
                    MAX_THUMBNAIL_PIXELS.toDouble() /
                        (widthPx.toLong() * requestedHeight.toLong()).toDouble(),
                )
                    .toFloat(),
            )
            val disk = rasterDiskCache
            val diskKey = "thumbnail:$page:$widthPx"
            val bitmap = disk?.get(diskKey) ?: document.renderPage(
                page = page,
                request = PdfRenderRequest(
                    widthPx = (widthPx * scale).toInt().coerceAtLeast(1),
                    heightPx = (requestedHeight * scale).toInt().coerceAtLeast(1),
                    quality = PdfRenderQuality.Low,
                ),
            ).bitmap.also { disk?.put(diskKey,it) }
            thumbnailCache.put(key, bitmap)
            bitmap
        }

    /** Re-attempts the most recent document-opening operation. */
    public fun retry() {
        retryGeneration += 1
    }

    /**
     * Searches the opened document in page order.
     *
     * An empty [query] clears results. The operation is cancellable; callers should invoke it from
     * a coroutine and use the latest call as the current UI request. [maxResults] bounds retained
     * results for large documents.
     */
    public suspend fun search(query: String, maxResults: Int = DEFAULT_MAX_SEARCH_RESULTS) {
        require(maxResults > 0) { "maxResults must be greater than zero." }
        if (!capabilities.supportsTextSearch) {
            clearSearch()
            return
        }
        if (query.isBlank()) {
            clearSearch()
            return
        }
        val document = textDocument
        if (document == null) {
            clearSearch()
            return
        }
        val generation = ++searchGeneration
        _searchState.value = PdfSearchState.Searching(
            query = query,
            scannedPageCount = 0,
            totalPageCount = document.pageCount,
        )
        try {
            val matches = ArrayList<PdfSearchMatch>()
            var hasMore = false
            for (page in 0 until document.pageCount) {
                coroutineContext.ensureActive()
                if (generation != searchGeneration) return
                for (match in document.searchText(page, query)) {
                    if (generation != searchGeneration) return
                    if (matches.size == maxResults) {
                        hasMore = true
                        break
                    }
                    matches += match
                }
                if (hasMore) break
                val scannedPageCount = page + 1
                if (
                    scannedPageCount == document.pageCount ||
                    scannedPageCount % SEARCH_PROGRESS_PAGE_INTERVAL == 0
                ) {
                    if (generation != searchGeneration) return
                    _searchState.value = PdfSearchState.Searching(
                        query = query,
                        scannedPageCount = scannedPageCount,
                        totalPageCount = document.pageCount,
                    )
                }
            }
            if (generation != searchGeneration) return
            _searchState.value = PdfSearchState.Results(
                query = query,
                matches = matches,
                hasMore = hasMore,
            )
            _events.tryEmit(PdfEvent.SearchCompleted(query, matches.size))
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (generation == searchGeneration) {
                _searchState.value = PdfSearchState.Error(query, error)
            }
        }
    }

    /** Clears the active search result without closing the document. */
    public fun clearSearch() {
        searchGeneration += 1
        _searchState.value = PdfSearchState.Idle
    }

    /**
     * Selects a document-wide search result and requests navigation to its page.
     *
     * Returns `false` when no completed search exists or [index] is outside its retained results.
     */
    public suspend fun selectSearchResult(index: Int): Boolean {
        val results = _searchState.value as? PdfSearchState.Results ?: return false
        val match = results.matches.getOrNull(index) ?: return false
        _searchState.value = results.copy(selectedResultIndex = index)
        _events.tryEmit(PdfEvent.SearchResultSelected(index = index, page = match.page))
        goToPage(match.page)
        return true
    }

    /** Selects the next retained search result, wrapping after the last result. */
    public suspend fun nextSearchResult(): Boolean {
        val results = _searchState.value as? PdfSearchState.Results ?: return false
        if (results.matches.isEmpty()) return false
        val nextIndex = when (val currentIndex = results.selectedResultIndex) {
            null,
            results.matches.lastIndex,
            -> 0

            else -> currentIndex + 1
        }
        return selectSearchResult(nextIndex)
    }

    /** Selects the previous retained search result, wrapping before the first result. */
    public suspend fun previousSearchResult(): Boolean {
        val results = _searchState.value as? PdfSearchState.Results ?: return false
        if (results.matches.isEmpty()) return false
        val previousIndex = when (val currentIndex = results.selectedResultIndex) {
            null,
            0,
            -> results.matches.lastIndex

            else -> currentIndex - 1
        }
        return selectSearchResult(previousIndex)
    }

    /**
     * Resolves the word at [point] on [page]. Coordinates are PDF points, with a top-left origin.
     *
     * The built-in UI calls this for a long press. Clients can invoke it themselves to provide
     * another selection affordance. A renderer that does not support text selection exposes an
     * [PdfSelectionState.Error] instead of failing the viewer.
     */
    public suspend fun selectWord(page: Int, point: PdfTextPoint) {
        require(page >= 0) { "Page index must be non-negative." }
        if (!capabilities.supportsTextSelection) {
            clearSelection()
            return
        }
        val document = selectableTextDocument
        if (document == null) {
            clearSelection()
            return
        }
        val generation = ++selectionGeneration
        _selectionState.value = PdfSelectionState.Selecting
        try {
            val selection = document.selectWord(page, point)
            if (generation != selectionGeneration) return
            _selectionState.value = selection?.let(PdfSelectionState::Selected)
                ?: PdfSelectionState.Idle
            if (selection != null) {
                _events.tryEmit(PdfEvent.TextSelected(page, selection.text.length))
            }
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            if (generation == selectionGeneration) {
                _selectionState.value = PdfSelectionState.Error(error)
            }
        }
    }

    /** Clears the current text selection without changing the opened document. */
    public fun clearSelection() {
        selectionGeneration += 1
        _selectionState.value = PdfSelectionState.Idle
    }

    /**
     * Passes the selected text to a caller-owned clipboard implementation.
     *
     * This keeps the core state holder platform-neutral and lets apps choose their clipboard UX.
     * Returns `false` when there is no selection to copy.
     */
    public fun copySelectionTo(copyText: (String) -> Unit): Boolean {
        val selection = (selectionState.value as? PdfSelectionState.Selected)?.selection
            ?: return false
        copyText(selection.text)
        return true
    }

    /**
     * Supplies a password for the next document-open attempt.
     *
     * The viewer copies the value, does not save it across recreation, and clears that copy after
     * the attempt. Do not pass an array that is shared with unrelated work.
     */
    public fun submitPassword(password: CharArray) {
        require(password.isNotEmpty()) { "Password must not be empty." }
        suppliedPassword?.fill('\u0000')
        suppliedPassword = password.copyOf()
        retryGeneration += 1
    }

    internal fun configure(config: PdfViewerConfig) {
        rasterDiskCache = config.rasterDiskCache
        minZoom = config.minZoom
        maxZoom = config.maxZoom
        thumbnailCache.resize(config.maxThumbnailCacheSizeMb * BYTES_PER_MB)
        if (scrollDirection != config.scrollDirection || pageMode != config.pageMode) {
            currentScrollOffset = 0
            resetPagedPan()
        }
        scrollDirection = config.scrollDirection
        pageMode = config.pageMode
        textSearchEnabled = config.enableTextSearch
        textSelectionEnabled = config.enableTextSelection
        linkInteractionEnabled = config.enableLinkInteraction
        outlineEnabled = config.enableOutline
        updateEffectiveCapabilities()
        if (zoom !in minZoom..maxZoom) updateZoom(zoom)
    }

    internal fun updateZoom(zoom: Float) {
        val constrainedZoom = zoom.coerceIn(minZoom, maxZoom)
        if (this.zoom != constrainedZoom) {
            this.zoom = constrainedZoom
            if (constrainedZoom <= minZoom) resetPagedPan()
            _events.tryEmit(PdfEvent.ZoomChanged(constrainedZoom))
        }
    }

    /** Moves the zoomed page inside its measured bounds. */
    internal fun panPagedPageBy(delta: Offset) {
        pagedPan = constrainPagedPanOffset(pagedPan + delta)
    }

    /** Transfers the temporary pinch transform before the enlarged page publishes new bounds. */
    internal fun transferPagedPanBy(delta: Offset) {
        pagedPan += delta
    }

    internal fun constrainPagedPan(maxHorizontalPx: Float, maxVerticalPx: Float) {
        pagedPanMaxHorizontalPx = maxHorizontalPx.coerceAtLeast(0f)
        pagedPanMaxVerticalPx = maxVerticalPx.coerceAtLeast(0f)
        val constrained = constrainPagedPanOffset(pagedPan)
        if (pagedPan != constrained) pagedPan = constrained
    }

    private fun constrainPagedPanOffset(offset: Offset): Offset = Offset(
        x = offset.x.coerceIn(-pagedPanMaxHorizontalPx, pagedPanMaxHorizontalPx),
        y = offset.y.coerceIn(-pagedPanMaxVerticalPx, pagedPanMaxVerticalPx),
    )

    internal fun resetPagedPan() {
        if (pagedPan != Offset.Zero) pagedPan = Offset.Zero
    }

    internal fun onLoading() {
        pageCount = 0
        thumbnailCache.evictAll()
        clearSearch()
        clearSelection()
        _outlineState.value = PdfOutlineState.Idle
        _loadState.value = PdfLoadState.Loading
    }

    internal fun onDocumentLoaded(loadedPageCount: Int) {
        require(loadedPageCount > 0) { "A PDF document must contain at least one page." }
        pageCount = loadedPageCount
        currentPage = currentPage.coerceIn(0, loadedPageCount - 1)
        _loadState.value = PdfLoadState.Loaded(loadedPageCount)
        _events.tryEmit(PdfEvent.DocumentLoaded)
        navigationChannel.trySend(
            PdfNavigationTarget(page = currentPage, scrollOffset = currentScrollOffset, animate = false),
        )
    }

    internal fun onDocumentOpened(document: PdfDocument) {
        renderDocument = document
        textDocument = document as? PdfTextDocument
        selectableTextDocument = document as? PdfSelectableTextDocument
        outlineDocument = document as? PdfOutlineDocument
        documentCapabilities = document.toViewerCapabilities()
        updateEffectiveCapabilities()
        thumbnailCache.evictAll()
        _outlineState.value = PdfOutlineState.Idle
        clearSelection()
    }

    internal fun onDocumentClosed(document: PdfDocument) {
        if (renderDocument === document) renderDocument = null
        if (textDocument === document) textDocument = null
        if (selectableTextDocument === document) selectableTextDocument = null
        if (outlineDocument === document) outlineDocument = null
        documentCapabilities = PdfViewerCapabilities()
        updateEffectiveCapabilities()
        thumbnailCache.evictAll()
        _outlineState.value = PdfOutlineState.Idle
        clearSearch()
        clearSelection()
    }

    internal fun onViewportChanged(page: Int, scrollOffset: Int = 0) {
        currentScrollOffset = scrollOffset.coerceAtLeast(0)
        if (page != currentPage) {
            currentPage = page
            resetPagedPan()
            _events.tryEmit(PdfEvent.PageChanged(page))
        }
    }

    internal fun onError(error: Throwable) {
        pageCount = 0
        _loadState.value = PdfLoadState.Error(error)
        _events.tryEmit(PdfEvent.Error(error))
    }

    internal fun onPasswordRequired(previousPasswordWasInvalid: Boolean) {
        pageCount = 0
        _loadState.value = PdfLoadState.PasswordRequired(previousPasswordWasInvalid)
        _events.tryEmit(
            if (previousPasswordWasInvalid) PdfEvent.InvalidPassword else PdfEvent.PasswordRequired,
        )
    }

    internal fun consumePasswordForOpen(): CharArray? = suppliedPassword?.also {
        suppliedPassword = null
    }

    internal fun clearSensitiveState() {
        suppliedPassword?.fill('\u0000')
        suppliedPassword = null
    }

    private fun updateEffectiveCapabilities() {
        val previous = capabilities
        val updated = PdfViewerCapabilities(
            supportsTextSearch = textSearchEnabled && documentCapabilities.supportsTextSearch,
            supportsTextSelection = textSelectionEnabled && documentCapabilities.supportsTextSelection,
            supportsLinkInteraction = linkInteractionEnabled && documentCapabilities.supportsLinkInteraction,
            supportsOutline = outlineEnabled && documentCapabilities.supportsOutline,
        )
        capabilities = updated
        if (previous.supportsTextSearch && !updated.supportsTextSearch) clearSearch()
        if (previous.supportsTextSelection && !updated.supportsTextSelection) clearSelection()
        if (previous.supportsOutline && !updated.supportsOutline) _outlineState.value = PdfOutlineState.Idle
    }

    private suspend fun goToDestination(destination: PdfDestination, animate: Boolean) {
        destination.zoom?.let(::updateZoom)
        navigationChannel.send(
            PdfNavigationTarget(page = destination.page, scrollOffset = 0, animate = animate),
        )
    }

    internal companion object {
        private const val DEFAULT_MAX_SEARCH_RESULTS: Int = 1_000
        private const val SEARCH_PROGRESS_PAGE_INTERVAL: Int = 8
        private const val DEFAULT_THUMBNAIL_CACHE_MB: Int = 8
        private const val BYTES_PER_MB: Int = 1024 * 1024
        private const val DEFAULT_THUMBNAIL_WIDTH_PX: Int = 160
        private const val MIN_THUMBNAIL_WIDTH_PX: Int = 64
        private const val MAX_THUMBNAIL_WIDTH_PX: Int = 1_024
        private const val MAX_THUMBNAIL_PIXELS: Int = 262_144
        internal val StateSaver: Saver<PdfViewerState, Any> = listSaver(
            save = { state ->
                listOf(
                    state.currentPage,
                    state.currentScrollOffset,
                    state.zoom,
                    state.scrollDirection.name,
                    state.pageMode.name,
                )
            },
            restore = { restored ->
                PdfViewerState(
                    initialPage = restored[0] as Int,
                    initialZoom = restored[2] as Float,
                ).also { state ->
                    state.currentScrollOffset = restored[1] as Int
                    state.scrollDirection = PdfScrollDirection.valueOf(restored[3] as String)
                    state.pageMode = PdfPageMode.valueOf(restored[4] as String)
                }
            },
        )
    }
}

private fun PdfDocument.toViewerCapabilities(): PdfViewerCapabilities {
    val declaredCapabilities = this as? PdfDocumentCapabilities
    return PdfViewerCapabilities(
        supportsTextSearch = declaredCapabilities?.supportsTextSearch ?: (this is PdfTextDocument),
        supportsTextSelection = declaredCapabilities?.supportsTextSelection
            ?: (this is PdfSelectableTextDocument),
        supportsLinkInteraction = declaredCapabilities?.supportsLinks ?: (this is PdfLinkDocument),
        supportsOutline = declaredCapabilities?.supportsOutline ?: (this is PdfOutlineDocument),
    )
}

internal data class PdfNavigationTarget(
    val page: Int,
    val scrollOffset: Int,
    val animate: Boolean,
)

private data class PdfThumbnailKey(
    val page: Int,
    val widthPx: Int,
)

/** JVM-testable LRU cache; bitmaps are never recycled because callers may still draw them. */
private class PdfThumbnailCache(initialMaxSizeBytes: Int) {
    private val cache = PdfBitmapCache<PdfThumbnailKey>(initialMaxSizeBytes)
    fun get(key: PdfThumbnailKey): PdfBitmap? = cache.get(key)
    fun put(key: PdfThumbnailKey, value: PdfBitmap) = cache.put(key, value)
    fun resize(maxSizeBytes: Int) = cache.resize(maxSizeBytes)
    fun evictAll() = cache.evictAll()
}

/** Creates a [PdfViewerState] that lasts for the current composition. */
@androidx.compose.runtime.Composable
public fun rememberPdfViewerState(
    initialPage: Int = 0,
    initialZoom: Float = 1f,
): PdfViewerState {
    require(initialPage >= 0) { "initialPage must be non-negative." }
    require(initialZoom > 0f) { "initialZoom must be greater than zero." }
    return remember { PdfViewerState(initialPage, initialZoom) }
}

/** Creates a [PdfViewerState] that restores its page and zoom after recreation. */
@androidx.compose.runtime.Composable
public fun rememberSaveablePdfViewerState(
    initialPage: Int = 0,
    initialZoom: Float = 1f,
): PdfViewerState {
    require(initialPage >= 0) { "initialPage must be non-negative." }
    require(initialZoom > 0f) { "initialZoom must be greater than zero." }
    return rememberSaveable(saver = PdfViewerState.StateSaver) {
        PdfViewerState(initialPage, initialZoom)
    }
}
