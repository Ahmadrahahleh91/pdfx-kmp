package io.github.ahmadrahahleh.pdf.renderer.ios

import io.github.ahmadrahahleh.pdf.core.PdfPageRegion

/** Maps rotated native PDF points into the requested raster (bottom-left coordinates). */
internal data class PdfRasterTransform(
    val scaleX: Double,
    val scaleY: Double,
    val translateX: Double,
    val translateY: Double,
)

internal fun pdfRasterTransform(
    pageWidth: Double,
    pageHeight: Double,
    nativeWidth: Double,
    nativeHeight: Double,
    width: Double,
    height: Double,
    region: PdfPageRegion?,
): PdfRasterTransform {
    require(pageWidth > 0 && pageHeight > 0 && nativeWidth > 0 && nativeHeight > 0)
    val left = region?.leftPoints?.toDouble() ?: 0.0
    val bottom = region?.bottomPoints?.toDouble() ?: pageHeight
    val regionWidth = region?.widthPoints?.toDouble() ?: pageWidth
    val regionHeight = region?.heightPoints?.toDouble() ?: pageHeight
    val sx = width / regionWidth
    val sy = height / regionHeight
    return PdfRasterTransform(
        scaleX = sx * pageWidth / nativeWidth,
        scaleY = sy * pageHeight / nativeHeight,
        translateX = -left * sx,
        translateY = -(pageHeight - bottom) * sy,
    )
}
