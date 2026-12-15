package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * Styling used by the library's optional navigation and status composables.
 *
 * Page rendering is configured separately through [PdfViewerConfig]. Applications may skip all
 * optional composables and build their own controls from [PdfViewerState].
 */
@Immutable
public data class PdfViewerUiStyle(
    public val statusTextStyle: TextStyle = TextStyle.Default,
    public val pageIndicatorTextStyle: TextStyle = TextStyle.Default,
    public val pageNavigatorTextStyle: TextStyle = TextStyle.Default,
    public val outlineTextStyle: TextStyle = TextStyle.Default,
    public val searchTextStyle: TextStyle = TextStyle.Default,
    public val searchStatusTextStyle: TextStyle = TextStyle.Default,
    public val searchBorderColor: Color = Color(0x66000000),
    public val searchActionColor: Color = Color(0xFF1565C0),
    public val fastScrollTrackColor: Color = Color(0x33000000),
    public val fastScrollThumbColor: Color = Color(0x99000000),
)

private val LocalPdfViewerUiStyle = staticCompositionLocalOf { PdfViewerUiStyle() }

/** Supplies a consistent style to the library's built-in status and navigation composables. */
@Composable
public fun PdfViewerTheme(
    style: PdfViewerUiStyle = PdfViewerUiStyle(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPdfViewerUiStyle provides style, content = content)
}

internal val currentPdfViewerUiStyle: PdfViewerUiStyle
    @Composable get() = LocalPdfViewerUiStyle.current
