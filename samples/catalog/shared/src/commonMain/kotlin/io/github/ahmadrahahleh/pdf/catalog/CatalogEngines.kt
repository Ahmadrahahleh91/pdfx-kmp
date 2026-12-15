package io.github.ahmadrahahleh.pdf.catalog

import androidx.compose.runtime.Composable
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.network.PdfRemoteRenderEngine

@Composable internal expect fun rememberCatalogEngine(advanced: Boolean): PdfRenderEngine
@Composable internal expect fun rememberCatalogRemoteEngine(delegate: PdfRenderEngine): PdfRemoteRenderEngine
internal expect val platformHasPdfBox: Boolean

@Composable internal expect fun rememberCatalogDownloads(): io.github.ahmadrahahleh.pdf.network.PdfDownloadManager

@Composable internal expect fun rememberCatalogRasterCache(revision: String): io.github.ahmadrahahleh.pdf.compose.PdfRasterDiskCache
