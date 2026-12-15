package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfPageInfo
import io.github.ahmadrahahleh.pdf.core.PdfPageRegion
import io.github.ahmadrahahleh.pdf.core.PdfRenderQuality
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTileRenderRequest
import kotlin.math.abs
import kotlin.math.roundToInt

/** The part of a laid-out page that is currently visible in the viewer, in pixels. */
internal data class PdfPageVisibleBounds(
    val leftPx: Int,
    val topPx: Int,
    val rightPx: Int,
    val bottomPx: Int,
) {
    init {
        require(leftPx >= 0 && topPx >= 0) { "Visible page bounds must not be negative." }
        require(rightPx > leftPx && bottomPx > topPx) { "Visible page bounds must not be empty." }
    }
}

/** A tile bitmap and the pixel rectangle where Compose must place it in the complete page. */
internal data class PdfTilePlacement(
    val layoutLeftPx: Int,
    val layoutTopPx: Int,
    val layoutWidthPx: Int,
    val layoutHeightPx: Int,
    val request: PdfTileRenderRequest,
)

internal fun PdfPageViewportMetrics.shouldUseTiles(config: PdfViewerConfig): Boolean =
    config.enableTileRendering &&
        layoutWidthPx.toLong() * layoutHeightPx > config.tileRenderingThresholdPixels

internal fun PdfPageViewportMetrics.previewRenderRequest(
    config: PdfViewerConfig,
): PdfRenderRequest = PdfRenderRequest(
    widthPx = (renderRequest.widthPx * config.previewRenderScale).roundToInt().coerceAtLeast(1),
    heightPx = (renderRequest.heightPx * config.previewRenderScale).roundToInt().coerceAtLeast(1),
    quality = PdfRenderQuality.Low,
)

internal fun PdfPageInfo.visibleTilePlacements(
    metrics: PdfPageViewportMetrics,
    visibleBounds: PdfPageVisibleBounds?,
    config: PdfViewerConfig,
): List<PdfTilePlacement> {
    val tileSize = config.tileSizePx
    val fallbackBounds = PdfPageVisibleBounds(
        leftPx = 0,
        topPx = 0,
        rightPx = minOf(metrics.layoutWidthPx, tileSize * 2),
        bottomPx = minOf(metrics.layoutHeightPx, tileSize * 2),
    )
    val visible = visibleBounds
        ?.clampTo(metrics.layoutWidthPx, metrics.layoutHeightPx)
        ?: fallbackBounds
    val firstColumn = visible.leftPx / tileSize
    val lastColumn = (visible.rightPx - 1) / tileSize
    val firstRow = visible.topPx / tileSize
    val lastRow = (visible.bottomPx - 1) / tileSize
    val centerX = (visible.leftPx + visible.rightPx) / 2f
    val centerY = (visible.topPx + visible.bottomPx) / 2f

    return buildList {
        for (row in firstRow..lastRow) {
            for (column in firstColumn..lastColumn) {
                val left = column * tileSize
                val top = row * tileSize
                val width = minOf(tileSize, metrics.layoutWidthPx - left)
                val height = minOf(tileSize, metrics.layoutHeightPx - top)
                if (width <= 0 || height <= 0) continue

                val region = PdfPageRegion(
                    leftPoints = left / metrics.layoutWidthPx.toFloat() * widthPoints,
                    topPoints = top / metrics.layoutHeightPx.toFloat() * heightPoints,
                    rightPoints = (left + width) / metrics.layoutWidthPx.toFloat() * widthPoints,
                    bottomPoints = (top + height) / metrics.layoutHeightPx.toFloat() * heightPoints,
                )
                val qualityScale = config.renderQuality.tileQualityScale()
                add(
                    PdfTilePlacement(
                        layoutLeftPx = left,
                        layoutTopPx = top,
                        layoutWidthPx = width,
                        layoutHeightPx = height,
                        request = PdfTileRenderRequest(
                            region = region,
                            widthPx = (width * qualityScale).roundToInt().coerceAtLeast(1),
                            heightPx = (height * qualityScale).roundToInt().coerceAtLeast(1),
                            quality = config.renderQuality,
                        ),
                    ),
                )
            }
        }
    }
        .sortedBy { placement ->
            abs(placement.layoutLeftPx + placement.layoutWidthPx / 2f - centerX) +
                abs(placement.layoutTopPx + placement.layoutHeightPx / 2f - centerY)
        }
        .take(config.maxVisibleTiles)
}

private fun PdfPageVisibleBounds.clampTo(widthPx: Int, heightPx: Int): PdfPageVisibleBounds? {
    val left = leftPx.coerceIn(0, widthPx)
    val top = topPx.coerceIn(0, heightPx)
    val right = rightPx.coerceIn(left, widthPx)
    val bottom = bottomPx.coerceIn(top, heightPx)
    return if (right > left && bottom > top) PdfPageVisibleBounds(left, top, right, bottom) else null
}

internal fun PdfRenderQuality.tileQualityScale(): Float = when (this) {
    PdfRenderQuality.Low -> 0.5f
    PdfRenderQuality.Medium -> 0.75f
    PdfRenderQuality.High,
    PdfRenderQuality.Auto,
    -> 1f
}

/** A bounded lower-resolution tile level that can be replaced by the requested tile quality. */
internal fun PdfTileRenderRequest.previewRequest(config: PdfViewerConfig): PdfTileRenderRequest? {
    if (!config.enableMultiResolutionTiles || quality == PdfRenderQuality.Low) return null
    val previewWidth = (widthPx * config.tilePreviewRenderScale).roundToInt().coerceAtLeast(1)
    val previewHeight = (heightPx * config.tilePreviewRenderScale).roundToInt().coerceAtLeast(1)
    if (previewWidth == widthPx && previewHeight == heightPx) return null
    return copy(
        widthPx = previewWidth,
        heightPx = previewHeight,
        quality = PdfRenderQuality.Low,
    )
}
