package io.github.ahmadrahahleh.pdf.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfNetworkConfigTest {
    @Test
    fun `configured cache parent keeps downloads in the module owned child directory`() {
        val directory = PdfNetworkConfig(
            cacheDirectoryName = "remote-pdfs",
            cacheParentDirectory = File("/app/files"),
        ).resolveCacheDirectory(defaultParent = File("/app/cache"))

        assertEquals(File("/app/files/remote-pdfs"), directory)
    }

    @Test
    fun `default cache parent remains the application cache directory`() {
        val directory = PdfNetworkConfig().resolveCacheDirectory(defaultParent = File("/app/cache"))

        assertEquals(File("/app/cache/pdf-viewer-network"), directory)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `relative custom cache parent is rejected`() {
        PdfNetworkConfig(cacheParentDirectory = File("relative-directory"))
    }
}
