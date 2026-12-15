package io.github.ahmadrahahleh.pdf.compose.testing
import io.github.ahmadrahahleh.pdf.compose.PdfViewerState
import io.github.ahmadrahahleh.pdf.core.PdfLoadState

public data class PdfViewerSnapshot(public val page: Int, public val pageCount: Int, public val zoom: Float, public val loaded: Boolean)
public fun PdfViewerState.snapshot(): PdfViewerSnapshot = PdfViewerSnapshot(currentPage, pageCount, zoom, loadState.value is PdfLoadState.Loaded)
