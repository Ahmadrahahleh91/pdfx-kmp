package io.github.ahmadrahahleh.pdf.core

/** A rectangle in PDF points, with an origin at the page's top-left corner. */
public data class PdfTextBounds(
    public val left: Float,
    public val top: Float,
    public val right: Float,
    public val bottom: Float,
) {
    init {
        require(left <= right) { "left must not be greater than right." }
        require(top <= bottom) { "top must not be greater than bottom." }
    }
}

/** A text run returned by a [PdfTextDocument]. Bounds are expressed in PDF points when available. */
public data class PdfTextContent(
    public val page: Int,
    public val text: String,
    public val bounds: List<PdfTextBounds> = emptyList(),
) {
    init {
        require(page >= 0) { "Page index must be non-negative." }
    }
}

/** A textual search match on a single PDF page. */
public data class PdfSearchMatch(
    public val page: Int,
    public val startIndex: Int,
    public val length: Int,
    public val bounds: List<PdfTextBounds> = emptyList(),
) {
    init {
        require(page >= 0) { "Page index must be non-negative." }
        require(startIndex >= 0) { "startIndex must be non-negative." }
        require(length > 0) { "length must be greater than zero." }
    }
}

/** A point on a PDF page in points, with an origin at the page's top-left corner. */
public data class PdfTextPoint(
    public val x: Float,
    public val y: Float,
) {
    init {
        require(x >= 0f) { "x must not be negative." }
        require(y >= 0f) { "y must not be negative." }
    }
}

/** Text selected from a single page. */
public data class PdfTextSelection(
    public val page: Int,
    public val text: String,
    public val bounds: List<PdfTextBounds>,
) {
    init {
        require(page >= 0) { "Page index must be non-negative." }
        require(text.isNotEmpty()) { "Selected text must not be empty." }
    }
}

/**
 * A [PdfDocument] with extracted text and page-local search support.
 *
 * Implementations must perform these operations off the main thread. A result with empty [bounds]
 * is still a real text result, but cannot be drawn as a geometric highlight by the caller.
 */
public interface PdfTextDocument : PdfDocument {
    /** Returns text runs in reading order for [page]. */
    public suspend fun textContents(page: Int): List<PdfTextContent>

    /** Finds case-sensitive occurrences of non-blank [query] on [page]. */
    public suspend fun searchText(page: Int, query: String): List<PdfSearchMatch>
}

/** A text document that can resolve the word nearest to a page-local [PdfTextPoint]. */
public interface PdfSelectableTextDocument : PdfTextDocument {
    /** Returns a word selection around [point], or null when no selectable text is nearby. */
    public suspend fun selectWord(page: Int, point: PdfTextPoint): PdfTextSelection?
}
