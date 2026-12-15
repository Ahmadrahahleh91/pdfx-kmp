package io.github.ahmadrahahleh.pdf.core


/** Opens a [PdfDocumentSource] using a concrete platform PDF backend. */
public interface PdfRenderEngine {
    /**
     * Opens [source]. The caller must close the returned document.
     *
     * [password] is used only by a backend that supports protected PDFs. Callers should clear any
     * password array they own after use and must never log it.
     */
    public suspend fun open(
        source: PdfDocumentSource,
        password: CharArray? = null,
    ): PdfDocument
}

/** A single opened PDF document. Page indices are always zero-based. */
public interface PdfDocument {
    /** The number of pages in the document. */
    public val pageCount: Int

    /** Returns immutable dimensions for [page]. */
    public suspend fun pageInfo(page: Int): PdfPageInfo

    /** Renders [page] according to [request]. */
    public suspend fun renderPage(page: Int, request: PdfRenderRequest): PdfRenderedPage

    /** Releases file descriptors, renderer resources, and any temporary source file. */
    public suspend fun close()
}

/**
 * Optional declaration of features an opened document can provide on the current device.
 *
 * Renderers should report `false` rather than expose an operation that is known to fail on the
 * current API level. Consumers can use this to hide optional controls without probing through an
 * exception. A renderer that does not implement this contract keeps the interface-based defaults
 * used by `PdfViewer`.
 */
public interface PdfDocumentCapabilities {
    public val supportsTextSearch: Boolean
    public val supportsTextSelection: Boolean
    public val supportsLinks: Boolean
    public val supportsOutline: Boolean
}

/**
 * An optional capability for documents that can render a rectangular part of a page.
 *
 * The rectangle is expressed in PDF points, with an origin at the visual top-left of the page.
 * Compose uses this capability for high-zoom pages so it can render only the visible tiles rather
 * than allocating one bitmap for the complete page.
 */
public interface PdfTiledDocument : PdfDocument {
    /** Renders one rectangular [PdfPageRegion] from [page]. */
    public suspend fun renderTile(page: Int, request: PdfTileRenderRequest): PdfRenderedTile
}

/** Immutable PDF page dimensions expressed in PDF points (1/72 inch). */
public data class PdfPageInfo(
    public val page: Int,
    public val widthPoints: Int,
    public val heightPoints: Int,
    /** Clockwise PDF page rotation already reflected by the visual width and height. */
    public val rotationDegrees: Int = 0,
) {
    init {
        require(page >= 0) { "Page index must be non-negative." }
        require(widthPoints > 0 && heightPoints > 0) { "Page dimensions must be positive." }
        require(rotationDegrees in VALID_ROTATIONS) {
            "Page rotation must be one of 0, 90, 180, or 270 degrees."
        }
    }

    private companion object {
        val VALID_ROTATIONS: Set<Int> = setOf(0, 90, 180, 270)
    }
}

/** Pixel dimensions and quality requested from a renderer. */
public data class PdfRenderRequest(
    public val widthPx: Int,
    public val heightPx: Int,
    public val quality: PdfRenderQuality = PdfRenderQuality.Auto,
) {
    init {
        require(widthPx > 0 && heightPx > 0) { "Render dimensions must be positive." }
    }
}

/** The rendered page returned by a [PdfDocument]. */
public data class PdfRenderedPage(
    public val page: Int,
    public val bitmap: PdfBitmap,
    public val widthPx: Int,
    public val heightPx: Int,
)

/** A non-empty rectangular region of a PDF page, measured in PDF points. */
public data class PdfPageRegion(
    public val leftPoints: Float,
    public val topPoints: Float,
    public val rightPoints: Float,
    public val bottomPoints: Float,
) {
    init {
        require(
            leftPoints.isFinite() &&
                topPoints.isFinite() &&
                rightPoints.isFinite() &&
                bottomPoints.isFinite(),
        ) { "Tile bounds must be finite." }
        require(leftPoints >= 0f && topPoints >= 0f) {
            "Tile bounds must not start outside the page."
        }
        require(rightPoints > leftPoints && bottomPoints > topPoints) {
            "Tile bounds must have positive width and height."
        }
    }

    public val widthPoints: Float get() = rightPoints - leftPoints
    public val heightPoints: Float get() = bottomPoints - topPoints
}

/** Pixel dimensions and source region requested for one high-resolution page tile. */
public data class PdfTileRenderRequest(
    public val region: PdfPageRegion,
    public val widthPx: Int,
    public val heightPx: Int,
    public val quality: PdfRenderQuality = PdfRenderQuality.Auto,
) {
    init {
        require(widthPx > 0 && heightPx > 0) { "Tile render dimensions must be positive." }
    }
}

/** The rendered bitmap for [PdfTileRenderRequest.region] on one page. */
public data class PdfRenderedTile(
    public val page: Int,
    public val region: PdfPageRegion,
    public val bitmap: PdfBitmap,
    public val widthPx: Int,
    public val heightPx: Int,
)

/** Rendering quality hint. Backend-specific renderers may map this to a scale policy. */
public enum class PdfRenderQuality {
    Low,
    Medium,
    High,
    Auto,
}
