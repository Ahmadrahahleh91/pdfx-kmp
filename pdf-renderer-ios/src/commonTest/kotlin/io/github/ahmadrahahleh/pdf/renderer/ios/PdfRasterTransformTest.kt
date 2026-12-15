package io.github.ahmadrahahleh.pdf.renderer.ios

import io.github.ahmadrahahleh.pdf.core.PdfPageRegion
import kotlin.test.Test
import kotlin.test.assertEquals

class PdfRasterTransformTest {
    @Test fun scalesPageBeyondNativeSizeWithoutCentering() {
        val result = pdfRasterTransform(595.0, 842.0, 595.0, 842.0, 1320.0, 1868.0, null)
        assertEquals(1320.0, result.scaleX * 595, 1e-8)
        assertEquals(1868.0, result.scaleY * 842, 1e-8)
        assertEquals(0.0, result.translateX, 1e-8)
        assertEquals(0.0, result.translateY, 1e-8)
    }

    @Test fun tileMapsExactlyToTheSamePageCoordinatesAsFullRaster() {
        val tile = PdfPageRegion(100f, 200f, 300f, 400f)
        val result = pdfRasterTransform(595.0, 842.0, 595.0, 842.0, 512.0, 512.0, tile)
        assertEquals(0.0, 100 * result.scaleX + result.translateX, 1e-8)
        assertEquals(512.0, 300 * result.scaleX + result.translateX, 1e-8)
        assertEquals(0.0, (842 - 400) * result.scaleY + result.translateY, 1e-8)
        assertEquals(512.0, (842 - 200) * result.scaleY + result.translateY, 1e-8)
    }

    @Test fun fractionalCropSizeDoesNotIntroduceTileDrift() {
        val result = pdfRasterTransform(595.0, 842.0, 594.8, 841.7, 1190.0, 1684.0, null)
        assertEquals(1190.0, result.scaleX * 594.8, 1e-8)
        assertEquals(1684.0, result.scaleY * 841.7, 1e-8)
    }
}
