package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfSearchMatch

/** Immutable rendering state for a document-wide text search. */
public sealed interface PdfSearchState {
    /** No active search query. */
    public data object Idle : PdfSearchState

    /** A cancellable document-wide search is running. */
    public data class Searching(
        public val query: String,
        public val scannedPageCount: Int,
        public val totalPageCount: Int,
    ) : PdfSearchState {
        init {
            require(scannedPageCount in 0..totalPageCount) {
                "scannedPageCount must be within the document page range."
            }
        }
    }

    /** Search results in page order. [hasMore] means the caller-configured result limit was reached. */
    public data class Results(
        public val query: String,
        public val matches: List<PdfSearchMatch>,
        public val hasMore: Boolean,
        public val selectedResultIndex: Int? = matches.indices.firstOrNull(),
    ) : PdfSearchState {
        init {
            require(selectedResultIndex == null || selectedResultIndex in matches.indices) {
                "selectedResultIndex must refer to an available match."
            }
        }

        /** The match currently emphasized by the viewer, if any. */
        public val selectedMatch: PdfSearchMatch?
            get() = selectedResultIndex?.let(matches::get)
    }

    /** The current renderer cannot search, or the search operation failed. */
    public data class Error(
        public val query: String,
        public val throwable: Throwable,
    ) : PdfSearchState
}
