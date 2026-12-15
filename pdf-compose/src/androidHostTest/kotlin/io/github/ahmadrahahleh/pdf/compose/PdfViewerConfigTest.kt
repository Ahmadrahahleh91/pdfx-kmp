package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfViewerConfigTest {

    @Test
    fun default_configuration_uses_a_bounded_memory_cache() {
        assertEquals(64, PdfViewerConfig().maxCacheSizeMb)
        assertEquals(8, PdfViewerConfig().maxThumbnailCacheSizeMb)
        assertEquals(true, PdfViewerConfig().enableTextSearch)
        assertEquals(true, PdfViewerConfig().enableTextSelection)
        assertEquals(true, PdfViewerConfig().enableLinkInteraction)
        assertEquals(true, PdfViewerConfig().enableOutline)
        assertEquals(PdfReadingDirection.Auto, PdfViewerConfig().readingDirection)
        assertEquals(Color(0xFF_2B2B2B), PdfViewerConfig().viewportBackgroundColor)
    }

    @Test(expected = IllegalArgumentException::class)
    fun configuration_rejects_an_inverted_zoom_range() {
        PdfViewerConfig(minZoom = 3f, maxZoom = 2f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun configuration_rejects_tiles_that_exceed_the_bitmap_budget() {
        PdfViewerConfig(
            maxCacheSizeMb = 1,
            tileSizePx = 512,
            maxVisibleTiles = 2,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun configuration_rejects_an_excessively_large_tile_preview_scale() {
        PdfViewerConfig(tilePreviewRenderScale = 0.9f)
    }
}
