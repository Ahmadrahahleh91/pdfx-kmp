package io.github.ahmadrahahleh.pdf.platform

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ahmadrahahleh.pdf.core.*
import io.github.ahmadrahahleh.pdf.compose.*
import io.github.ahmadrahahleh.pdf.material3.PdfReader
import io.github.ahmadrahahleh.pdf.network.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation

public enum class PdfViewerMode { Compose, Platform }
public expect fun isPlatformPdfViewerAvailable(): Boolean

/** Platform viewers own their gestures and selection; their state is not the Compose zoom state. */
@Composable public fun PdfAdaptiveReader(
    document: PdfDocumentSource,
    modifier: Modifier = Modifier,
    viewerMode: PdfViewerMode = PdfViewerMode.Compose,
    state: PdfViewerState = rememberSaveablePdfViewerState(),
    config: PdfViewerConfig = PdfViewerConfig(),
    renderEngine: PdfRenderEngine? = null,
    downloads: PdfDownloadManager? = null,
    showThumbnails: Boolean = false,
    onLinkClick: (PdfLink) -> Unit = {},
) {
    val useNative = viewerMode == PdfViewerMode.Platform && isPlatformPdfViewerAvailable()
    if (!useNative) {
        val localEngine = renderEngine ?: rememberPdfRenderEngine()
        val engine = remember(localEngine,downloads) { if (downloads != null) KtorPdfRenderEngine(localEngine,downloads) else localEngine }
        Column(modifier) {
            if (viewerMode == PdfViewerMode.Platform) Text("Native viewer unavailable; using Compose.", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
            PdfReader(document, Modifier.weight(1f).fillMaxWidth(), state, config, engine, showThumbnails, onLinkClick)
        }
    } else {
        var local by remember(document, downloads) { mutableStateOf(document.takeUnless { it is PdfDocumentSource.Url }) }
        var failed by remember(document, downloads) { mutableStateOf(false) }
        var retry by remember(document) { mutableIntStateOf(0) }
        if (document is PdfDocumentSource.Url) LaunchedEffect(document,downloads,retry) {
            local = null; failed = false
            val lease = try { checkNotNull(downloads).acquire(document) } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true; return@LaunchedEffect }
            try { local = PdfDocumentSource.Path(lease.path); awaitCancellation() } finally { lease.close() }
        }
        val ready = local
        if (ready != null) key(ready) { NativePdfViewer(ready, modifier, config) }
        else Box(modifier, contentAlignment = Alignment.Center) {
            if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Unable to load PDF"); Button({ retry++ }) { Text("Retry") } }
            else CircularProgressIndicator()
        }
    }
}
@Composable internal expect fun NativePdfViewer(source: PdfDocumentSource, modifier: Modifier, config: PdfViewerConfig)
