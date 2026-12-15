package io.github.ahmadrahahleh.pdf.platform
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.compose.PdfViewerConfig
public actual fun isPlatformPdfViewerAvailable(): Boolean = false
@Composable internal actual fun NativePdfViewer(source: PdfDocumentSource, modifier: Modifier, config: PdfViewerConfig) { }
