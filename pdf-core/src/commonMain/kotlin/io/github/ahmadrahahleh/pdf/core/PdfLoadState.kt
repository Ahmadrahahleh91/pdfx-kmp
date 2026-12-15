package io.github.ahmadrahahleh.pdf.core

/** The lifecycle state of opening a PDF document. */
public sealed interface PdfLoadState {
    /** No document-opening operation is currently running. */
    public data object Idle : PdfLoadState

    /** The source is being resolved and opened by the renderer. */
    public data object Loading : PdfLoadState

    /** The document is ready to render. */
    public data class Loaded(public val pageCount: Int) : PdfLoadState {
        init {
            require(pageCount > 0) { "A loaded PDF must contain at least one page." }
        }
    }

    /** The document could not be opened. */
    public data class Error(public val throwable: Throwable) : PdfLoadState

    /** A password must be supplied before the document can be opened. */
    public data class PasswordRequired(public val previousPasswordWasInvalid: Boolean) : PdfLoadState

}
