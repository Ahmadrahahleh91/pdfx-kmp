package io.github.ahmadrahahleh.pdf.core

/** A page-local destination inside the currently open PDF. Page indices are zero-based. */
public data class PdfDestination(
    public val page: Int,
    public val xPoints: Float? = null,
    public val yPoints: Float? = null,
    public val zoom: Float? = null,
) {
    init {
        require(page >= 0) { "Destination page must not be negative." }
        require(xPoints == null || xPoints.isFinite() && xPoints >= 0f) {
            "Destination xPoints must be null or a non-negative finite value."
        }
        require(yPoints == null || yPoints.isFinite() && yPoints >= 0f) {
            "Destination yPoints must be null or a non-negative finite value."
        }
        require(zoom == null || zoom.isFinite() && zoom > 0f) {
            "Destination zoom must be null or a positive finite value."
        }
    }
}

/** An interactive PDF link and its hit bounds in PDF points. */
public sealed interface PdfLink {
    public val page: Int
    public val bounds: List<PdfTextBounds>

    /** Navigates to a page in the same PDF. */
    public data class Internal(
        override val page: Int,
        override val bounds: List<PdfTextBounds>,
        public val destination: PdfDestination,
    ) : PdfLink {
        init {
            require(page >= 0) { "Link page must not be negative." }
        }
    }

    /** Delegates a URI such as HTTPS, mailto, or a custom scheme to the consuming app. */
    public data class External(
        override val page: Int,
        override val bounds: List<PdfTextBounds>,
        public val uri: String,
    ) : PdfLink {
        init {
            require(page >= 0) { "Link page must not be negative." }
            require(uri.isNotBlank()) { "External link URI must not be blank." }
        }
    }
}

/** One immutable node in the document's bookmark/table-of-contents hierarchy. */
public data class PdfOutlineItem(
    public val title: String,
    public val destination: PdfDestination?,
    public val children: List<PdfOutlineItem> = emptyList(),
) {
    init {
        require(title.isNotBlank()) { "Outline item title must not be blank." }
    }
}

/** Optional capability for documents exposing page-local internal and external links. */
public interface PdfLinkDocument : PdfDocument {
    /** Returns all supported links on [page]. */
    public suspend fun links(page: Int): List<PdfLink>
}

/** Optional capability for documents exposing a bookmark/table-of-contents hierarchy. */
public interface PdfOutlineDocument : PdfDocument {
    /** Returns the top-level outline nodes. An empty list means the document has no outline. */
    public suspend fun outline(): List<PdfOutlineItem>
}
