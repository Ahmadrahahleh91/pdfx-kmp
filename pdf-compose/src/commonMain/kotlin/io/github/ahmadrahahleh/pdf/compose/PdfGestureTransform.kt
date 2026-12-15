package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.ui.geometry.Offset

/** Temporary top-left-origin transform used while a pinch is active. */
internal data class PdfPinchTransform(
    val scale: Float,
    val translation: Offset,
)

/**
 * Applies one pinch sample while preserving the document point below the previous centroid.
 *
 * With a top-left transform, a screen point is drawn as `scale * point + translation`. The new
 * translation maps the point below [previousCentroid] to [currentCentroid], which also supports a
 * moving two-finger centroid instead of anchoring every pinch to the centre of the viewport.
 */
internal fun updatePdfPinchTransform(
    previousScale: Float,
    previousTranslation: Offset,
    previousCentroid: Offset,
    currentCentroid: Offset,
    nextScale: Float,
): PdfPinchTransform {
    require(previousScale > 0f) { "previousScale must be greater than zero." }
    require(nextScale > 0f) { "nextScale must be greater than zero." }
    val appliedScaleChange = nextScale / previousScale
    return PdfPinchTransform(
        scale = nextScale,
        translation = currentCentroid -
            (previousCentroid - previousTranslation) * appliedScaleChange,
    )
}

/** Scroll position that replaces a temporary zoom transform without moving visible content. */
internal fun continuousZoomScrollOffset(
    oldScrollOffset: Float,
    scaleChange: Float,
    translation: Float,
): Float = oldScrollOffset * scaleChange - translation
