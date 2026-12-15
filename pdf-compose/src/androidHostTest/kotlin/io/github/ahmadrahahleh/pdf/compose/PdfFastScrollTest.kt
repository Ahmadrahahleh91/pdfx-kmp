package io.github.ahmadrahahleh.pdf.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfFastScrollTest {
    @Test
    fun `thumb offset maps across the full page range`() {
        assertEquals(0, fastScrollPageForThumbOffset(thumbOffsetPx = 0f, maxThumbOffsetPx = 900f, pageCount = 100))
        assertEquals(50, fastScrollPageForThumbOffset(thumbOffsetPx = 450f, maxThumbOffsetPx = 900f, pageCount = 100))
        assertEquals(99, fastScrollPageForThumbOffset(thumbOffsetPx = 900f, maxThumbOffsetPx = 900f, pageCount = 100))
    }

    @Test
    fun `thumb offset is clamped to valid pages`() {
        assertEquals(0, fastScrollPageForThumbOffset(thumbOffsetPx = -24f, maxThumbOffsetPx = 900f, pageCount = 100))
        assertEquals(99, fastScrollPageForThumbOffset(thumbOffsetPx = 2_000f, maxThumbOffsetPx = 900f, pageCount = 100))
    }
}
