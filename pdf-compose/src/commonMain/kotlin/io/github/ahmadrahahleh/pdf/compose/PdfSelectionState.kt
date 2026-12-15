package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfTextSelection

/** Transient state for the current word selected in the open PDF document. */
public sealed interface PdfSelectionState {
    /** No text is currently selected. */
    public data object Idle : PdfSelectionState

    /** A word-selection request is in progress. */
    public data object Selecting : PdfSelectionState

    /** The current page-local text selection. */
    public data class Selected(public val selection: PdfTextSelection) : PdfSelectionState

    /** The active renderer could not resolve the requested selection. */
    public data class Error(public val throwable: Throwable) : PdfSelectionState
}
