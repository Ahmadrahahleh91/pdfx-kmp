package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Immutable
import io.github.ahmadrahahleh.pdf.core.PdfOutlineItem

/** Immutable loading state for the optional PDF bookmark/table-of-contents hierarchy. */
@Immutable
public sealed interface PdfOutlineState {
    public data object Idle : PdfOutlineState

    public data object Loading : PdfOutlineState

    public data object Empty : PdfOutlineState

    public data class Items(public val items: List<PdfOutlineItem>) : PdfOutlineState

    public data class Error(public val throwable: Throwable) : PdfOutlineState
}
