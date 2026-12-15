package io.github.ahmadrahahleh.pdf.renderer.ios

import io.github.ahmadrahahleh.pdf.core.*
import io.github.ahmadrahahleh.pdf.testing.PdfFixtures
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PdfKitCapabilitiesTest {
    @Test fun realDocumentCapabilities() = runTest {
        val doc = IosPdfRenderEngine().open(PdfFixtures.interactiveDocument())
        try {
            val caps = doc as PdfDocumentCapabilities
            assertTrue(caps.supportsTextSearch && caps.supportsTextSelection && caps.supportsLinks && caps.supportsOutline)
            assertEquals(5, doc.pageCount)
            val text = doc as PdfSelectableTextDocument
            assertTrue(text.textContents(0).any { "Overview" in it.text })
            val matches = text.searchText(0, "Section")
            assertEquals(4, matches.size)
            val bounds = matches.first().bounds.first()
            val selection = text.selectWord(0, PdfTextPoint((bounds.left + bounds.right) / 2, (bounds.top + bounds.bottom) / 2))
            assertNotNull(selection)
            assertEquals("Section", selection.text)
            val links = (doc as PdfLinkDocument).links(0)
            assertEquals(1, links.filterIsInstance<PdfLink.Internal>().single().destination.page)
            assertEquals("https://example.com/", links.filterIsInstance<PdfLink.External>().single().uri)
            val outline = (doc as PdfOutlineDocument).outline()
            assertEquals(4, outline.size)
            assertEquals(2, outline[1].children.single().destination?.page)
            val bitmap = doc.renderPage(0, PdfRenderRequest(595, 842))
            assertEquals(595, bitmap.widthPx)
        } finally { doc.close() }
    }
}
