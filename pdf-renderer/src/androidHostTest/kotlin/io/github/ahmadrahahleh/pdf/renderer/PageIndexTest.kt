package io.github.ahmadrahahleh.pdf.renderer

import org.junit.Test

class PageIndexTest {

    @Test
    fun accepts_page_inside_document_range() {
        checkPageIndex(page = 2, pageCount = 3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejects_page_outside_document_range() {
        checkPageIndex(page = 3, pageCount = 3)
    }
}
