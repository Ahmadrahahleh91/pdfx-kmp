package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfReadingDirectionTest {

    @Test
    fun auto_direction_follows_the_host_layout_direction() {
        assertFalse(PdfReadingDirection.Auto.isRightToLeft(LayoutDirection.Ltr))
        assertTrue(PdfReadingDirection.Auto.isRightToLeft(LayoutDirection.Rtl))
    }

    @Test
    fun explicit_direction_overrides_the_host_layout_direction() {
        assertTrue(PdfReadingDirection.RightToLeft.isRightToLeft(LayoutDirection.Ltr))
        assertFalse(PdfReadingDirection.LeftToRight.isRightToLeft(LayoutDirection.Rtl))
    }
}
