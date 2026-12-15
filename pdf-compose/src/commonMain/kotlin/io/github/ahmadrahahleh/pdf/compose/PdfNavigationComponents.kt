package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import org.jetbrains.compose.resources.stringResource
import io.github.ahmadrahahleh.pdf.compose.resources.Res
import io.github.ahmadrahahleh.pdf.compose.resources.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.ahmadrahahleh.pdf.core.PdfOutlineItem
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A compact, accessible one-based current-page indicator. */
@Composable
public fun PdfPageIndicator(
    state: PdfViewerState,
    modifier: Modifier = Modifier,
) {
    val uiStyle = currentPdfViewerUiStyle
    BasicText(
        text = if (state.pageCount == 0) "– / –" else "${state.currentPage + 1} / ${state.pageCount}",
        modifier = modifier,
        style = uiStyle.pageIndicatorTextStyle.copy(textDirection = TextDirection.Ltr),
    )
}

/**
 * Displays the bookmark hierarchy exposed by the active renderer.
 *
 * It loads automatically once a document is ready. A custom [onItemClick] can supplement the
 * default internal navigation; external outline actions are not performed by the viewer.
 */
@Composable
public fun PdfOutline(
    state: PdfViewerState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    onItemClick: ((PdfOutlineItem) -> Unit)? = null,
) {
    val uiStyle = currentPdfViewerUiStyle
    val loadState by state.loadState.collectAsState()
    val outlineState by state.outlineState.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(loadState, state.capabilities.supportsOutline) {
        if (
            loadState is io.github.ahmadrahahleh.pdf.core.PdfLoadState.Loaded &&
            state.capabilities.supportsOutline
        ) {
            state.loadOutline()
        }
    }

    when (val current = outlineState) {
        PdfOutlineState.Idle,
        PdfOutlineState.Loading,
        PdfOutlineState.Empty,
        is PdfOutlineState.Error,
        -> Unit

        is PdfOutlineState.Items -> {
            val rows = remember(current.items) { current.items.flattenOutline() }
            LazyColumn(modifier = modifier, contentPadding = contentPadding) {
                itemsIndexed(
                    items = rows,
                    key = { index, row -> "${row.depth}-${row.item.title}-$index" },
                    contentType = { _, _ -> "pdf-outline-item" },
                ) { _, row ->
                    BasicText(
                        text = row.item.title,
                        modifier = Modifier
                            .padding(start = (row.depth * 16).dp, top = 8.dp, bottom = 8.dp)
                            .clickable(enabled = row.item.destination != null) {
                                onItemClick?.invoke(row.item)
                                scope.launch { state.selectOutlineItem(row.item) }
                            },
                        style = uiStyle.outlineTextStyle,
                    )
                }
            }
        }
    }
}

/** Renders one low-quality thumbnail from the state's dedicated thumbnail cache. */
@Composable
public fun PdfThumbnail(
    state: PdfViewerState,
    page: Int,
    modifier: Modifier = Modifier,
    width: Dp = 96.dp,
    contentDescription: String? = null,
) {
    val density = LocalDensity.current
    val widthPx = remember(width, density) { with(density) { width.roundToPx() } }
    var bitmap by remember(state, page, widthPx) { mutableStateOf<PdfBitmap?>(null) }

    LaunchedEffect(state, page, widthPx) {
        bitmap = runCatching { state.renderThumbnail(page, widthPx) }.getOrNull()
    }

    val rendered = bitmap ?: return
    Image(
        bitmap = rendered.asImageBitmap(),
        contentDescription = contentDescription
            ?: stringResource(Res.string.pdf_viewer_thumbnail_description, page + 1),
        modifier = modifier
            .width(width)
            .aspectRatio(rendered.pixelWidth().toFloat() / rendered.pixelHeight().coerceAtLeast(1)),
    )
}

/** A lazy thumbnail rail that jumps directly to the chosen page. */
@Composable
public fun PdfThumbnailList(
    state: PdfViewerState,
    modifier: Modifier = Modifier,
    thumbnailWidth: Dp = 96.dp,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    readingDirection: PdfReadingDirection = PdfReadingDirection.Auto,
) {
    val scope = rememberCoroutineScope()
    val isRightToLeft = readingDirection.isRightToLeft(LocalLayoutDirection.current)
    LazyRow(
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        reverseLayout = isRightToLeft,
    ) {
        items(
            count = state.pageCount,
            key = { page -> page },
            contentType = { "pdf-thumbnail" },
        ) { page ->
            PdfThumbnail(
                state = state,
                page = page,
                width = thumbnailWidth,
                modifier = Modifier.clickable { scope.launch { state.jumpToPage(page) } },
            )
        }
    }
}

/** A compact number entry that jumps directly to a far page without long animated scrolling. */
@Composable
public fun PdfPageNavigator(
    state: PdfViewerState,
    modifier: Modifier = Modifier,
) {
    val uiStyle = currentPdfViewerUiStyle
    val scope = rememberCoroutineScope()
    var pageInput by remember(state.pageCount) { mutableStateOf((state.currentPage + 1).toString()) }
    val submit: () -> Unit = submit@{
        val target = pageInput.toIntOrNull()?.minus(1) ?: return@submit
        if (target in 0 until state.pageCount) scope.launch { state.jumpToPage(target) }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = pageInput,
            onValueChange = { value -> pageInput = value.filter(Char::isDigit) },
            modifier = Modifier
                .width(64.dp)
                .background(Color.Transparent)
                .padding(4.dp),
            textStyle = uiStyle.pageNavigatorTextStyle.copy(textDirection = TextDirection.Ltr),
            singleLine = true,
        )
        Spacer(Modifier.width(8.dp))
        BasicText(
            text = stringResource(Res.string.pdf_viewer_go_to_page),
            modifier = Modifier
                .clickable(onClick = submit)
                .padding(8.dp),
            style = uiStyle.pageNavigatorTextStyle,
        )
        Spacer(Modifier.width(8.dp))
        PdfPageIndicator(state = state)
    }
}

/**
 * A draggable page-position thumb with a low-quality live preview.
 *
 * It uses [PdfViewerState.jumpToPage], so moving across a long document never animates through
 * every intermediate page. Place it as an overlay aligned to the viewer's trailing edge.
 */
@Composable
public fun PdfFastScroll(
    state: PdfViewerState,
    modifier: Modifier = Modifier,
    thumbnailWidth: Dp = 112.dp,
    trackColor: Color = Color.Unspecified,
    thumbColor: Color = Color.Unspecified,
    readingDirection: PdfReadingDirection = PdfReadingDirection.Auto,
) {
    if (state.pageCount <= 1) return

    val uiStyle = currentPdfViewerUiStyle
    val resolvedTrackColor = if (trackColor == Color.Unspecified) {
        uiStyle.fastScrollTrackColor
    } else {
        trackColor
    }
    val resolvedThumbColor = if (thumbColor == Color.Unspecified) {
        uiStyle.fastScrollThumbColor
    } else {
        thumbColor
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isRightToLeft = readingDirection.isRightToLeft(LocalLayoutDirection.current)
    var draggedPage by remember(state.pageCount) { mutableIntStateOf(state.currentPage) }
    var draggedThumbOffsetPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(state.currentPage, isDragging) {
        if (!isDragging) draggedPage = state.currentPage
    }

    BoxWithConstraints(
        modifier = modifier
            .width(40.dp)
            .fillMaxHeight(),
    ) {
        val trackHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val thumbHeight = 48.dp
        val thumbHeightPx = with(density) { thumbHeight.toPx() }
        val maxThumbOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
        val pageFraction = draggedPage.toFloat() / (state.pageCount - 1).coerceAtLeast(1)
        val restingThumbOffsetPx = pageFraction * maxThumbOffsetPx
        val thumbOffsetPx = (if (isDragging) draggedThumbOffsetPx else restingThumbOffsetPx)
            .roundToInt()

        fun updateDraggedPage(thumbOffsetPx: Float) {
            val page = fastScrollPageForThumbOffset(
                thumbOffsetPx = thumbOffsetPx,
                maxThumbOffsetPx = maxThumbOffsetPx,
                pageCount = state.pageCount,
            )
            if (page != draggedPage) {
                draggedPage = page
                scope.launch { state.jumpToPage(page) }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(4.dp)
                .fillMaxHeight()
                .background(resolvedTrackColor),
        )
        PdfFastScrollPreview(
            state = state,
            requestedPage = draggedPage,
            width = thumbnailWidth,
            isVisible = isDragging,
            modifier = Modifier
                .align(if (isRightToLeft) Alignment.TopStart else Alignment.TopEnd)
                .offset {
                    IntOffset(
                        x = if (isRightToLeft) {
                            with(density) { 32.dp.roundToPx() }
                        } else {
                            -with(density) { 32.dp.roundToPx() }
                        },
                        y = (thumbOffsetPx - thumbHeightPx / 2f).roundToInt(),
                    )
                },
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(0, thumbOffsetPx) }
                .size(width = 32.dp, height = thumbHeight)
                .background(resolvedThumbColor)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.pageCount, trackHeightPx, maxThumbOffsetPx) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            draggedThumbOffsetPx = (offset.y - thumbHeightPx / 2f)
                                .coerceIn(0f, maxThumbOffsetPx)
                            updateDraggedPage(draggedThumbOffsetPx)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            draggedThumbOffsetPx = (draggedThumbOffsetPx + dragAmount.y)
                                .coerceIn(0f, maxThumbOffsetPx)
                            updateDraggedPage(draggedThumbOffsetPx)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                    )
                },
        )
    }
}

@Composable
private fun PdfFastScrollPreview(
    state: PdfViewerState,
    requestedPage: Int,
    width: Dp,
    isVisible: Boolean,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val widthPx = remember(width, density) { with(density) { width.roundToPx() } }
    val latestRequestedPage by rememberUpdatedState(requestedPage)
    var preview by remember(state, widthPx) { mutableStateOf<FastScrollPreview?>(null) }

    // Keep the previous bitmap visible while the next thumbnail is rendered. A keyed
    // LaunchedEffect would cancel each request during a fast drag and never show a preview.
    LaunchedEffect(state, widthPx) {
        snapshotFlow { latestRequestedPage }.collect { page ->
            runCatching { state.renderThumbnail(page, widthPx) }
                .getOrNull()
                ?.let { bitmap -> preview = FastScrollPreview(page = page, bitmap = bitmap) }
        }
    }

    val rendered = preview ?: return
    Image(
        bitmap = rendered.bitmap.asImageBitmap(),
        contentDescription = if (isVisible) {
            stringResource(Res.string.pdf_viewer_fast_scroll_preview_description, rendered.page + 1)
        } else {
            null
        },
        modifier = modifier
            .alpha(if (isVisible) 1f else 0f)
            .requiredWidth(width)
            .aspectRatio(rendered.bitmap.pixelWidth().toFloat() / rendered.bitmap.pixelHeight().coerceAtLeast(1)),
    )
}

private data class FastScrollPreview(
    val page: Int,
    val bitmap: PdfBitmap,
)

internal fun fastScrollPageForThumbOffset(
    thumbOffsetPx: Float,
    maxThumbOffsetPx: Float,
    pageCount: Int,
): Int {
    if (pageCount <= 1 || maxThumbOffsetPx <= 0f) return 0
    return (
        thumbOffsetPx.coerceIn(0f, maxThumbOffsetPx) /
            maxThumbOffsetPx * (pageCount - 1)
        )
        .roundToInt()
        .coerceIn(0, pageCount - 1)
}

private data class PdfOutlineRow(
    val item: PdfOutlineItem,
    val depth: Int,
)

private fun List<PdfOutlineItem>.flattenOutline(depth: Int = 0): List<PdfOutlineRow> = buildList {
    this@flattenOutline.forEach { item ->
        add(PdfOutlineRow(item = item, depth = depth))
        addAll(item.children.flattenOutline(depth + 1))
    }
}
