package io.github.ahmadrahahleh.pdf.compose

/** Distance from a focal coordinate to a page's visible list interval. */
internal fun distanceToPdfInterval(point: Float, start: Float, extent: Float): Float =
    when {
        point < start -> start - point
        point > start + extent -> point - start - extent
        else -> 0f
    }

/**
 * Keep the same point of the anchor page under the fingers, in logical list coordinates.
 * The offset is signed: a page below (or after) the viewport start has a negative scroll offset.
 * LazyListState, rather than this calculation, enforces document start/end boundaries.
 */
internal fun anchoredPdfScrollOffset(
    oldScrollOffset: Float,
    previousCentroid: Float,
    currentCentroid: Float,
    scale: Float,
): Float = (oldScrollOffset + previousCentroid) * scale - currentCentroid

/** Keep the same content point under the fingers on a centered, pannable axis. */
internal fun anchoredPdfPan(
    oldPan: Float,
    previousCentroid: Float,
    currentCentroid: Float,
    viewportCenter: Float,
    scale: Float,
): Float = (oldPan + viewportCenter - previousCentroid) * scale + currentCentroid - viewportCenter
