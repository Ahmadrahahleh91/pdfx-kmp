package io.github.ahmadrahahleh.pdf.compose

import kotlin.math.roundToInt

internal data class PdfPageLayoutSize(val widthPx: Int, val heightPx: Int)

/**
 * Width-only fitting is safe for vertical continuous reading because the full page is
 * scrollable on the main axis. A horizontal list or a pager clips the cross axis / page
 * viewport, so fitting to width alone can hide the document header at the base zoom.
 * Apply the viewport constraint before zooming, never to the zoomed dimensions.
 */
internal fun pdfPageLayoutSize(
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    aspectRatio: Float,
    zoom: Float,
    scrollDirection: PdfScrollDirection,
    pageMode: PdfPageMode,
    pageFit: PdfPageFit,
    customPageScale: Float,
): PdfPageLayoutSize {
    val availableWidth = viewportWidthPx.coerceAtLeast(1).toFloat()
    val availableHeight = viewportHeightPx.coerceAtLeast(1).toFloat()
    val fitHeightWidth = availableHeight * aspectRatio
    val fitPageWidth = minOf(availableWidth, fitHeightWidth)
    val constrained = scrollDirection == PdfScrollDirection.Horizontal || pageMode != PdfPageMode.Continuous
    val baseWidth = when (pageFit) {
        PdfPageFit.Width -> if (constrained) fitPageWidth else availableWidth
        PdfPageFit.Height -> if (constrained) fitPageWidth else fitHeightWidth
        PdfPageFit.Page -> fitPageWidth
        PdfPageFit.Custom -> availableWidth * customPageScale
    }
    val scaledWidth = baseWidth * zoom
    // Derive both axes from the same unrounded scale to avoid cumulative rounding error.
    return PdfPageLayoutSize(
        scaledWidth.roundToInt().coerceAtLeast(1),
        (scaledWidth / aspectRatio).roundToInt().coerceAtLeast(1),
    )
}
