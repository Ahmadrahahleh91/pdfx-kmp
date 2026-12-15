package io.github.ahmadrahahleh.pdf.network

import android.content.Context
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfException
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Optional [PdfRenderEngine] decorator that downloads [PdfDocumentSource.Url] into a bounded disk
 * cache before delegating to a local PDF renderer.
 *
 * The supplied [delegate] remains responsible for rendering and password handling. Network I/O,
 * cleartext policy, redirect validation, and cache ownership stay isolated in `pdf-network`.
 */
public class PdfNetworkRenderEngine(
    context: Context,
    private val delegate: PdfRenderEngine,
    private val config: PdfNetworkConfig = PdfNetworkConfig(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfRemoteRenderEngine {
    private val _downloadState = MutableStateFlow<PdfRemoteDownloadState>(PdfRemoteDownloadState.Idle)
    private val cache = PdfDiskCache(
        context = context.applicationContext ?: context,
        config = config,
        publishState = { state -> _downloadState.value = state },
    )

    /** Progress for the currently requested remote source; it deliberately omits URLs and headers. */
    override val downloadState: StateFlow<PdfRemoteDownloadState> = _downloadState.asStateFlow()

    override suspend fun open(
        source: PdfDocumentSource,
        password: CharArray?,
    ): PdfDocument = withContext(dispatcher) {
        val localSource = if (source is PdfDocumentSource.Url) {
            PdfDocumentSource.File(cache.materialize(source))
        } else {
            source
        }
        delegate.open(localSource, password)
    }

    /** Deletes all remote PDFs and metadata owned by this engine's disk cache. */
    public suspend fun clearCache() {
        withContext(dispatcher) { cache.clear() }
    }

    /**
     * Deletes the cached response, resume file, and metadata for one remote [source].
     *
     * Returns false when this engine has no files for the source. The current viewer can continue
     * drawing an already-open document; a future open of the same URL downloads it again.
     */
    public suspend fun removeCachedPdf(source: PdfDocumentSource.Url): Boolean =
        withContext(dispatcher) { cache.remove(source) }
}

private class PdfDiskCache(
    private val context: Context,
    private val config: PdfNetworkConfig,
    private val publishState: (PdfRemoteDownloadState) -> Unit,
) {
    private val mutex = Mutex()
    private val directory: File = config.resolveCacheDirectory(context.cacheDir)

    suspend fun materialize(source: PdfDocumentSource.Url): File = mutex.withLock {
        ensureDirectory()
        val key = PdfRemoteUrlPolicy.cacheKey(source)
        val destination = documentFile(key)
        val existingMetadata = readMetadata(key)
        val now = System.currentTimeMillis()
        val freshMetadata = existingMetadata?.takeIf {
            it.isFresh(now, config.maxCacheAgeMillis)
        }
        if (destination.isFile && freshMetadata != null) {
            writeMetadata(key, freshMetadata.copy(accessedAtMillis = now))
            publishState(PdfRemoteDownloadState.Ready(destination.length(), usedCachedFile = true))
            return@withLock destination
        }

        val partial = partialFile(key)
        try {
            val needsRevalidation = destination.isFile && existingMetadata?.hasValidator() == true &&
                config.revalidateStaleCacheEntries
            if (needsRevalidation) publishState(PdfRemoteDownloadState.Revalidating)
            when (
                val result = download(
                    source = source,
                    partial = partial,
                    conditionalMetadata = existingMetadata?.takeIf { needsRevalidation },
                    partialMetadata = readPartialMetadata(key),
                )
            ) {
                PdfDownloadResult.NotModified -> {
                    partial.delete()
                    partialMetadataFile(key).delete()
                    val metadata = checkNotNull(existingMetadata).copy(
                        downloadedAtMillis = now,
                        accessedAtMillis = now,
                    )
                    writeMetadata(key, metadata)
                    publishState(PdfRemoteDownloadState.Ready(destination.length(), usedCachedFile = true))
                    destination
                }

                is PdfDownloadResult.Downloaded -> {
                    requirePdfHeader(partial)
                    replace(destination, partial)
                    partialMetadataFile(key).delete()
                    writeMetadata(
                        key,
                        PdfCacheMetadata(
                            downloadedAtMillis = now,
                            accessedAtMillis = now,
                            etag = result.etag,
                            lastModified = result.lastModified,
                        ),
                    )
                    trimToSize(excluding = destination)
                    publishState(PdfRemoteDownloadState.Ready(destination.length(), usedCachedFile = false))
                    destination
                }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (destination.isFile && config.allowStaleCacheOnNetworkFailure) {
                writeMetadata(
                    key,
                    (
                        existingMetadata ?: PdfCacheMetadata(
                            downloadedAtMillis = destination.lastModified(),
                            accessedAtMillis = destination.lastModified(),
                        )
                    )
                        .copy(accessedAtMillis = now),
                )
                publishState(PdfRemoteDownloadState.Ready(destination.length(), usedCachedFile = true))
                destination
            } else {
                val remoteError = error.asRemoteSourceException()
                publishState(PdfRemoteDownloadState.Error(remoteError))
                throw remoteError
            }
        }
    }

    suspend fun clear() {
        mutex.withLock {
            directory.listFiles()?.forEach(File::delete)
        }
    }

    suspend fun remove(source: PdfDocumentSource.Url): Boolean = mutex.withLock {
        if (!directory.isDirectory) return@withLock false
        val key = PdfRemoteUrlPolicy.cacheKey(source)
        var removedAnyFile = false
        cacheFilesFor(key).forEach { file ->
            if (file.exists()) {
                if (!file.delete()) {
                    throw PdfException.SourceUnavailable(
                        IOException("Unable to delete a cached remote PDF file."),
                    )
                }
                removedAnyFile = true
            }
        }
        removedAnyFile
    }

    private fun ensureDirectory() {
        if (!directory.exists() && !directory.mkdirs()) {
            throw PdfException.SourceUnavailable(
                IOException("Unable to create the remote PDF cache directory."),
            )
        }
        if (!directory.isDirectory) {
            throw PdfException.SourceUnavailable(
                IOException("The remote PDF cache path is not a directory."),
            )
        }
    }

    private fun download(
        source: PdfDocumentSource.Url,
        partial: File,
        conditionalMetadata: PdfCacheMetadata?,
        partialMetadata: PdfPartialMetadata?,
    ): PdfDownloadResult {
        var mayResume = config.enableHttpRangeRequests && config.enableDownloadResumption &&
            partial.isFile && partial.length() in 1 until config.maxDownloadBytes &&
            partialMetadata?.etag != null
        var mayUseHttpRanges = config.enableHttpRangeRequests
        while (true) {
            val resumeOffset = if (mayResume) partial.length() else 0L
            val requestedRangeStart = when {
                mayResume -> resumeOffset
                mayUseHttpRanges -> 0L
                else -> null
            }
            val requestHeaders = source.headers.toTransportHeaders(
                conditionalMetadata = conditionalMetadata,
                rangeStart = requestedRangeStart,
                ifRangeEtag = partialMetadata?.etag.takeIf { mayResume },
            )
            var url = PdfRemoteUrlPolicy.initialUrl(source, config)
            var headers = requestHeaders
            var redirects = 0
            while (true) {
                val connection = (url.openConnection() as? HttpURLConnection)
                    ?: throw IOException("The remote PDF URL is not an HTTP connection.")
                try {
                    connection.requestMethod = "GET"
                    connection.instanceFollowRedirects = false
                    connection.useCaches = false
                    connection.connectTimeout = config.connectTimeoutMillis
                    connection.readTimeout = config.readTimeoutMillis
                    for ((name, value) in headers) connection.setRequestProperty(name, value)

                    when (val status = connection.responseCode) {
                        in HTTP_REDIRECT_CODES -> {
                            if (redirects >= config.maxRedirects) {
                                throw IOException("The remote PDF exceeded the redirect limit.")
                            }
                            val location = connection.getHeaderField("Location")
                                ?: throw IOException("The remote PDF redirect did not provide a location.")
                            val redirect = PdfRemoteUrlPolicy.redirect(url, location, headers, config)
                            url = redirect.url
                            headers = redirect.headers
                            redirects += 1
                        }

                        HTTP_NOT_MODIFIED -> return PdfDownloadResult.NotModified

                        HTTP_RANGE_NOT_SATISFIABLE -> {
                            if (!mayUseHttpRanges) {
                                throw IOException("The remote PDF rejected the requested byte range.")
                            }
                            partial.delete()
                            mayResume = false
                            mayUseHttpRanges = false
                            break
                        }

                        HTTP_PARTIAL_CONTENT,
                        HTTP_OK,
                        -> {
                            val contentRange = connection.getHeaderField("Content-Range")?.toPdfContentRange()
                            val append = status == HTTP_PARTIAL_CONTENT && mayResume
                            if (
                                status == HTTP_PARTIAL_CONTENT &&
                                (contentRange == null || contentRange.start != requestedRangeStart)
                            ) {
                                throw IOException("The remote PDF returned an unexpected byte range.")
                            }
                            val startOffset = if (append) resumeOffset else 0L
                            val totalBytes = contentRange?.totalBytes
                                ?: connection.getHeaderField("Content-Length")?.toLongOrNull()
                                    ?.let { length -> startOffset + length }
                            totalBytes?.let(::requireWithinDownloadLimit)
                            val etag = connection.getHeaderField("ETag").safeValidator()
                            val lastModified = connection.getHeaderField("Last-Modified").safeValidator()
                            writePartialMetadata(
                                partial.nameWithoutExtension,
                                PdfPartialMetadata(etag = etag, lastModified = lastModified),
                            )
                            connection.inputStream.use { input ->
                                FileOutputStream(partial, append).buffered().use { output ->
                                    input.copyToBounded(
                                        output = output,
                                        initialBytes = startOffset,
                                        totalBytes = totalBytes,
                                        isResuming = append,
                                    )
                                }
                            }
                            return PdfDownloadResult.Downloaded(etag = etag, lastModified = lastModified)
                        }

                        else -> throw IOException("The remote PDF server returned HTTP $status.")
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }
    }

    private fun InputStream.copyToBounded(
        output: java.io.OutputStream,
        initialBytes: Long,
        totalBytes: Long?,
        isResuming: Boolean,
    ) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var copiedBytes = initialBytes
        var lastPublishedBytes = copiedBytes
        publishState(PdfRemoteDownloadState.Downloading(copiedBytes, totalBytes, isResuming))
        while (true) {
            val read = read(buffer)
            if (read < 0) {
                if (copiedBytes != lastPublishedBytes) {
                    publishState(PdfRemoteDownloadState.Downloading(copiedBytes, totalBytes, isResuming))
                }
                return
            }
            copiedBytes += read
            if (copiedBytes > config.maxDownloadBytes) {
                throw IOException("The remote PDF exceeds the configured download limit.")
            }
            output.write(buffer, 0, read)
            if (copiedBytes - lastPublishedBytes >= PROGRESS_UPDATE_BYTES) {
                publishState(PdfRemoteDownloadState.Downloading(copiedBytes, totalBytes, isResuming))
                lastPublishedBytes = copiedBytes
            }
        }
    }

    private fun requirePdfHeader(file: File) {
        val sample = ByteArray(PDF_HEADER_SCAN_BYTES)
        val read = file.inputStream().use { input -> input.read(sample) }
        val header = String(sample, 0, read.coerceAtLeast(0), Charsets.US_ASCII)
        if ("%PDF-" !in header) {
            throw IOException("The remote response does not contain a PDF header.")
        }
    }

    private fun replace(destination: File, temporary: File) {
        if (destination.exists() && !destination.delete()) {
            throw IOException("Unable to replace the cached remote PDF.")
        }
        if (!temporary.renameTo(destination)) {
            temporary.copyTo(destination, overwrite = true)
            temporary.delete()
        }
    }

    private fun trimToSize(excluding: File) {
        var cacheSize = directory.listFiles()
            ?.filter { it.extension == PDF_EXTENSION }
            ?.sumOf(File::length)
            ?: 0L
        if (cacheSize <= config.maxCacheSizeBytes) return

        directory.listFiles()
            ?.filter { it.extension == PDF_EXTENSION && it != excluding }
            ?.sortedBy { document -> readMetadata(document.nameWithoutExtension)?.accessedAtMillis ?: 0L }
            ?.forEach { document ->
                if (cacheSize <= config.maxCacheSizeBytes) return
                val length = document.length()
                if (document.delete()) {
                    metadataFile(document.nameWithoutExtension).delete()
                    cacheSize -= length
                }
            }
    }

    private fun documentFile(key: String): File = File(directory, "$key.$PDF_EXTENSION")

    private fun partialFile(key: String): File = File(directory, "$key.$PARTIAL_EXTENSION")

    private fun metadataFile(key: String): File = File(directory, "$key.$METADATA_EXTENSION")

    private fun partialMetadataFile(key: String): File = File(directory, "$key.$PARTIAL_METADATA_EXTENSION")

    private fun cacheFilesFor(key: String): List<File> {
        val metadata = metadataFile(key)
        val partialMetadata = partialMetadataFile(key)
        return listOf(
            documentFile(key),
            partialFile(key),
            metadata,
            partialMetadata,
            File(directory, "${metadata.name}.tmp"),
            File(directory, "${partialMetadata.name}.tmp"),
        )
    }

    private fun readMetadata(key: String): PdfCacheMetadata? {
        return try {
            val values = metadataFile(key)
                .takeIf(File::isFile)
                ?.readLines()
                ?.mapNotNull { line ->
                    line.substringBefore('=').takeIf { '=' in line }
                        ?.let { it to line.substringAfter('=') }
                }
                ?.toMap()
                ?: return null
            PdfCacheMetadata(
                downloadedAtMillis = values[DOWNLOADED_AT_KEY]?.toLongOrNull() ?: return null,
                accessedAtMillis = values[ACCESSED_AT_KEY]?.toLongOrNull() ?: return null,
                etag = values[ETAG_KEY].safeValidator(),
                lastModified = values[LAST_MODIFIED_KEY].safeValidator(),
            )
        } catch (_: IOException) {
            null
        }
    }

    private fun writeMetadata(key: String, metadata: PdfCacheMetadata) {
        val destination = metadataFile(key)
        val temporary = File(directory, "${destination.name}.tmp")
        try {
            temporary.writeText(
                "$DOWNLOADED_AT_KEY=${metadata.downloadedAtMillis}\n" +
                    "$ACCESSED_AT_KEY=${metadata.accessedAtMillis}\n" +
                    "$ETAG_KEY=${metadata.etag.orEmpty()}\n" +
                    "$LAST_MODIFIED_KEY=${metadata.lastModified.orEmpty()}\n",
            )
            if (destination.exists()) destination.delete()
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
        } catch (_: IOException) {
            temporary.delete()
        }
    }

    private fun readPartialMetadata(key: String): PdfPartialMetadata? {
        return try {
            val values = partialMetadataFile(key)
                .takeIf(File::isFile)
                ?.readLines()
                ?.mapNotNull { line ->
                    line.substringBefore('=').takeIf { '=' in line }
                        ?.let { it to line.substringAfter('=') }
                }
                ?.toMap()
                ?: return null
            PdfPartialMetadata(
                etag = values[ETAG_KEY].safeValidator() ?: return null,
                lastModified = values[LAST_MODIFIED_KEY].safeValidator(),
            )
        } catch (_: IOException) {
            null
        }
    }

    private fun writePartialMetadata(key: String, metadata: PdfPartialMetadata) {
        val destination = partialMetadataFile(key)
        val temporary = File(directory, "${destination.name}.tmp")
        try {
            temporary.writeText(
                "$ETAG_KEY=${metadata.etag.orEmpty()}\n" +
                    "$LAST_MODIFIED_KEY=${metadata.lastModified.orEmpty()}\n",
            )
            if (destination.exists()) destination.delete()
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
        } catch (_: IOException) {
            temporary.delete()
        }
    }

    private fun requireWithinDownloadLimit(totalBytes: Long) {
        if (totalBytes > config.maxDownloadBytes) {
            throw IOException("The remote PDF exceeds the configured download limit.")
        }
    }

    private fun PdfCacheMetadata.isFresh(now: Long, maxAgeMillis: Long): Boolean =
        now - downloadedAtMillis in 0..maxAgeMillis

    private companion object {
        const val PDF_EXTENSION = "pdf"
        const val PARTIAL_EXTENSION = "part"
        const val METADATA_EXTENSION = "meta"
        const val PARTIAL_METADATA_EXTENSION = "part.meta"
        const val DOWNLOADED_AT_KEY = "downloadedAtMillis"
        const val ACCESSED_AT_KEY = "accessedAtMillis"
        const val ETAG_KEY = "etag"
        const val LAST_MODIFIED_KEY = "lastModified"
        const val PDF_HEADER_SCAN_BYTES = 1_024
        const val HTTP_OK = 200
        const val HTTP_PARTIAL_CONTENT = 206
        const val HTTP_NOT_MODIFIED = 304
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val PROGRESS_UPDATE_BYTES: Long = 64L * 1024L
        val HTTP_REDIRECT_CODES: Set<Int> = setOf(301, 302, 303, 307, 308)
    }
}

internal data class PdfCacheMetadata(
    val downloadedAtMillis: Long,
    val accessedAtMillis: Long,
    val etag: String? = null,
    val lastModified: String? = null,
)

private data class PdfPartialMetadata(
    val etag: String?,
    val lastModified: String?,
)

private sealed interface PdfDownloadResult {
    data object NotModified : PdfDownloadResult
    data class Downloaded(val etag: String?, val lastModified: String?) : PdfDownloadResult
}

internal data class LegacyPdfContentRange(
    val start: Long,
    val totalBytes: Long?,
)

private fun PdfCacheMetadata.hasValidator(): Boolean = etag != null || lastModified != null

internal fun Map<String, String>.toTransportHeaders(
    conditionalMetadata: PdfCacheMetadata?,
    rangeStart: Long?,
    ifRangeEtag: String?,
): Map<String, String> = toMutableMap().apply {
    setTransportHeader("If-None-Match", conditionalMetadata?.etag)
    if (conditionalMetadata?.etag == null) {
        setTransportHeader("If-Modified-Since", conditionalMetadata?.lastModified)
    }
    setTransportHeader("Range", rangeStart?.let { "bytes=$it-" })
    setTransportHeader("If-Range", ifRangeEtag)
}

private fun MutableMap<String, String>.setTransportHeader(name: String, value: String?) {
    keys.removeAll { key -> key.equals(name, ignoreCase = true) }
    if (value != null) this[name] = value
}

private fun String?.safeValidator(): String? = this?.takeIf { value ->
    value.isNotBlank() && value.length <= 512 && '\n' !in value && '\r' !in value
}

internal fun String.toPdfContentRange(): LegacyPdfContentRange? {
    val match = CONTENT_RANGE_PATTERN.matchEntire(trim()) ?: return null
    val start = match.groupValues[1].toLongOrNull() ?: return null
    val end = match.groupValues[2].toLongOrNull() ?: return null
    if (end < start) return null
    return LegacyPdfContentRange(
        start = start,
        totalBytes = match.groupValues[3].takeUnless { it == "*" }?.toLongOrNull(),
    )
}

private val CONTENT_RANGE_PATTERN: Regex = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE)

private fun Throwable.asRemoteSourceException(): PdfException = when (this) {
    is PdfException -> this
    else -> PdfException.SourceUnavailable(this)
}
