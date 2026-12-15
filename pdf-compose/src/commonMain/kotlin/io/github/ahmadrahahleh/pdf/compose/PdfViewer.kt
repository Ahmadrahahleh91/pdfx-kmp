package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.stringResource
import io.github.ahmadrahahleh.pdf.compose.resources.Res
import io.github.ahmadrahahleh.pdf.compose.resources.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicText
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentCapabilities
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfException
import io.github.ahmadrahahleh.pdf.core.PdfLink
import io.github.ahmadrahahleh.pdf.core.PdfLinkDocument
import io.github.ahmadrahahleh.pdf.core.PdfLoadState
import io.github.ahmadrahahleh.pdf.core.PdfPageInfo
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfSearchMatch
import io.github.ahmadrahahleh.pdf.core.PdfTextBounds
import io.github.ahmadrahahleh.pdf.core.PdfTextPoint
import io.github.ahmadrahahleh.pdf.core.PdfTextSelection
import io.github.ahmadrahahleh.pdf.core.PdfTiledDocument
import kotlin.math.roundToInt
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Displays a PDF through a Compose-first API.
 *
 * Supports continuous or paged viewing, lazy rendering, pinch and double-tap zoom, nearby-page
 * prefetching, and cached Android framework rendering. [document] can be a file, URI, asset, raw
 * resource, byte array, or repeatable input stream. Page indices exposed by [state] are zero-based.
 */
@Composable
public fun PdfViewer(
    document: PdfDocumentSource,
    modifier: Modifier = Modifier,
    state: PdfViewerState = rememberPdfViewerState(),
    config: PdfViewerConfig = PdfViewerConfig(),
    renderEngine: PdfRenderEngine? = null,
    loading: @Composable () -> Unit = { DefaultPdfLoading() },
    error: @Composable (Throwable, onRetry: () -> Unit) -> Unit = { _, _ -> DefaultPdfError() },
    passwordRequired: @Composable (
        previousPasswordWasInvalid: Boolean,
        onSubmit: (CharArray) -> Unit,
    ) -> Unit = { _, _ -> DefaultPdfPasswordRequired() },
    onLinkClick: (PdfLink) -> Unit = {},
) {
    val defaultEngine = rememberPlatformPdfRenderEngine()
    val activeEngine = renderEngine ?: defaultEngine
    val loadState by state.loadState.collectAsState()
    var openedDocument by remember { mutableStateOf<PdfDocument?>(null) }

    SideEffect { state.configure(config) }

    DisposableEffect(state) {
        onDispose(state::clearSensitiveState)
    }

    LaunchedEffect(document, activeEngine, state.retryGeneration) {
        openedDocument = null
        state.onLoading()
        var documentToClose: PdfDocument? = null
        val password = state.consumePasswordForOpen()
        try {
            val loadedDocument = activeEngine.open(document, password)
            if (loadedDocument.pageCount == 0) {
                loadedDocument.close()
                throw PdfException.InvalidDocument()
            }
            documentToClose = loadedDocument
            openedDocument = loadedDocument
            state.onDocumentOpened(loadedDocument)
            state.onDocumentLoaded(loadedDocument.pageCount)
            awaitCancellation()
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            when (error) {
                is PdfException.PasswordRequired -> state.onPasswordRequired(previousPasswordWasInvalid = false)
                is PdfException.InvalidPassword -> state.onPasswordRequired(previousPasswordWasInvalid = true)
                else -> state.onError(error)
            }
        } finally {
            password?.fill('\u0000')
            if (openedDocument === documentToClose) openedDocument = null
            documentToClose?.let(state::onDocumentClosed)
            withContext(NonCancellable) { documentToClose?.close() }
        }
    }

    when (val currentLoadState = loadState) {
        PdfLoadState.Idle,
        PdfLoadState.Loading,
        -> Box(modifier = modifier, contentAlignment = Alignment.Center) { loading() }

        is PdfLoadState.Error -> Box(modifier = modifier, contentAlignment = Alignment.Center) {
            error(currentLoadState.throwable, state::retry)
        }

        is PdfLoadState.PasswordRequired -> Box(
            modifier = modifier,
            contentAlignment = Alignment.Center,
        ) {
            passwordRequired(
                currentLoadState.previousPasswordWasInvalid,
                state::submitPassword,
            )
        }

        is PdfLoadState.Loaded -> {
            val currentDocument = openedDocument
            if (currentDocument == null) {
                Box(modifier = modifier, contentAlignment = Alignment.Center) { loading() }
            } else {
                PdfDocumentContent(
                    document = currentDocument,
                    state = state,
                    config = config,
                    modifier = modifier,
                    onLinkClick = onLinkClick,
                )
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun PdfDocumentContent(
    document: PdfDocument,
    state: PdfViewerState,
    config: PdfViewerConfig,
    modifier: Modifier,
    onLinkClick: (PdfLink) -> Unit,
) {
    val shouldReverseHorizontalOrder = config.readingDirection.isRightToLeft(LocalLayoutDirection.current)
    val searchState by state.searchState.collectAsState()
    val selectionState by state.selectionState.collectAsState()
    val searchMatchesByPage = remember(searchState) {
        (searchState as? PdfSearchState.Results)
            ?.matches
            ?.groupBy(PdfSearchMatch::page)
            .orEmpty()
    }
    val activeSearchMatch = (searchState as? PdfSearchState.Results)?.selectedMatch
    val selectedText = (selectionState as? PdfSelectionState.Selected)?.selection
    val scheduler = remember(document, config.maxCacheSizeMb, config.rasterDiskCache, state) {
        PdfRenderScheduler(document, config.maxCacheSizeMb, config.rasterDiskCache, state::reportRenderDiagnostics)
    }
    val coroutineScope = rememberCoroutineScope()
    val onSelectWord: (Int, PdfTextPoint) -> Unit = remember(state, coroutineScope) {
        { page, point ->
            coroutineScope.launch { state.selectWord(page, point) }
        }
    }
    val onLinkTapped: (PdfLink) -> Unit = remember(state, coroutineScope, onLinkClick) {
        { link ->
            onLinkClick(link)
            coroutineScope.launch { state.activateLink(link) }
        }
    }
    var renderZoom by remember { mutableFloatStateOf(state.zoom) }
    var pinchActive by remember { mutableStateOf(false) }
    var animationActive by remember { mutableStateOf(false) }
    val isZoomGestureActive = pinchActive || animationActive
    var zoomAnimation by remember { mutableStateOf<Job?>(null) }
    var viewerBoundsInRoot by remember { mutableStateOf<Rect?>(null) }
    // The two scroll axes have different units and page sizes. Never reuse an old
    // vertical scroll offset as a horizontal offset (or a stale list after paging).
    val continuousListState = key(document, config.scrollDirection, config.pageMode) {
        rememberLazyListState(initialFirstVisibleItemIndex = state.currentPage)
    }
    // Positive cross-axis pan moves the page towards the right/bottom, in physical pixels.
    var continuousCrossPan by remember(document, config.scrollDirection, config.pageMode, config.pageFit, config.customPageScale) { mutableFloatStateOf(0f) }
    val pageSizes = remember(document, config.scrollDirection, config.pageMode, config.pageFit, config.customPageScale) { mutableMapOf<Int, Size>() }
    val horizontal = config.scrollDirection == PdfScrollDirection.Horizontal
    // LazyRow item offsets use the logical start of the list, not necessarily its left edge.
    val reversedMainAxis = horizontal && shouldReverseHorizontalOrder
    // Discrete zoom uses the same anchoring equations as the pinch path. The public zoom API
    // uses the viewport centre, and double-tap uses the actual tap in viewport coordinates.
    val applyAnchoredZoom: (Float, Offset?) -> Unit = remember(state, config, document, continuousListState, reversedMainAxis) {
        { requested, rootFocus ->
            val bounds = viewerBoundsInRoot
            val oldZoom = state.zoom
            val nextZoom = requested.coerceIn(config.minZoom, config.maxZoom)
            if (bounds == null || oldZoom == nextZoom) {
                state.updateZoom(nextZoom)
            } else {
                val center = Offset(bounds.width / 2f, bounds.height / 2f)
                val focus = rootFocus?.let { it - bounds.topLeft } ?: center
                val scale = nextZoom / oldZoom
                if (config.pageMode == PdfPageMode.Continuous) {
                    val main = if (!horizontal) focus.y else if (reversedMainAxis) bounds.width - focus.x else focus.x
                    val cross = if (horizontal) focus.y else focus.x
                    val crossExtent = if (horizontal) bounds.height else bounds.width
                    val anchor = continuousListState.layoutInfo.visibleItemsInfo.minByOrNull {
                        distanceToPdfInterval(main, it.offset.toFloat(), it.size.toFloat())
                    }
                    val anchorPage = anchor?.index ?: continuousListState.firstVisibleItemIndex
                    val oldOffset = anchor?.let { -it.offset.toFloat() }
                        ?: continuousListState.firstVisibleItemScrollOffset.toFloat()
                    val measured = pageSizes[anchorPage]
                    val extent = if (horizontal) measured?.height else measured?.width
                    val limit = (((extent ?: crossExtent) * nextZoom - crossExtent) / 2f).coerceAtLeast(0f)
                    continuousCrossPan = anchoredPdfPan(continuousCrossPan, cross, cross, crossExtent / 2f, scale)
                        .coerceIn(-limit, limit)
                    state.updateZoom(nextZoom)
                    continuousListState.requestScrollToItem(anchorPage, anchoredPdfScrollOffset(oldOffset, main, main, scale).roundToInt())
                } else {
                    val pan = Offset(
                        anchoredPdfPan(state.pagedPan.x, focus.x, focus.x, center.x, scale),
                        anchoredPdfPan(state.pagedPan.y, focus.y, focus.y, center.y, scale),
                    )
                    state.updateZoom(nextZoom)
                    if (nextZoom > config.minZoom) state.transferPagedPanBy(pan - state.pagedPan)
                }
            }
        }
    }
    val zoomCommand: (Float) -> Unit = remember(applyAnchoredZoom) { { zoom -> zoomAnimation?.cancel(); applyAnchoredZoom(zoom, null) } }
    DisposableEffect(state, zoomCommand) {
        state.viewportZoomCommand = zoomCommand
        onDispose { if (state.viewportZoomCommand === zoomCommand) state.viewportZoomCommand = null }
    }
    val onDoubleTap: (Offset?) -> Unit = remember(state, config, applyAnchoredZoom) {
        { focus ->
            val target = if (state.zoom > config.minZoom) config.minZoom else config.doubleTapZoom
            zoomAnimation?.cancel()
            if (!config.animateDoubleTapZoom) applyAnchoredZoom(target, focus) else {
                zoomAnimation = coroutineScope.launch {
                    val startZoom = state.zoom
                    animationActive = true
                    try {
                        val start = withFrameNanos { it }
                        var fraction = 0f
                        while (fraction < 1f) {
                            fraction = withFrameNanos { ((it-start)/180_000_000.0).toFloat().coerceIn(0f,1f) }
                            val eased = 1f-(1f-fraction)*(1f-fraction)*(1f-fraction)
                            applyAnchoredZoom(startZoom+(target-startZoom)*eased,focus)
                        }
                    } finally { animationActive=false; if (!pinchActive) renderZoom=state.zoom }
                }
            }
        }
    }
    LaunchedEffect(isZoomGestureActive, scheduler) { if (isZoomGestureActive) scheduler.cancelPrefetch() }
    LaunchedEffect(state.zoom, isZoomGestureActive) {
        if (!isZoomGestureActive) renderZoom = state.zoom
        if (state.zoom <= config.minZoom) continuousCrossPan = 0f
    }

    DisposableEffect(scheduler) {
        onDispose(scheduler::close)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(config.viewportBackgroundColor)
            .clipToBounds()
            .pointerInput(document, state, config, reversedMainAxis) {
                val touchSlop = viewConfiguration.touchSlop
                awaitPointerEventScope {
                    var previousCentroid = Offset.Zero
                    var previousSpan = 0f
                    var previousPointerIds = emptySet<androidx.compose.ui.input.pointer.PointerId>()
                    var previousSinglePointerPosition: Offset? = null
                    var accumulatedSinglePointerDelta = Offset.Zero
                    var singlePointerDragging = false
                    var pinching = false
                    var anchorPage = 0
                    var anchorScrollOffset = 0f
                    var gestureZoom = state.zoom
                    fun mainCoordinate(point: Offset): Float = when {
                        !horizontal -> point.y
                        reversedMainAxis -> size.width - point.x
                        else -> point.x
                    }
                    fun crossCoordinate(point: Offset): Float = if (horizontal) point.y else point.x
                    fun crossViewport(): Float = if (horizontal) size.height.toFloat() else size.width.toFloat()
                    fun crossLimit(page: Int, zoom: Float): Float {
                        val measured = pageSizes[page]
                        val extent = if (horizontal) measured?.height else measured?.width
                        return (((extent ?: crossViewport()) * zoom - crossViewport()) / 2f).coerceAtLeast(0f)
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pointers = event.changes.filter { it.pressed }
                            if (pointers.size >= 2) {
                                previousSinglePointerPosition = null
                                accumulatedSinglePointerDelta = Offset.Zero
                                singlePointerDragging = false
                                val centroid = Offset(
                                    pointers.sumOf { it.position.x.toDouble() }.div(pointers.size).toFloat(),
                                    pointers.sumOf { it.position.y.toDouble() }.div(pointers.size).toFloat(),
                                )
                                val span = pointers.sumOf { (it.position - centroid).getDistance().toDouble() }
                                    .div(pointers.size).toFloat()
                                val ids = pointers.map { it.id }.toSet()
                                if (!pinching) {
                                    zoomAnimation?.cancel()
                                    pinching = true
                                    pinchActive = true
                                    gestureZoom = state.zoom
                                    if (config.pageMode == PdfPageMode.Continuous) {
                                        val focalPoint = mainCoordinate(centroid)
                                        val item = continuousListState.layoutInfo.visibleItemsInfo.minByOrNull {
                                            distanceToPdfInterval(focalPoint, it.offset.toFloat(), it.size.toFloat())
                                        }
                                        anchorPage = item?.index ?: continuousListState.firstVisibleItemIndex
                                        // Negative offsets are valid: the anchor can be the SECOND visible page.
                                        anchorScrollOffset = item?.let { -it.offset.toFloat() }
                                            ?: continuousListState.firstVisibleItemScrollOffset.toFloat()
                                    }
                                } else if (ids == previousPointerIds && previousSpan > 0f && span > 0f) {
                                    val oldZoom = gestureZoom
                                    val newZoom = (oldZoom * span / previousSpan).coerceIn(config.minZoom, config.maxZoom)
                                    val scale = newZoom / oldZoom
                                    if (scale != 1f || centroid != previousCentroid) {
                                        if (config.pageMode == PdfPageMode.Continuous) {
                                            anchorScrollOffset = anchoredPdfScrollOffset(
                                                anchorScrollOffset, mainCoordinate(previousCentroid), mainCoordinate(centroid), scale,
                                            )
                                            val cross = anchoredPdfPan(
                                                continuousCrossPan, crossCoordinate(previousCentroid), crossCoordinate(centroid),
                                                crossViewport() / 2f, scale,
                                            )
                                            // Page sizes are normalized to zoom 1, so events need not wait for remeasurement.
                                            val limit = crossLimit(anchorPage, newZoom)
                                            continuousCrossPan = cross.coerceIn(-limit, limit)
                                            state.updateZoom(newZoom)
                                            continuousListState.requestScrollToItem(anchorPage, anchorScrollOffset.roundToInt())
                                        } else {
                                            val center = Offset(size.width / 2f, size.height / 2f)
                                            val pan = Offset(
                                                anchoredPdfPan(state.pagedPan.x, previousCentroid.x, centroid.x, center.x, scale),
                                                anchoredPdfPan(state.pagedPan.y, previousCentroid.y, centroid.y, center.y, scale),
                                            )
                                            state.updateZoom(newZoom)
                                            if (newZoom > config.minZoom) {
                                                state.transferPagedPanBy(pan - state.pagedPan)
                                            }
                                        }
                                        gestureZoom = newZoom
                                    }
                                }
                                previousCentroid = centroid
                                previousSpan = span
                                previousPointerIds = ids
                                pointers.forEach { it.consume() }
                            } else if (pinching) {
                                pinching = false
                                pinchActive = false
                                renderZoom = state.zoom
                                previousPointerIds = emptySet()
                                previousSinglePointerPosition = pointers.singleOrNull()?.position
                                pointers.forEach { it.consume() }
                            } else if (pointers.size == 1 && state.zoom > config.minZoom) {
                                val pointer = pointers.single()
                                previousSinglePointerPosition?.let { previousPosition ->
                                    val delta = pointer.position - previousPosition
                                    accumulatedSinglePointerDelta += delta
                                    if (!singlePointerDragging && accumulatedSinglePointerDelta.getDistance() >= touchSlop) singlePointerDragging = true
                                    if (singlePointerDragging && delta != Offset.Zero) {
                                        if (config.pageMode == PdfPageMode.Continuous) {
                                            val limit = crossLimit(state.currentPage, state.zoom)
                                            continuousCrossPan = (continuousCrossPan + crossCoordinate(delta)).coerceIn(-limit, limit)
                                            val mainDelta = if (!horizontal) delta.y else if (reversedMainAxis) -delta.x else delta.x
                                            continuousListState.dispatchRawDelta(-mainDelta)
                                        } else {
                                            state.panPagedPageBy(delta)
                                        }
                                        pointer.consume()
                                    }
                                }
                                previousSinglePointerPosition = pointer.position
                            } else {
                                previousSinglePointerPosition = null
                                accumulatedSinglePointerDelta = Offset.Zero
                                singlePointerDragging = false
                            }
                        }
                    } finally {
                        pinchActive = false
                        renderZoom = state.zoom
                    }
                }
            }
            .onGloballyPositioned { coordinates ->
                viewerBoundsInRoot = coordinates.boundsInRoot()
            },
    ) {
        val viewportWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val viewportHeightPx = constraints.maxHeight
            .takeUnless { it == Constraints.Infinity }
            ?.coerceAtLeast(1)
            ?: viewportWidthPx

        when (config.pageMode) {
            PdfPageMode.Continuous -> ContinuousPdfPages(
                document = document,
                state = state,
                config = config,
                renderZoom = renderZoom,
                isZoomGestureActive = isZoomGestureActive,
                scheduler = scheduler,
                listState = continuousListState,
                crossPan = continuousCrossPan,
                onPageMeasured = { page, width, height, zoom -> pageSizes[page] = Size(width / zoom, height / zoom) },
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                isRightToLeft = shouldReverseHorizontalOrder,
                viewerBoundsInRoot = viewerBoundsInRoot,
                searchMatchesByPage = searchMatchesByPage,
                activeSearchMatch = activeSearchMatch,
                selectedText = selectedText,
                onSelectWord = onSelectWord,
                onDoubleTap = onDoubleTap,
                onLinkTapped = onLinkTapped,
            )

            PdfPageMode.SinglePage,
            PdfPageMode.PageSnap,
            -> PagedPdfPages(
                document = document,
                state = state,
                config = config,
                renderZoom = renderZoom,
                isZoomGestureActive = isZoomGestureActive,
                scheduler = scheduler,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                isRightToLeft = shouldReverseHorizontalOrder,
                viewerBoundsInRoot = viewerBoundsInRoot,
                searchMatchesByPage = searchMatchesByPage,
                activeSearchMatch = activeSearchMatch,
                selectedText = selectedText,
                onSelectWord = onSelectWord,
                onDoubleTap = onDoubleTap,
                onLinkTapped = onLinkTapped,
            )
        }
    }
}

@Composable
private fun ContinuousPdfPages(
    document: PdfDocument,
    state: PdfViewerState,
    config: PdfViewerConfig,
    renderZoom: Float,
    isZoomGestureActive: Boolean,
    scheduler: PdfRenderScheduler,
    listState: androidx.compose.foundation.lazy.LazyListState,
    crossPan: Float,
    onPageMeasured: (Int, Int, Int, Float) -> Unit,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    isRightToLeft: Boolean,
    viewerBoundsInRoot: Rect?,
    searchMatchesByPage: Map<Int, List<PdfSearchMatch>>,
    activeSearchMatch: PdfSearchMatch?,
    selectedText: PdfTextSelection?,
    onSelectWord: (Int, PdfTextPoint) -> Unit,
    onDoubleTap: (Offset?) -> Unit,
    onLinkTapped: (PdfLink) -> Unit,
) {
    val layoutZoom = state.zoom
    LaunchedEffect(listState, document, state) {
        snapshotFlow {
            PdfViewportPosition(
                page = listState.firstVisibleItemIndex,
                scrollOffset = listState.firstVisibleItemScrollOffset,
            )
        }.distinctUntilChanged().collect { position ->
            state.onViewportChanged(position.page, position.scrollOffset)
        }
    }

    LaunchedEffect(listState, document, state) {
        state.navigationRequests.collectLatest { target ->
            val page = target.page.coerceIn(0, document.pageCount - 1)
            if (target.animate) {
                listState.animateScrollToItem(index = page, scrollOffset = target.scrollOffset)
            } else {
                listState.scrollToItem(index = page, scrollOffset = target.scrollOffset)
            }
        }
    }

    if (!isZoomGestureActive) {
        PdfPrefetchEffect(
            document = document,
            scheduler = scheduler,
            currentPage = state.currentPage,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            zoom = renderZoom,
            config = config,
        )
    }

    when (config.scrollDirection) {
        PdfScrollDirection.Vertical -> Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize(),
                userScrollEnabled = !isZoomGestureActive && state.zoom <= config.minZoom,
                verticalArrangement = Arrangement.spacedBy(config.pageSpacing),
            ) {
                items(
                    count = document.pageCount,
                    key = { page -> page },
                    contentType = { "pdf-page" },
                ) { page ->
                    Box(
                        modifier = Modifier.fillParentMaxWidth(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(Modifier.wrapContentWidth(Alignment.CenterHorizontally, unbounded = true)
                            .absoluteOffset { IntOffset(crossPan.roundToInt(), 0) }) {
                            PdfPage(
                                document = document,
                                page = page,
                                scheduler = scheduler,
                                config = config,
                                layoutZoom = layoutZoom,
                                renderZoom = renderZoom,
                                deferHighQualityRendering = isZoomGestureActive,
                                viewportWidthPx = viewportWidthPx,
                                viewportHeightPx = viewportHeightPx,
                                viewerBoundsInRoot = viewerBoundsInRoot,
                                searchMatches = searchMatchesByPage[page].orEmpty(),
                                activeSearchMatch = activeSearchMatch?.takeIf { it.page == page },
                                selectedText = selectedText?.takeIf { it.page == page },
                                onSelectWord = onSelectWord,
                                onDoubleTap = onDoubleTap,
                                onLinkTapped = onLinkTapped,
                                onPageLayoutSizeChanged = { width, height -> onPageMeasured(page, width, height, layoutZoom) },
                            )
                        }
                    }
                }
            }
        }

        PdfScrollDirection.Horizontal -> Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
        ) {
            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = isRightToLeft != (LocalLayoutDirection.current == LayoutDirection.Rtl),
                userScrollEnabled = !isZoomGestureActive && state.zoom <= config.minZoom,
                horizontalArrangement = Arrangement.spacedBy(config.pageSpacing),
            ) {
                items(
                    count = document.pageCount,
                    key = { page -> page },
                    contentType = { "pdf-page" },
                ) { page ->
                    Box(
                        modifier = Modifier
                            .fillParentMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true)
                            .absoluteOffset { IntOffset(0, crossPan.roundToInt()) }) {
                            PdfPage(
                                document = document,
                                page = page,
                                scheduler = scheduler,
                                config = config,
                                layoutZoom = layoutZoom,
                                renderZoom = renderZoom,
                                deferHighQualityRendering = isZoomGestureActive,
                                viewportWidthPx = viewportWidthPx,
                                viewportHeightPx = viewportHeightPx,
                                viewerBoundsInRoot = viewerBoundsInRoot,
                                searchMatches = searchMatchesByPage[page].orEmpty(),
                                activeSearchMatch = activeSearchMatch?.takeIf { it.page == page },
                                selectedText = selectedText?.takeIf { it.page == page },
                                onSelectWord = onSelectWord,
                                onDoubleTap = onDoubleTap,
                                onLinkTapped = onLinkTapped,
                                onPageLayoutSizeChanged = { width, height -> onPageMeasured(page, width, height, layoutZoom) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagedPdfPages(
    document: PdfDocument,
    state: PdfViewerState,
    config: PdfViewerConfig,
    renderZoom: Float,
    isZoomGestureActive: Boolean,
    scheduler: PdfRenderScheduler,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    isRightToLeft: Boolean,
    viewerBoundsInRoot: Rect?,
    searchMatchesByPage: Map<Int, List<PdfSearchMatch>>,
    activeSearchMatch: PdfSearchMatch?,
    selectedText: PdfTextSelection?,
    onSelectWord: (Int, PdfTextPoint) -> Unit,
    onDoubleTap: (Offset?) -> Unit,
    onLinkTapped: (PdfLink) -> Unit,
) {
    val pagerState = key(document, config.scrollDirection, config.pageMode) {
        rememberPagerState(
            initialPage = state.currentPage.coerceIn(0, document.pageCount - 1),
            pageCount = document::pageCount,
        )
    }

    LaunchedEffect(pagerState, document, state) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page -> state.onViewportChanged(page) }
    }

    LaunchedEffect(pagerState, document, state) {
        state.navigationRequests.collectLatest { target ->
            val page = target.page.coerceIn(0, document.pageCount - 1)
            if (target.animate) pagerState.animateScrollToPage(page) else pagerState.scrollToPage(page)
        }
    }

    if (!isZoomGestureActive) {
        PdfPrefetchEffect(
            document = document,
            scheduler = scheduler,
            currentPage = pagerState.currentPage,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            zoom = renderZoom,
            config = config,
        )
    }

    val constrainPagedPan: (Int, Int) -> Unit = remember(
        state,
        viewportWidthPx,
        viewportHeightPx,
    ) {
        { pageWidthPx, pageHeightPx ->
            state.constrainPagedPan(
                maxHorizontalPx = (pageWidthPx - viewportWidthPx) / 2f,
                maxVerticalPx = (pageHeightPx - viewportHeightPx) / 2f,
            )
        }
    }
    val pageContent: @Composable (Int) -> Unit = { page ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .absoluteOffset {
                        IntOffset(
                            x = state.pagedPan.x.roundToInt(),
                            y = state.pagedPan.y.roundToInt(),
                        )
                    },
            ) {
                PdfPage(
                    document = document,
                    page = page,
                    scheduler = scheduler,
                    config = config,
                    layoutZoom = state.zoom,
                    renderZoom = renderZoom,
                    deferHighQualityRendering = isZoomGestureActive,
                    viewportWidthPx = viewportWidthPx,
                    viewportHeightPx = viewportHeightPx,
                    viewerBoundsInRoot = viewerBoundsInRoot,
                    searchMatches = searchMatchesByPage[page].orEmpty(),
                    activeSearchMatch = activeSearchMatch?.takeIf { it.page == page },
                    selectedText = selectedText?.takeIf { it.page == page },
                    onSelectWord = onSelectWord,
                    onDoubleTap = onDoubleTap,
                    onLinkTapped = onLinkTapped,
                    onPageLayoutSizeChanged = { width, height ->
                        if (page == pagerState.currentPage) constrainPagedPan(width, height)
                    },
                )
            }
        }
    }

    when (config.scrollDirection) {
        PdfScrollDirection.Vertical -> VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !isZoomGestureActive && state.zoom <= config.minZoom,
            beyondViewportPageCount = config.preloadPages,
            key = { page -> page },
        ) { page -> pageContent(page) }

        PdfScrollDirection.Horizontal -> HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            reverseLayout = isRightToLeft != (LocalLayoutDirection.current == LayoutDirection.Rtl),
            userScrollEnabled = !isZoomGestureActive && state.zoom <= config.minZoom,
            beyondViewportPageCount = config.preloadPages,
            key = { page -> page },
        ) { page -> pageContent(page) }
    }
}

@Composable
private fun PdfPrefetchEffect(
    document: PdfDocument,
    scheduler: PdfRenderScheduler,
    currentPage: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    zoom: Float,
    config: PdfViewerConfig,
) {
    LaunchedEffect(
        document,
        scheduler,
        currentPage,
        viewportWidthPx,
        viewportHeightPx,
        zoom,
        config,
    ) {
        val prefetchPages = buildList {
            for (offset in 1..config.preloadPages) {
                val nextPage = currentPage + offset
                if (nextPage < document.pageCount) add(nextPage)
            }
            for (offset in 1..config.preloadPages) {
                val previousPage = currentPage - offset
                if (previousPage >= 0) add(previousPage)
            }
        }
        val requests = prefetchPages.mapIndexedNotNull { priority, page ->
            val pageInfo = document.pageInfo(page)
            val metrics = pageInfo.toViewportMetrics(
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                zoom = zoom,
                config = config,
            )
            val shouldUseTiles = document is PdfTiledDocument && metrics.shouldUseTiles(config)
            if (shouldUseTiles && !config.enableLowResolutionPreview) {
                return@mapIndexedNotNull null
            }
            PdfPrefetchRequest(
                page = page,
                request = if (shouldUseTiles) {
                    metrics.previewRenderRequest(config)
                } else {
                    metrics.renderRequest
                },
                priority = priority,
            )
        }
        scheduler.updatePrefetchRequests(requests)
    }
}

@Composable
private fun PdfPage(
    document: PdfDocument,
    page: Int,
    scheduler: PdfRenderScheduler,
    config: PdfViewerConfig,
    layoutZoom: Float,
    renderZoom: Float,
    deferHighQualityRendering: Boolean,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    viewerBoundsInRoot: Rect?,
    searchMatches: List<PdfSearchMatch>,
    activeSearchMatch: PdfSearchMatch?,
    selectedText: PdfTextSelection?,
    onSelectWord: (Int, PdfTextPoint) -> Unit,
    onDoubleTap: (Offset?) -> Unit,
    onLinkTapped: (PdfLink) -> Unit,
    onPageLayoutSizeChanged: (Int, Int) -> Unit = { _, _ -> },
) {
    var pageInfo by remember(document, page) { mutableStateOf<PdfPageInfo?>(null) }
    var renderedBitmap by remember(document, page) { mutableStateOf<PdfBitmap?>(null) }
    var previewBitmap by remember(document, page) { mutableStateOf<PdfBitmap?>(null) }
    var tilesMayRender by remember(document, page) { mutableStateOf(false) }
    var renderError by remember(document, page) { mutableStateOf<Throwable?>(null) }
    var pageBoundsInRoot by remember(document, page) { mutableStateOf<Rect?>(null) }
    var pageLinks by remember(document, page) { mutableStateOf<List<PdfLink>>(emptyList()) }
    val density = LocalDensity.current
    val supportsLinkInteraction = config.enableLinkInteraction && document.supportsLinks()

    LaunchedEffect(document, page) {
        try {
            pageInfo = document.pageInfo(page)
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            renderError = error
        }
    }

    LaunchedEffect(document, page, supportsLinkInteraction) {
        pageLinks = if (!supportsLinkInteraction) {
            emptyList()
        } else {
            try {
                (document as? PdfLinkDocument)?.links(page).orEmpty()
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                emptyList()
            }
        }
    }

    val layoutMetrics = pageInfo?.toViewportMetrics(
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        zoom = layoutZoom,
        config = config,
    )
    val metrics = pageInfo?.toViewportMetrics(
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        zoom = renderZoom,
        config = config,
    )
    val canRenderTiles = document is PdfTiledDocument && metrics?.shouldUseTiles(config) == true
    val visiblePageBounds = pageBoundsInRoot?.visiblePageBounds(
        viewerBoundsInRoot = viewerBoundsInRoot,
        layoutWidthPx = layoutMetrics?.layoutWidthPx,
        layoutHeightPx = layoutMetrics?.layoutHeightPx,
    )
    val tileViewportIsMeasured = pageBoundsInRoot != null && viewerBoundsInRoot != null

    LaunchedEffect(document, page, metrics, scheduler, config, canRenderTiles) {
        val renderRequest = metrics?.renderRequest ?: return@LaunchedEffect
        renderError = null
        try {
            // Keep the last bitmap stretched to the newly committed layout while the next preview
            // or tile set is being decoded. Clearing it here caused a visible flash/jump exactly
            // when a pinch gesture ended and the visual scale was committed.
            if (config.enableLowResolutionPreview || canRenderTiles) {
                previewBitmap = scheduler.render(
                    page = page,
                    request = metrics.previewRenderRequest(config),
                )
            }
            if (canRenderTiles) {
                tilesMayRender = true
            } else {
                renderedBitmap = scheduler.render(page = page, request = renderRequest)
            }
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            renderError = error
        }
    }

    val placeholderSize = pdfPageLayoutSize(
        viewportWidthPx, viewportHeightPx, DEFAULT_PAGE_ASPECT_RATIO, layoutZoom,
        config.scrollDirection, config.pageMode, config.pageFit, config.customPageScale,
    )
    val layoutWidthPx = layoutMetrics?.layoutWidthPx ?: placeholderSize.widthPx
    val layoutHeightPx = layoutMetrics?.layoutHeightPx ?: placeholderSize.heightPx
    LaunchedEffect(layoutWidthPx, layoutHeightPx, layoutZoom, viewportWidthPx, viewportHeightPx) {
        onPageLayoutSizeChanged(layoutWidthPx, layoutHeightPx)
    }
    val loadedPageInfo = pageInfo
    val pageSizeModifier = with(density) {
        if (config.pageMode == PdfPageMode.Continuous) {
            Modifier
                .width(layoutWidthPx.toDp())
                .height(layoutHeightPx.toDp())
        } else {
            // A pager constrains ordinary width/height to its viewport. The required dimensions
            // let the zoomed page exceed that viewport so it can be clipped and panned instead
            // of drawing full-page preview and tile layers at incompatible scales.
            Modifier
                .requiredWidth(layoutWidthPx.toDp())
                .requiredHeight(layoutHeightPx.toDp())
        }
    }
    Box(
        modifier = Modifier
            .then(pageSizeModifier)
            .clip(RoundedCornerShape(config.pageCornerRadius))
            .background(config.pageColor)
            .onGloballyPositioned { coordinates ->
                // boundsInRoot is clipped by default; tile mapping needs the full page rectangle.
                val origin = coordinates.positionInRoot()
                pageBoundsInRoot = Rect(origin, Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
            }
            .pointerInput(
                page,
                loadedPageInfo,
                layoutWidthPx,
                layoutHeightPx,
                onSelectWord,
                onDoubleTap,
                pageLinks,
                onLinkTapped,
            ) {
                detectTapGestures(
                    onTap = { offset ->
                        val info = loadedPageInfo ?: return@detectTapGestures
                        val point = PdfTextPoint(
                            x = (offset.x / layoutWidthPx * info.widthPoints)
                                .coerceIn(0f, info.widthPoints.toFloat()),
                            y = (offset.y / layoutHeightPx * info.heightPoints)
                                .coerceIn(0f, info.heightPoints.toFloat()),
                        )
                        pageLinks.firstOrNull { link -> link.bounds.any { bounds -> bounds.contains(point) } }
                            ?.let(onLinkTapped)
                    },
                    onDoubleTap = { point -> onDoubleTap(pageBoundsInRoot?.topLeft?.plus(point)) },
                    onLongPress = { offset ->
                        val info = loadedPageInfo ?: return@detectTapGestures
                        onSelectWord(
                            page,
                            PdfTextPoint(
                                x = (offset.x / layoutWidthPx * info.widthPoints)
                                    .coerceIn(0f, info.widthPoints.toFloat()),
                                y = (offset.y / layoutHeightPx * info.heightPoints)
                                    .coerceIn(0f, info.heightPoints.toFloat()),
                            ),
                        )
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            renderError != null -> BasicText(text = stringResource(Res.string.pdf_viewer_error))

            canRenderTiles && !deferHighQualityRendering -> PdfTileLayer(
                page = page,
                pageInfo = checkNotNull(loadedPageInfo),
                metrics = checkNotNull(metrics),
                visibleBounds = visiblePageBounds,
                scheduler = scheduler,
                config = config,
                previewBitmap = previewBitmap.takeIf { config.enableLowResolutionPreview },
                renderTiles = tilesMayRender && (!tileViewportIsMeasured || visiblePageBounds != null),
                modifier = Modifier.fillMaxSize(),
            )

            renderedBitmap != null || previewBitmap != null -> Image(
                bitmap = (renderedBitmap ?: previewBitmap)!!.asImageBitmap(),
                contentDescription = stringResource(Res.string.pdf_viewer_page_description, page + 1),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )

        }

        if (loadedPageInfo != null && searchMatches.isNotEmpty()) {
            PdfSearchHighlights(
                pageInfo = loadedPageInfo,
                matches = searchMatches,
                color = config.searchHighlightColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (loadedPageInfo != null && activeSearchMatch != null) {
            PdfSearchHighlights(
                pageInfo = loadedPageInfo,
                matches = listOf(activeSearchMatch),
                color = config.activeSearchHighlightColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (loadedPageInfo != null && selectedText != null && selectedText.bounds.isNotEmpty()) {
            PdfTextBoundsHighlights(
                pageInfo = loadedPageInfo,
                bounds = selectedText.bounds,
                color = config.selectionHighlightColor,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun PdfDocument.supportsLinks(): Boolean =
    (this as? PdfDocumentCapabilities)?.supportsLinks ?: (this is PdfLinkDocument)

@Composable
private fun PdfTileLayer(
    page: Int,
    pageInfo: PdfPageInfo,
    metrics: PdfPageViewportMetrics,
    visibleBounds: PdfPageVisibleBounds?,
    scheduler: PdfRenderScheduler,
    config: PdfViewerConfig,
    previewBitmap: PdfBitmap?,
    renderTiles: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val placements = remember(pageInfo, metrics, visibleBounds, config) {
        pageInfo.visibleTilePlacements(
            metrics = metrics,
            visibleBounds = visibleBounds,
            config = config,
        )
    }
    Box(modifier = modifier, contentAlignment = Alignment.TopStart) {
        if (previewBitmap != null) {
            Image(
                bitmap = previewBitmap.asImageBitmap(),
                contentDescription = stringResource(Res.string.pdf_viewer_page_description, page + 1),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
        }
        if (renderTiles) {
            placements.forEach { placement ->
                key(placement.request) {
                    PdfTile(
                        page = page,
                        placement = placement,
                        scheduler = scheduler,
                        density = density,
                        config = config,
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfTile(
    page: Int,
    placement: PdfTilePlacement,
    scheduler: PdfRenderScheduler,
    density: androidx.compose.ui.unit.Density,
    config: PdfViewerConfig,
) {
    var bitmap by remember(page, placement.request) { mutableStateOf<PdfBitmap?>(null) }

    LaunchedEffect(page, placement.request, scheduler, config.enableMultiResolutionTiles, config.tilePreviewRenderScale) {
        try {
            placement.request.previewRequest(config)?.let { previewRequest ->
                bitmap = scheduler.renderTile(page = page, request = previewRequest)
            }
            bitmap = scheduler.renderTile(page = page, request = placement.request)
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
        }
    }

    val tileBitmap = bitmap ?: return
    Image(
        bitmap = tileBitmap.asImageBitmap(),
        contentDescription = null,
        modifier = Modifier
            .absoluteOffset { IntOffset(placement.layoutLeftPx, placement.layoutTopPx) }
            .size(
                width = with(density) { placement.layoutWidthPx.toDp() },
                height = with(density) { placement.layoutHeightPx.toDp() },
            ),
        contentScale = ContentScale.FillBounds,
    )
}

private fun Rect.visiblePageBounds(
    viewerBoundsInRoot: Rect?,
    layoutWidthPx: Int?,
    layoutHeightPx: Int?,
): PdfPageVisibleBounds? {
    if (viewerBoundsInRoot == null || layoutWidthPx == null || layoutHeightPx == null) return null
    val intersectionLeft = maxOf(left, viewerBoundsInRoot.left)
    val intersectionTop = maxOf(top, viewerBoundsInRoot.top)
    val intersectionRight = minOf(right, viewerBoundsInRoot.right)
    val intersectionBottom = minOf(bottom, viewerBoundsInRoot.bottom)
    if (intersectionRight <= intersectionLeft || intersectionBottom <= intersectionTop) return null
    val pageWidth = width.takeIf { it > 0f } ?: return null
    val pageHeight = height.takeIf { it > 0f } ?: return null
    val relativeLeft = ((intersectionLeft - left) / pageWidth * layoutWidthPx).roundToInt()
    val relativeTop = ((intersectionTop - top) / pageHeight * layoutHeightPx).roundToInt()
    val relativeRight = ((intersectionRight - left) / pageWidth * layoutWidthPx).roundToInt()
    val relativeBottom = ((intersectionBottom - top) / pageHeight * layoutHeightPx).roundToInt()
    val boundedLeft = relativeLeft.coerceIn(0, layoutWidthPx - 1)
    val boundedTop = relativeTop.coerceIn(0, layoutHeightPx - 1)
    val boundedRight = relativeRight.coerceIn(1, layoutWidthPx)
    val boundedBottom = relativeBottom.coerceIn(1, layoutHeightPx)
    if (boundedRight <= boundedLeft || boundedBottom <= boundedTop) return null
    return PdfPageVisibleBounds(
        leftPx = boundedLeft,
        topPx = boundedTop,
        rightPx = boundedRight,
        bottomPx = boundedBottom,
    )
}

private fun PdfTextBounds.contains(point: PdfTextPoint): Boolean =
    point.x in left..right && point.y in top..bottom

@Composable
private fun PdfSearchHighlights(
    pageInfo: PdfPageInfo,
    matches: List<PdfSearchMatch>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    PdfTextBoundsHighlights(
        pageInfo = pageInfo,
        bounds = matches.flatMap(PdfSearchMatch::bounds),
        color = color,
        modifier = modifier,
    )
}

@Composable
private fun PdfTextBoundsHighlights(
    pageInfo: PdfPageInfo,
    bounds: List<PdfTextBounds>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        bounds.forEach { textBounds ->
            val highlight = textBounds.toHighlightBounds(
                pageInfo = pageInfo,
                layoutWidthPx = size.width,
                layoutHeightPx = size.height,
            )
            if (highlight.width > 0f && highlight.height > 0f) {
                drawRect(
                    color = color,
                    topLeft = Offset(highlight.left, highlight.top),
                    size = Size(highlight.width, highlight.height),
                )
            }
        }
    }
}

internal fun PdfTextBounds.toHighlightBounds(
    pageInfo: PdfPageInfo,
    layoutWidthPx: Float,
    layoutHeightPx: Float,
): PdfHighlightBounds {
    val pageWidth = pageInfo.widthPoints.toFloat()
    val pageHeight = pageInfo.heightPoints.toFloat()
    val boundedLeft = left.coerceIn(0f, pageWidth)
    val boundedTop = top.coerceIn(0f, pageHeight)
    val boundedRight = right.coerceIn(boundedLeft, pageWidth)
    val boundedBottom = bottom.coerceIn(boundedTop, pageHeight)
    return PdfHighlightBounds(
        left = boundedLeft / pageWidth * layoutWidthPx,
        top = boundedTop / pageHeight * layoutHeightPx,
        right = boundedRight / pageWidth * layoutWidthPx,
        bottom = boundedBottom / pageHeight * layoutHeightPx,
    )
}

internal data class PdfHighlightBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

internal fun PdfPageInfo.toViewportMetrics(
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    zoom: Float,
    config: PdfViewerConfig,
): PdfPageViewportMetrics {
    val layout = pdfPageLayoutSize(
        viewportWidthPx, viewportHeightPx, widthPoints.toFloat() / heightPoints.toFloat(), zoom,
        config.scrollDirection, config.pageMode, config.pageFit, config.customPageScale,
    )
    val layoutWidthPx = layout.widthPx
    val layoutHeightPx = layout.heightPx
    val qualityScale = config.renderQuality.tileQualityScale()
    val renderScale = minOf(
        qualityScale,
        kotlin.math.sqrt(
            MAX_RENDER_PIXELS.toDouble() / (layoutWidthPx.toLong() * layoutHeightPx).toDouble(),
        ).toFloat(),
    )
    val renderWidthPx = (layoutWidthPx * renderScale).roundToInt().coerceAtLeast(1)
    val renderHeightPx = (layoutHeightPx * renderScale).roundToInt().coerceAtLeast(1)
    return PdfPageViewportMetrics(
        layoutWidthPx = layoutWidthPx,
        layoutHeightPx = layoutHeightPx,
        renderRequest = PdfRenderRequest(
            widthPx = renderWidthPx,
            heightPx = renderHeightPx,
            quality = config.renderQuality,
        ),
    )
}

internal data class PdfPageViewportMetrics(
    val layoutWidthPx: Int,
    val layoutHeightPx: Int,
    val renderRequest: PdfRenderRequest,
)

private data class PdfViewportPosition(
    val page: Int,
    val scrollOffset: Int,
)

@Composable
private fun DefaultPdfLoading() {
    BasicText(
        text = stringResource(Res.string.pdf_viewer_loading),
        style = currentPdfViewerUiStyle.statusTextStyle,
    )
}

@Composable
private fun DefaultPdfError() {
    BasicText(
        text = stringResource(Res.string.pdf_viewer_error),
        style = currentPdfViewerUiStyle.statusTextStyle,
    )
}

@Composable
private fun DefaultPdfPasswordRequired() {
    BasicText(
        text = stringResource(Res.string.pdf_viewer_password_required),
        style = currentPdfViewerUiStyle.statusTextStyle,
    )
}

private const val DEFAULT_PAGE_ASPECT_RATIO = 0.707f
private const val MAX_RENDER_PIXELS = 8_388_608

internal fun PdfReadingDirection.isRightToLeft(layoutDirection: LayoutDirection): Boolean = when (this) {
    PdfReadingDirection.Auto -> layoutDirection == LayoutDirection.Rtl
    PdfReadingDirection.LeftToRight -> false
    PdfReadingDirection.RightToLeft -> true
}
