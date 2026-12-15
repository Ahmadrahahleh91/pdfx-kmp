package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Immutable

/**
 * Optional viewer features currently available after applying [PdfViewerConfig] to the opened
 * renderer and Android version.
 *
 * A `false` value is an intentional no-op condition, not an error. Use these flags to hide
 * controls that would otherwise have no effect on the current device.
 */
@Immutable
public data class PdfViewerCapabilities(
    public val supportsTextSearch: Boolean = false,
    public val supportsTextSelection: Boolean = false,
    public val supportsLinkInteraction: Boolean = false,
    public val supportsOutline: Boolean = false,
)
