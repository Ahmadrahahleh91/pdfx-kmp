package io.github.ahmadrahahleh.pdf.network

import io.github.ahmadrahahleh.pdf.core.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.posix.*

/** HTTPS-only, bounded file streaming on iOS. Rendering begins after a complete seekable file arrives.
 * No automatic redirects, credential forwarding, persistent cache or partial resume.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosPdfNetworkRenderEngine(
    private val delegate: PdfRenderEngine,
    private val maxDownloadBytes: Long = 50L * 1024 * 1024,
    private val requestTimeoutMillis: Long = 120_000,
) : PdfRemoteRenderEngine {
    init {
        require(maxDownloadBytes in 1..100L * 1024 * 1024)
        require(requestTimeoutMillis > 0)
    }
    private val lock = Mutex()
    private val progress = MutableStateFlow<PdfRemoteDownloadState>(PdfRemoteDownloadState.Idle)
    override val downloadState: StateFlow<PdfRemoteDownloadState> = progress.asStateFlow()

    override suspend fun open(source: PdfDocumentSource, password: CharArray?): PdfDocument {
        if (source !is PdfDocumentSource.Url) return delegate.open(source, password)
        return lock.withLock {
            var path: String? = null
            var opened: PdfDocument? = null
            try {
                val url = Url(source.url)
                require(url.protocol == URLProtocol.HTTPS && url.host.isNotBlank() && url.user == null && url.password == null) {
                    "Remote PDFs require HTTPS without embedded credentials."
                }
                val filePath = NSTemporaryDirectory().trimEnd('/') + "/pdfx-${NSUUID().UUIDString}.pdf"
                path = filePath
                val size = withContext(Dispatchers.Default) { download(source, filePath) }
                progress.value = PdfRemoteDownloadState.Ready(size, usedCachedFile = false)
                val doc = delegate.open(PdfDocumentSource.Path(filePath), password)
                opened = doc
                currentCoroutineContext().ensureActive()
                if (doc is PdfTiledDocument) TemporaryTiledPdfDocument(doc, filePath) else TemporaryPdfDocument(doc, filePath)
            } catch (error: Throwable) {
                withContext(NonCancellable + Dispatchers.Default) {
                    try { opened?.close() } finally { path?.let { unlink(it) } }
                }
                if (error is CancellationException) {
                    progress.value = PdfRemoteDownloadState.Idle
                    throw error
                }
                if (error is PdfException.PasswordRequired || error is PdfException.InvalidPassword) throw error
                val failure = if (error is PdfException) error else PdfException.SourceUnavailable()
                progress.value = PdfRemoteDownloadState.Error(failure)
                throw failure
            }
        }
    }

    private suspend fun download(source: PdfDocumentSource.Url, path: String): Long {
        // Each request owns its client/session and temporary file. Disable cross-origin redirects.
        val client = HttpClient(Darwin) {
            followRedirects = false
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = this@IosPdfNetworkRenderEngine.requestTimeoutMillis
                connectTimeoutMillis = 15_000
                socketTimeoutMillis = 30_000
            }
        }
        try {
            progress.value = PdfRemoteDownloadState.Downloading(0, null, false)
            return client.prepareGet(source.url) {
                headers {
                    source.headers.forEach { (name, value) ->
                        // Keep the byte count and transport under engine control.
                        if (name.lowercase() !in setOf("host", "content-length", "transfer-encoding", "range", "accept-encoding")) append(name, value)
                    }
                    append(HttpHeaders.Accept, "application/pdf, application/octet-stream")
                    append(HttpHeaders.AcceptEncoding, "identity")
                }
            }.execute { response ->
                // A full representation only: no redirects or partial content.
                if (response.status != HttpStatusCode.OK) throw PdfException.SourceUnavailable()
                val expected = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()?.takeIf { it >= 0 }
                if (expected != null && expected > maxDownloadBytes) throw PdfException.SourceUnavailable()
                val file = fopen(path, "wb") ?: throw PdfException.SourceUnavailable()
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(64 * 1024)
                var count = 0L
                val header = ByteArray(1024)
                var headerCount = 0
                try {
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = channel.readAvailable(buffer, 0, buffer.size)
                        if (read == -1) break
                        if (read == 0) continue
                        if (count + read > maxDownloadBytes) throw PdfException.SourceUnavailable()
                        val take = minOf(read, header.size - headerCount)
                        if (take > 0) { buffer.copyInto(header, headerCount, 0, take); headerCount += take }
                        val written = buffer.usePinned { fwrite(it.addressOf(0), 1uL, read.toULong(), file) }
                        if (written != read.toULong()) throw PdfException.SourceUnavailable()
                        count += read
                        progress.value = PdfRemoteDownloadState.Downloading(count, expected?.takeIf { it >= count }, false)
                    }
                    if (count == 0L || (expected != null && count != expected)) throw PdfException.InvalidDocument()
                    if (!header.decodeToString(0, headerCount).contains("%PDF-")) throw PdfException.InvalidDocument()
                    if (fflush(file) != 0) throw PdfException.SourceUnavailable()
                    count
                } finally { fclose(file) }
            }
        } finally { client.close() }
    }
}

/** Retains the downloaded file for the entire native document lifetime, without dropping capabilities. */
@OptIn(ExperimentalForeignApi::class)
private open class TemporaryPdfDocument(private val delegate: PdfDocument, private val path: String) :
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
                try { delegate.close() } finally { unlink(path) }
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private class TemporaryTiledPdfDocument(private val tiled: PdfTiledDocument, path: String) :
    TemporaryPdfDocument(tiled, path), PdfTiledDocument {
    override suspend fun renderTile(page: Int, request: PdfTileRenderRequest) = tiled.renderTile(page, request)
}
