package io.github.ahmadrahahleh.pdf.network

import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PdfRemoteUrlPolicyTest {
    @Test
    fun `initial URL rejects cleartext HTTP by default`() {
        val source = PdfDocumentSource.Url("http://example.com/document.pdf")

        val error = runCatching {
            PdfRemoteUrlPolicy.initialUrl(source, PdfNetworkConfig())
        }.exceptionOrNull()

        checkNotNull(error)
        assertEquals("Cleartext HTTP is disabled by PdfNetworkConfig.", error.message)
    }

    @Test
    fun `cross-origin redirect is rejected by default`() {
        val error = runCatching {
            PdfRemoteUrlPolicy.redirect(
                current = URL("https://example.com/document.pdf"),
                location = "https://cdn.example.com/document.pdf",
                headers = mapOf("Authorization" to "Bearer token"),
                config = PdfNetworkConfig(),
            )
        }.exceptionOrNull()

        checkNotNull(error)
        assertEquals("Cross-origin redirects are disabled by PdfNetworkConfig.", error.message)
    }

    @Test
    fun `allowed cross-origin redirect removes credential headers`() {
        val redirect = PdfRemoteUrlPolicy.redirect(
            current = URL("https://example.com/document.pdf"),
            location = "https://cdn.example.com/document.pdf",
            headers = mapOf(
                "Authorization" to "Bearer token",
                "Cookie" to "session=secret",
                "Proxy-Authorization" to "proxy-secret",
                "Accept" to "application/pdf",
            ),
            config = PdfNetworkConfig(allowCrossOriginRedirects = true),
        )

        assertEquals("https://cdn.example.com/document.pdf", redirect.url.toString())
        assertFalse(redirect.headers.containsKey("Authorization"))
        assertFalse(redirect.headers.containsKey("Cookie"))
        assertFalse(redirect.headers.containsKey("Proxy-Authorization"))
        assertEquals("application/pdf", redirect.headers["Accept"])
    }

    @Test
    fun `cache key is independent of header insertion order but includes values`() {
        val first = PdfDocumentSource.Url(
            url = "https://example.com/document.pdf",
            headers = linkedMapOf("Accept" to "application/pdf", "X-Account" to "a"),
        )
        val reordered = PdfDocumentSource.Url(
            url = "https://example.com/document.pdf",
            headers = linkedMapOf("X-Account" to "a", "Accept" to "application/pdf"),
        )
        val differentAccount = PdfDocumentSource.Url(
            url = "https://example.com/document.pdf",
            headers = linkedMapOf("Accept" to "application/pdf", "X-Account" to "b"),
        )

        assertEquals(
            PdfRemoteUrlPolicy.cacheKey(first),
            PdfRemoteUrlPolicy.cacheKey(reordered),
        )
        assertNotEquals(
            PdfRemoteUrlPolicy.cacheKey(first),
            PdfRemoteUrlPolicy.cacheKey(differentAccount),
        )
    }

    @Test
    fun `range transport headers override caller values and preserve ETag revalidation`() {
        val headers = mapOf(
            "Range" to "bytes=10-20",
            "If-Range" to "old-etag",
            "Accept" to "application/pdf",
        ).toTransportHeaders(
            conditionalMetadata = PdfCacheMetadata(
                downloadedAtMillis = 1L,
                accessedAtMillis = 1L,
                etag = "current-etag",
            ),
            rangeStart = 128L,
            ifRangeEtag = "current-etag",
        )

        assertEquals("bytes=128-", headers["Range"])
        assertEquals("current-etag", headers["If-Range"])
        assertEquals("current-etag", headers["If-None-Match"])
        assertEquals("application/pdf", headers["Accept"])
    }

    @Test
    fun `content range parser retains the total file length`() {
        val range = "bytes 1024-2047/8192".toPdfContentRange()

        checkNotNull(range)
        assertEquals(1024L, range.start)
        assertEquals(8192L, range.totalBytes)
    }
}
