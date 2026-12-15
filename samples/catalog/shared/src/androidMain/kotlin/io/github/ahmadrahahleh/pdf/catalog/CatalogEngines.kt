package io.github.ahmadrahahleh.pdf.catalog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import io.github.ahmadrahahleh.pdf.network.*
import okio.Path.Companion.toPath
import androidx.compose.ui.platform.LocalContext
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.network.PdfRemoteRenderEngine
import io.github.ahmadrahahleh.pdf.renderer.AndroidPdfRenderEngine
import io.github.ahmadrahahleh.pdf.renderer.pdfbox.PdfBoxPdfRenderEngine

internal actual val platformHasPdfBox: Boolean = true
@Composable internal actual fun rememberCatalogEngine(advanced: Boolean): PdfRenderEngine {
    val context = LocalContext.current.applicationContext
    return remember(context, advanced) {
        if (advanced) PdfBoxPdfRenderEngine(context) else AndroidPdfRenderEngine(context)
    }
}
@Composable internal actual fun rememberCatalogRemoteEngine(delegate: PdfRenderEngine): PdfRemoteRenderEngine {
    val manager = rememberCatalogDownloads()
    return remember(manager,delegate) { KtorPdfRenderEngine(delegate,manager) }
}
private var catalogDownloads: PdfDownloadManager? = null
@Composable internal actual fun rememberCatalogDownloads(): PdfDownloadManager {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        catalogDownloads ?: PdfDownloadManager(createPdfHttpClient(), (context.cacheDir.absolutePath + "/pdfx-shared").toPath()).also { catalogDownloads = it }
    }
}

@Composable internal actual fun rememberCatalogRasterCache(revision: String): io.github.ahmadrahahleh.pdf.compose.PdfRasterDiskCache {
    val root = LocalContext.current.applicationContext.cacheDir.absolutePath
    return remember(root, revision) { io.github.ahmadrahahleh.pdf.compose.PdfRasterDiskCache((root+"/pdfx-raster-"+revision).toPath(), revision) }
}
