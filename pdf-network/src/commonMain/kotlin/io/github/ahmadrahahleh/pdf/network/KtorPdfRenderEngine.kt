package io.github.ahmadrahahleh.pdf.network
import io.github.ahmadrahahleh.pdf.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

public class KtorPdfRenderEngine(private val delegate: PdfRenderEngine, public val downloads: PdfDownloadManager) : PdfRemoteRenderEngine {
    override val downloadState = downloads.state
    override suspend fun open(source: PdfDocumentSource, password: CharArray?): PdfDocument {
        if (source !is PdfDocumentSource.Url) return delegate.open(source,password)
        val lease = downloads.acquire(source)
        try {
            val doc = delegate.open(PdfDocumentSource.Path(lease.path),password)
            return if (doc is PdfTiledDocument) LeasedTiledPdfDocument(doc,lease) else LeasedPdfDocument(doc,lease)
        } catch (e: Throwable) { lease.close(); throw e }
    }
}
/** Retains the downloaded file for the entire native document lifetime, without dropping capabilities. */
private open class LeasedPdfDocument(private val delegate: PdfDocument, private val lease: PdfFileLease) :
    PdfDocument by delegate, PdfSelectableTextDocument, PdfLinkDocument, PdfOutlineDocument, PdfDocumentCapabilities {
    private val closeLock = Mutex()
    private var closed = false
    private val capabilities = delegate as? PdfDocumentCapabilities
    override val supportsTextSearch = capabilities?.supportsTextSearch ?: (delegate is PdfTextDocument)
    override val supportsTextSelection = capabilities?.supportsTextSelection ?: (delegate is PdfSelectableTextDocument)
    override val supportsLinks = capabilities?.supportsLinks ?: (delegate is PdfLinkDocument)
    override val supportsOutline = capabilities?.supportsOutline ?: (delegate is PdfOutlineDocument)
    override suspend fun textContents(page: Int) =
        (delegate as? PdfTextDocument ?: throw PdfException.UnsupportedFeature("Text extraction unavailable.")).textContents(page)
    override suspend fun searchText(page: Int, query: String) =
        (delegate as? PdfTextDocument ?: throw PdfException.UnsupportedFeature("Search unavailable.")).searchText(page, query)
    override suspend fun selectWord(page: Int, point: PdfTextPoint) =
        (delegate as? PdfSelectableTextDocument ?: throw PdfException.UnsupportedFeature("Selection unavailable.")).selectWord(page, point)
    override suspend fun links(page: Int) =
        (delegate as? PdfLinkDocument ?: throw PdfException.UnsupportedFeature("Links unavailable.")).links(page)
    override suspend fun outline() =
        (delegate as? PdfOutlineDocument ?: throw PdfException.UnsupportedFeature("Outline unavailable.")).outline()
    override suspend fun close() = withContext(NonCancellable + Dispatchers.Default) {
        closeLock.withLock {
            if (!closed) {
                closed = true
                try { delegate.close() } finally { lease.close() }
            }
        }
    }
}

private class LeasedTiledPdfDocument(private val tiled: PdfTiledDocument, lease: PdfFileLease) :
    LeasedPdfDocument(tiled, lease), PdfTiledDocument {
    override suspend fun renderTile(page: Int, request: PdfTileRenderRequest) = tiled.renderTile(page, request)
}
