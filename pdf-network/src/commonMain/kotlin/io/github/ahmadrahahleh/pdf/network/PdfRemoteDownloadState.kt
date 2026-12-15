package io.github.ahmadrahahleh.pdf.network

/**
 * Non-sensitive progress for a remote PDF materialization.
 *
 * The state intentionally contains no URL or request headers because those can contain credentials.
 * A renderer can start only after [Ready], since the bundled Android and PdfBox renderers require a
 * complete seekable file.
 */
public sealed interface PdfRemoteDownloadState {
    /** No remote PDF is currently being materialized. */
    public data object Idle : PdfRemoteDownloadState

    /** A stale cached file is being conditionally checked with its ETag or Last-Modified value. */
    public data object Revalidating : PdfRemoteDownloadState

    /** Bytes have arrived and can be surfaced by the host as progressive download feedback. */
    public data class Downloading(
        public val downloadedBytes: Long,
        public val totalBytes: Long?,
        public val isResuming: Boolean,
        public val bytesPerSecond: Long = 0,
    ) : PdfRemoteDownloadState {
        init {
            require(downloadedBytes >= 0L) { "downloadedBytes must not be negative." }
            require(totalBytes == null || totalBytes >= downloadedBytes) {
                "totalBytes must be null or at least downloadedBytes."
            }
        }
    }

    /** The complete local PDF is ready for a renderer to open. */
    public data class Ready(
        public val byteCount: Long,
        public val usedCachedFile: Boolean,
    ) : PdfRemoteDownloadState {
        init {
            require(byteCount > 0L) { "byteCount must be greater than zero." }
        }
    }

    /** Materialization failed and no eligible stale cache file was available. */
    public data class Error(public val throwable: Throwable) : PdfRemoteDownloadState
}
