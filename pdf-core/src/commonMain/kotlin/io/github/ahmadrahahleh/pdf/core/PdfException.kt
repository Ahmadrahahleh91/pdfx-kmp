package io.github.ahmadrahahleh.pdf.core

/** Base exception for failures reported by this PDF SDK. */
public sealed class PdfException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    /** The document could not be read as a supported PDF. */
    public class InvalidDocument(cause: Throwable? = null) :
        PdfException("The document is not a valid or supported PDF.", cause)

    /** The source cannot currently be opened. */
    public class SourceUnavailable(cause: Throwable? = null) :
        PdfException("The PDF source is unavailable.", cause)

    /** The document needs a password before it can be opened. */
    public class PasswordRequired(cause: Throwable? = null) :
        PdfException("The document requires a password.", cause)

    /** The supplied password cannot open the document. */
    public class InvalidPassword(cause: Throwable? = null) :
        PdfException("The supplied document password is invalid.", cause)

    /** The requested operation is not supported by the installed backend. */
    public class UnsupportedFeature(message: String) : PdfException(message)

    /** A page could not be rendered. */
    public class RenderingFailed(cause: Throwable? = null) :
        PdfException("The PDF page could not be rendered.", cause)
}
