package io.github.ahmadrahahleh.pdf.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfDocumentSourceTest {

    @Test
    fun bytes_are_defensively_copied_and_value_compared() {
        val input = byteArrayOf(1, 2, 3)
        val source = PdfDocumentSource.Bytes(input)
        input[0] = 9

        assertArrayEquals(byteArrayOf(1, 2, 3), source.bytes)
        assertEquals(source, PdfDocumentSource.Bytes(byteArrayOf(1, 2, 3)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun render_request_rejects_zero_width() {
        PdfRenderRequest(widthPx = 0, heightPx = 100)
    }

    @Test
    fun remote_source_copies_headers_and_compares_by_value() {
        val headers = mutableMapOf("Authorization" to "Bearer token")
        val source = PdfDocumentSource.Url("https://example.com/document.pdf", headers)
        headers["Authorization"] = "changed"

        assertEquals(mapOf("Authorization" to "Bearer token"), source.headers)
        assertEquals(
            source,
            PdfDocumentSource.Url(
                "https://example.com/document.pdf",
                mapOf("Authorization" to "Bearer token"),
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun remote_source_rejects_header_injection() {
        PdfDocumentSource.Url(
            url = "https://example.com/document.pdf",
            headers = mapOf("Authorization" to "Bearer token\r\nInjected: value"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun tile_region_rejects_an_empty_rectangle() {
        PdfPageRegion(
            leftPoints = 10f,
            topPoints = 10f,
            rightPoints = 10f,
            bottomPoints = 20f,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun destination_rejects_a_negative_page() {
        PdfDestination(page = -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun external_link_rejects_a_blank_uri() {
        PdfLink.External(page = 0, bounds = emptyList(), uri = " ")
    }
}
