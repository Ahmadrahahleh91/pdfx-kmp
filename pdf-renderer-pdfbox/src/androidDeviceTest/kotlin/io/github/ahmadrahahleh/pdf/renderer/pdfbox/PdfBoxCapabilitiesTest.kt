package io.github.ahmadrahahleh.pdf.renderer.pdfbox

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.ahmadrahahleh.pdf.core.*
import io.github.ahmadrahahleh.pdf.testing.PdfFixtures
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.*

@RunWith(AndroidJUnit4::class)
class PdfBoxCapabilitiesTest {
    @Test fun realDocumentCapabilities() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val doc = PdfBoxPdfRenderEngine(context).open(PdfFixtures.interactiveDocument())
        try {
            val caps = doc as PdfDocumentCapabilities
            assertTrue(caps.supportsTextSearch && caps.supportsTextSelection && caps.supportsLinks && caps.supportsOutline)
            val text = doc as PdfSelectableTextDocument
            assertEquals(4, text.searchText(0, "Section").size)
            val match = text.searchText(0, "Overview").single()
            val b = match.bounds.first()
            val selected = text.selectWord(0, PdfTextPoint((b.left+b.right)/2, (b.top+b.bottom)/2))
            assertNotNull(selected)
            assertEquals("Overview", selected.text)
            val links = (doc as PdfLinkDocument).links(0)
            assertEquals(1, links.filterIsInstance<PdfLink.Internal>().single().destination.page)
            assertEquals("https://example.com/", links.filterIsInstance<PdfLink.External>().single().uri)
            val outline = (doc as PdfOutlineDocument).outline()
            assertEquals(4, outline.size)
            assertEquals(2, outline[1].children.single().destination?.page)
        } finally { doc.close() }
    }
}
