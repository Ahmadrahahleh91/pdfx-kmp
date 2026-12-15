package io.github.ahmadrahahleh.pdf.renderer.ios

import io.github.ahmadrahahleh.pdf.core.PdfTextBounds
import io.github.ahmadrahahleh.pdf.core.PdfTextPoint
import kotlinx.cinterop.*
import platform.CoreGraphics.*

/** Native PDF bottom-left coordinates -> shared top-left points, matching the raster crop. */
@OptIn(ExperimentalForeignApi::class)
internal class IosPageGeometry(
    private val nativeWidth: Double,
    private val nativeHeight: Double,
    private val visualWidth: Double,
    private val visualHeight: Double,
    private val transform: CValue<CGAffineTransform>,
) {
    fun toVisual(rect: CValue<CGRect>): PdfTextBounds? {
        val r = CGRectApplyAffineTransform(rect, transform)
        val bounds = r.useContents {
            val sx = visualWidth / nativeWidth
            val sy = visualHeight / nativeHeight
            listOf(origin.x * sx, (nativeHeight - origin.y - size.height) * sy,
                (origin.x + size.width) * sx, (nativeHeight - origin.y) * sy)
        }
        if (bounds.any { !it.isFinite() }) return null
        val l = bounds[0].coerceIn(0.0, visualWidth).toFloat()
        val t = bounds[1].coerceIn(0.0, visualHeight).toFloat()
        val rgt = bounds[2].coerceIn(0.0, visualWidth).toFloat()
        val b = bounds[3].coerceIn(0.0, visualHeight).toFloat()
        return if (rgt > l && b > t) PdfTextBounds(l, t, rgt, b) else null
    }

    fun toNative(point: PdfTextPoint): CValue<CGPoint> = CGPointApplyAffineTransform(
        CGPointMake(point.x.toDouble() * nativeWidth / visualWidth,
            nativeHeight - point.y.toDouble() * nativeHeight / visualHeight),
        CGAffineTransformInvert(transform),
    )
}
