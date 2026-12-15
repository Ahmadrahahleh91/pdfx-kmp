package io.github.ahmadrahahleh.pdf.network

import java.io.File

/** Immutable limits and transport policy for the optional remote PDF backend. */
public data class PdfNetworkConfig(
    public val cacheDirectoryName: String = "pdf-viewer-network",
    public val maxCacheSizeBytes: Long = 128L * BYTES_PER_MEBIBYTE,
    public val maxCacheAgeMillis: Long = 24L * 60L * 60L * 1_000L,
    public val maxDownloadBytes: Long = 50L * BYTES_PER_MEBIBYTE,
    public val connectTimeoutMillis: Int = 15_000,
    public val readTimeoutMillis: Int = 30_000,
    public val maxRedirects: Int = 5,
    public val allowCleartextHttp: Boolean = false,
    public val allowCrossOriginRedirects: Boolean = false,
    public val allowStaleCacheOnNetworkFailure: Boolean = true,
    /** Sends conditional requests for stale entries when the server supplied an ETag or date. */
    public val revalidateStaleCacheEntries: Boolean = true,
    /** Requests byte ranges so an interrupted materialization can safely continue when possible. */
    public val enableHttpRangeRequests: Boolean = true,
    /** Keeps a bounded partial file and resumes it only when the server's ETag still matches. */
    public val enableDownloadResumption: Boolean = true,
    /**
     * Optional app-owned parent directory for downloaded remote PDFs.
     *
     * The network module creates and owns [cacheDirectoryName] inside this parent. Keep this null
     * to use the application's normal cache directory, or use `context.filesDir` when downloads
     * should survive normal cache eviction.
     */
    public val cacheParentDirectory: File? = null,
) {
    init {
        require(cacheDirectoryName.isNotBlank() && '/' !in cacheDirectoryName) {
            "cacheDirectoryName must be a simple non-blank directory name."
        }
        require(maxCacheSizeBytes >= BYTES_PER_MEBIBYTE) {
            "maxCacheSizeBytes must be at least 1 MiB."
        }
        require(maxCacheAgeMillis >= 0L) { "maxCacheAgeMillis must not be negative." }
        require(maxDownloadBytes in 1L..maxCacheSizeBytes) {
            "maxDownloadBytes must be positive and no greater than maxCacheSizeBytes."
        }
        require(connectTimeoutMillis in 1_000..120_000) {
            "connectTimeoutMillis must be between 1,000 and 120,000."
        }
        require(readTimeoutMillis in 1_000..120_000) {
            "readTimeoutMillis must be between 1,000 and 120,000."
        }
        require(maxRedirects in 0..10) { "maxRedirects must be between 0 and 10." }
        require(cacheParentDirectory == null || cacheParentDirectory.isAbsolute) {
            "cacheParentDirectory must be an absolute app-owned directory."
        }
    }

    private companion object {
        const val BYTES_PER_MEBIBYTE: Long = 1024L * 1024L
    }
}

internal fun PdfNetworkConfig.resolveCacheDirectory(defaultParent: File): File =
    File(cacheParentDirectory ?: defaultParent, cacheDirectoryName)
