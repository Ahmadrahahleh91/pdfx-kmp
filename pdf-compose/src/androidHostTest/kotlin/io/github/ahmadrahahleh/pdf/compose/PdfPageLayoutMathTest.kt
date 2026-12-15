package io.github.ahmadrahahleh.pdf.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageLayoutMathTest {
    private fun layout(
        direction: PdfScrollDirection,
        mode: PdfPageMode,
        zoom: Float = 1f,
        fit: PdfPageFit = PdfPageFit.Width,
        aspect: Float = 0.707f,
        height: Int = 993,
    ) = pdfPageLayoutSize(832, height, aspect, zoom, direction, mode, fit, 1f)

    @Test fun horizontalAndPagedModesFitTheWholePageAtBaseZoom() {
        for (direction in PdfScrollDirection.entries) {
            for (mode in PdfPageMode.entries) {
                if (direction == PdfScrollDirection.Vertical && mode == PdfPageMode.Continuous) continue
                val size = layout(direction, mode)
                assertTrue(size.widthPx <= 832)
                assertEquals(993, size.heightPx)
            }
        }
    }

    @Test fun verticalContinuousStillUsesFullWidth() {
        val size = layout(PdfScrollDirection.Vertical, PdfPageMode.Continuous)
        assertEquals(832, size.widthPx)
        assertTrue(size.heightPx > 993)
    }

    @Test fun zoomCanStillExceedViewport() {
        val size = layout(PdfScrollDirection.Horizontal, PdfPageMode.PageSnap, zoom = 2f)
        assertEquals(1986, size.heightPx)
        assertTrue(size.widthPx > 832)
    }

    @Test fun toolbarResizeRecalculatesFit() {
        val size = layout(PdfScrollDirection.Horizontal, PdfPageMode.PageSnap, height = 600)
        assertEquals(600, size.heightPx)
        assertTrue(size.widthPx < 832)
    }

    @Test fun landscapeHeightFitDoesNotClipSidesInPager() {
        val size = layout(PdfScrollDirection.Horizontal, PdfPageMode.SinglePage, fit = PdfPageFit.Height, aspect = 2f)
        assertEquals(PdfPageLayoutSize(832, 416), size)
    }

    @Test fun explicitCustomScaleIsUnchanged() {
        val size = pdfPageLayoutSize(832, 993, 0.707f, 1f, PdfScrollDirection.Horizontal, PdfPageMode.PageSnap, PdfPageFit.Custom, 1.5f)
        assertEquals(1248, size.widthPx)
    }
}
