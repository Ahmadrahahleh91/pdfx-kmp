package io.github.ahmadrahahleh.pdf.core


/** A repeatable source from which a PDF document can be opened. */
public sealed class PdfDocumentSource {

    /** A PDF stored in the app-accessible file system. */
    public data class File(val file: PdfFile) : PdfDocumentSource()

    /** A platform-neutral absolute local path. */
    public data class Path(val path: String) : PdfDocumentSource() {
        init { require(path.isNotBlank()) }
    }

    /** A PDF exposed by a [Uri], including a `content://` URI returned by the system picker. */
    public data class Uri(val uri: PdfUri) : PdfDocumentSource()

    /** An in-memory PDF. The supplied bytes are defensively copied. */
    public class Bytes(bytes: ByteArray) : PdfDocumentSource() {
        private val content: ByteArray = bytes.copyOf()

        public val bytes: ByteArray
            get() = content.copyOf()

        override fun equals(other: Any?): Boolean =
            other is Bytes && content.contentEquals(other.content)

        override fun hashCode(): Int = content.contentHashCode()
    }

    /**
     * A source which opens a new stream every time the document is opened.
     * The caller owns the stream returned by the supplier until the viewer closes it.
     */
    public class Stream(public val openStream: () -> PdfInputStream) : PdfDocumentSource()

    /** A PDF packaged in this library or the consuming app's assets. */
    public data class Asset(val path: String) : PdfDocumentSource() {
        init {
            require(path.isNotBlank()) { "Asset path must not be blank." }
        }
    }

    /** A PDF packaged as a raw Android resource. */
    public data class Resource(val resourceId: Int) : PdfDocumentSource() {
        init {
            require(resourceId != 0) { "Raw resource ID must not be zero." }
        }
    }

    /**
     * A remote HTTP(S) PDF source.
     *
     * Add the optional `pdf-network` artifact and wrap the renderer with
     * `PdfNetworkRenderEngine` before passing this source to [PdfViewer][io.github.ahmadrahahleh.pdf.compose.PdfViewer].
     * The core and local renderer artifacts deliberately do not perform network I/O.
     */
    public class Url(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ) : PdfDocumentSource() {
        public val url: String = url.trim().also {
            require(it.isNotBlank()) { "URL must not be blank." }
        }

        private val requestHeaders: Map<String, String> = headers.toMap().also { copiedHeaders ->
            copiedHeaders.forEach { (name, value) ->
                require(name.isNotBlank()) { "HTTP header names must not be blank." }
                require('\r' !in name && '\n' !in name) { "HTTP header names must be one line." }
                require('\r' !in value && '\n' !in value) { "HTTP header values must be one line." }
            }
        }

        /** A defensive copy of the headers that are sent by the optional network backend. */
        public val headers: Map<String, String>
            get() = requestHeaders.toMap()

        override fun equals(other: Any?): Boolean =
            other is Url && url == other.url && requestHeaders == other.requestHeaders

        override fun hashCode(): Int = 31 * url.hashCode() + requestHeaders.hashCode()
    }
}
