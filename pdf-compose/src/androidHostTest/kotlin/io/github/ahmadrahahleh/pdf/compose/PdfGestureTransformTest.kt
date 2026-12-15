package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfGestureTransformTest {

    @Test
    fun pinch_keeps_the_document_point_below_the_centroid() {
        val centroid = Offset(240f, 420f)
        val transform = updatePdfPinchTransform(
            previousScale = 1f,
            previousTranslation = Offset.Zero,
            previousCentroid = centroid,
            currentCentroid = centroid,
            nextScale = 2.5f,
        )

        assertOffsetEquals(centroid, centroid * transform.scale + transform.translation)
    }

    @Test
    fun pinch_centroid_movement_moves_the_same_document_point_with_the_fingers() {
        val oldCentroid = Offset(180f, 360f)
        val newCentroid = Offset(205f, 325f)
        val transform = updatePdfPinchTransform(
            previousScale = 1f,
            previousTranslation = Offset.Zero,
            previousCentroid = oldCentroid,
            currentCentroid = newCentroid,
            nextScale = 2f,
        )

        assertOffsetEquals(newCentroid, oldCentroid * transform.scale + transform.translation)
    }

    @Test
    fun committed_scroll_position_matches_the_temporary_transform() {
        val oldScroll = 320f
        val visiblePoint = 410f
        val documentPoint = oldScroll + visiblePoint
        val scaleChange = 2.4f
        val translation = -210f

        val newScroll = continuousZoomScrollOffset(
            oldScrollOffset = oldScroll,
            scaleChange = scaleChange,
            translation = translation,
        )
        val temporaryScreenPosition = visiblePoint * scaleChange + translation
        val committedScreenPosition = documentPoint * scaleChange - newScroll

        assertEquals(temporaryScreenPosition, committedScreenPosition, 0.001f)
    }

    private fun assertOffsetEquals(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.001f)
        assertEquals(expected.y, actual.y, 0.001f)
    }
}
