package io.github.ahmadrahahleh.pdf.core

/** One-time events emitted by [io.github.ahmadrahahleh.pdf.compose.PdfViewerState]. */
public sealed interface PdfEvent {
    public data class PageChanged(public val page: Int) : PdfEvent

    public data class ZoomChanged(public val zoom: Float) : PdfEvent

    public data object DocumentLoaded : PdfEvent

    public data object PasswordRequired : PdfEvent

    public data object InvalidPassword : PdfEvent

    public data class SearchCompleted(
        public val query: String,
        public val resultCount: Int,
    ) : PdfEvent

    public data class SearchResultSelected(
        public val index: Int,
        public val page: Int,
    ) : PdfEvent

    public data class TextSelected(
        public val page: Int,
        public val characterCount: Int,
    ) : PdfEvent

    public data class LinkClicked(public val link: PdfLink) : PdfEvent

    public data class OutlineItemSelected(public val item: PdfOutlineItem) : PdfEvent

    public data class Error(public val throwable: Throwable) : PdfEvent
}
