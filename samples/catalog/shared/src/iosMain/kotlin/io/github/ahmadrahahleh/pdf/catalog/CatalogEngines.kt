package io.github.ahmadrahahleh.pdf.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import io.github.ahmadrahahleh.pdf.network.*
import okio.Path.Companion.toPath
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.network.PdfRemoteRenderEngine
import io.github.ahmadrahahleh.pdf.renderer.ios.IosPdfRenderEngine

internal actual val platformHasPdfBox: Boolean = false
@Composable internal actual fun rememberCatalogEngine(advanced: Boolean): PdfRenderEngine = remember { IosPdfRenderEngine() }
@Composable internal actual fun rememberCatalogRemoteEngine(delegate: PdfRenderEngine): PdfRemoteRenderEngine {
    val manager = rememberCatalogDownloads()
    return remember(manager,delegate) { KtorPdfRenderEngine(delegate,manager) }
}
private val catalogDownloads by lazy {
    val directory = platform.Foundation.NSSearchPathForDirectoriesInDomains(platform.Foundation.NSCachesDirectory, platform.Foundation.NSUserDomainMask, true).first() as String
    PdfDownloadManager(createPdfHttpClient(), (directory + "/pdfx-shared").toPath())
}
@Composable internal actual fun rememberCatalogDownloads(): PdfDownloadManager = catalogDownloads

@Composable internal actual fun rememberCatalogRasterCache(revision: String): io.github.ahmadrahahleh.pdf.compose.PdfRasterDiskCache {
    val root = remember { platform.Foundation.NSSearchPathForDirectoriesInDomains(platform.Foundation.NSCachesDirectory, platform.Foundation.NSUserDomainMask, true).first() as String }
    return remember(root, revision) { io.github.ahmadrahahleh.pdf.compose.PdfRasterDiskCache((root+"/pdfx-raster-"+revision).toPath(), revision) }
}
