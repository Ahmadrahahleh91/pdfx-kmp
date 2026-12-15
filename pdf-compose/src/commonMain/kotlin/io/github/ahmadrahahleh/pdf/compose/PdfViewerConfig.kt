package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.ahmadrahahleh.pdf.core.PdfRenderQuality

/** Immutable configuration for the viewer's page layout, viewport, and rendering behavior. */
@Immutable
public data class PdfViewerConfig(
    public val scrollDirection: PdfScrollDirection = PdfScrollDirection.Vertical,
    public val readingDirection: PdfReadingDirection = PdfReadingDirection.Auto,
    public val pageMode: PdfPageMode = PdfPageMode.Continuous,
    public val pageFit: PdfPageFit = PdfPageFit.Width,
    public val customPageScale: Float = 1f,
    public val minZoom: Float = 1f,
    public val maxZoom: Float = 5f,
    public val doubleTapZoom: Float = 2.5f,
    public val preloadPages: Int = 1,
    public val maxCacheSizeMb: Int = 64,
    public val maxThumbnailCacheSizeMb: Int = 8,
    public val enableLowResolutionPreview: Boolean = true,
    public val previewRenderScale: Float = 0.25f,
    public val enableTileRendering: Boolean = true,
    /** Shows a low-resolution tile level before the configured tile quality becomes available. */
    public val enableMultiResolutionTiles: Boolean = true,
    public val tilePreviewRenderScale: Float = 0.5f,
    public val tileRenderingThresholdPixels: Long = 4_194_304L,
    public val tileSizePx: Int = 512,
    public val maxVisibleTiles: Int = 16,
    public val pageSpacing: Dp = 8.dp,
    public val pageCornerRadius: Dp = 4.dp,
    public val pageColor: Color = Color.White,
    /** Color visible around pages and in the separator between continuous pages. */
    public val viewportBackgroundColor: Color = Color(0xFF_2B2B2B),
    /** Enables text search when the opened renderer supports it on this device. */
    public val enableTextSearch: Boolean = true,
    /** Enables long-press text selection when the opened renderer supports it on this device. */
    public val enableTextSelection: Boolean = true,
    /** Enables activation of PDF links when the opened renderer supports it on this device. */
    public val enableLinkInteraction: Boolean = true,
    /** Enables document-outline loading when the opened renderer supports it on this device. */
    public val enableOutline: Boolean = true,
    public val searchHighlightColor: Color = Color(0x66_FFD54F),
    public val activeSearchHighlightColor: Color = Color(0xCC_F57C00),
    public val selectionHighlightColor: Color = Color(0x66_90CAF9),
    public val renderQuality: PdfRenderQuality = PdfRenderQuality.Auto,
    public val rasterDiskCache: PdfRasterDiskCache? = null,
    public val animateDoubleTapZoom: Boolean = true,
) {
    init {
        require(customPageScale in 0f..8f && customPageScale > 0f) {
            "customPageScale must be greater than zero and no greater than 8."
        }
        require(minZoom > 0f) { "minZoom must be greater than zero." }
        require(maxZoom >= minZoom) { "maxZoom must be at least minZoom." }
        require(doubleTapZoom in minZoom..maxZoom) {
            "doubleTapZoom must be within the configured zoom range."
        }
        require(preloadPages >= 0) { "preloadPages must not be negative." }
        require(maxCacheSizeMb in 1..512) { "maxCacheSizeMb must be between 1 and 512." }
        require(maxThumbnailCacheSizeMb in 1..32) {
            "maxThumbnailCacheSizeMb must be between 1 and 32."
        }
        require(previewRenderScale in 0.1f..0.75f) {
            "previewRenderScale must be between 0.1 and 0.75."
        }
        require(tilePreviewRenderScale in 0.25f..0.75f) {
            "tilePreviewRenderScale must be between 0.25 and 0.75."
        }
        require(tileRenderingThresholdPixels in MIN_TILE_THRESHOLD_PIXELS..MAX_TILE_THRESHOLD_PIXELS) {
            "tileRenderingThresholdPixels must be between 1 Mi and 64 Mi pixels."
        }
        require(tileSizePx in MIN_TILE_SIZE_PX..MAX_TILE_SIZE_PX) {
            "tileSizePx must be between 256 and 1,024 pixels."
        }
        require(maxVisibleTiles in 1..MAX_VISIBLE_TILES) {
            "maxVisibleTiles must be between 1 and 32."
        }
        require(maxTileWorkingSetBytes <= maxCacheSizeMb.toLong() * BYTES_PER_MB) {
            "Tile working set must fit within maxCacheSizeMb."
        }
        require(pageSpacing >= 0.dp) { "pageSpacing must not be negative." }
        require(pageCornerRadius >= 0.dp) { "pageCornerRadius must not be negative." }
    }

    private val maxTileWorkingSetBytes: Long
        get() = tileSizePx.toLong() * tileSizePx * BYTES_PER_ARGB_PIXEL * maxVisibleTiles

    private companion object {
        const val BYTES_PER_MB: Long = 1024L * 1024L
        const val BYTES_PER_ARGB_PIXEL: Long = 4L
        const val MIN_TILE_THRESHOLD_PIXELS: Long = 1_048_576L
        const val MAX_TILE_THRESHOLD_PIXELS: Long = 67_108_864L
        const val MIN_TILE_SIZE_PX: Int = 256
        const val MAX_TILE_SIZE_PX: Int = 1_024
        const val MAX_VISIBLE_TILES: Int = 32
    }
}
