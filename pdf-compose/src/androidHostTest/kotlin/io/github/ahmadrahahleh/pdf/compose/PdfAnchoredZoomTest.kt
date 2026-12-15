package io.github.ahmadrahahleh.pdf.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfAnchoredZoomTest {
    @Test fun secondVisiblePageUsesSignedOffset() {
        val oldOffset = -640f
        val oldFocus = 700f
        val newFocus = 720f
        val scale = 2f
        val newOffset = anchoredPdfScrollOffset(oldOffset, oldFocus, newFocus, scale)
        assertEquals(-600f, newOffset, 0.001f)
        assertEquals(newFocus, (oldOffset + oldFocus) * scale - newOffset, 0.001f)
    }

    @Test fun pageUnderFingersIsChosenRatherThanFirstVisiblePage() {
        val focus = 710f
        assertEquals(0f, distanceToPdfInterval(focus, 650f, 900f), 0.001f)
        assertEquals(68f, distanceToPdfInterval(focus, -258f, 900f), 0.001f)
    }

    @Test fun crossAxisKeepsPointUnderMovingCentroid() {
        val oldPan = -40f
        val oldFocus = 280f
        val newFocus = 300f
        val center = 200f
        val scale = 2f
        val pan = anchoredPdfPan(oldPan, oldFocus, newFocus, center, scale)
        assertEquals(newFocus, (oldFocus - center - oldPan) * scale + center + pan, 0.001f)
    }

    @Test fun zoomInThenOutRestoresSignedScrollAndPan() {
        val offset = -240f
        val focus = 310f
        val pan = 14f
        val center = 200f
        val zoomedOffset = anchoredPdfScrollOffset(offset, focus, focus, 2.5f)
        val zoomedPan = anchoredPdfPan(pan, focus, focus, center, 2.5f)
        assertEquals(offset, anchoredPdfScrollOffset(zoomedOffset, focus, focus, 0.4f), 0.001f)
        assertEquals(pan, anchoredPdfPan(zoomedPan, focus, focus, center, 0.4f), 0.001f)
    }
}
