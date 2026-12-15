package io.github.ahmadrahahleh.pdf.catalog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalUriHandler
import io.github.ahmadrahahleh.pdf.network.PdfRemoteDownloadState
import io.github.ahmadrahahleh.pdf.platform.*
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import io.github.ahmadrahahleh.pdf.compose.*
import io.github.ahmadrahahleh.pdf.core.*
import io.github.ahmadrahahleh.pdf.material3.PdfReader
import io.github.ahmadrahahleh.pdf.testing.PdfFixtures
import io.github.ahmadrahahleh.pdf.testing.ProtectedFixture
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.modules.subclass

@Serializable private data object Home : NavKey
@Serializable private data class Reader(val example: String) : NavKey
private val navConfig = SavedStateConfiguration { serializersModule = SerializersModule { polymorphic(NavKey::class) { subclass(Home::class, Home.serializer()); subclass(Reader::class, Reader.serializer()) } } }
private val light = lightColorScheme(primary = Color(0xFF285A90), onPrimary = Color.White, primaryContainer = Color(0xFFD9E7FC), onPrimaryContainer = Color(0xFF142F52), surface = Color(0xFFF8FAFE), surfaceContainerLow = Color(0xFFEFF3FA))
private val dark = darkColorScheme(primary = Color(0xFFAACBFA), onPrimary = Color(0xFF123459), primaryContainer = Color(0xFF203D61), onPrimaryContainer = Color(0xFFDFEAFC), surface = Color(0xFF101823), surfaceContainerLow = Color(0xFF192330))
internal data class SelectedPdf(val source: PdfDocumentSource, val title: String)
@Composable internal expect fun rememberPdfPicker(onSelected: (SelectedPdf) -> Unit, onError: (String) -> Unit): () -> Unit

@Composable public fun PdfXCatalogApp() {
    val stack = rememberNavBackStack(navConfig, Home)
    var imported by remember { mutableStateOf<SelectedPdf?>(null) }
    var pickerError by remember { mutableStateOf<String?>(null) }
    val openPicker = rememberPdfPicker({ selected -> imported = selected; pickerError = null; stack.add(Reader("imported")) }, { pickerError = it })
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                NavDisplay(backStack = stack, onBack = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }, entryProvider = entryProvider {
                    entry<Home> { HomeScreen({ stack.add(Reader(it)) }, openPicker, pickerError) }
                    entry<Reader> { route ->
                        val back: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
                        if (route.example == "imported" && imported == null) {
                            Column(Modifier.padding(20.dp)) { Text("The selected document is no longer available. Import it again."); Button(onClick = back) { Text("Back") } }
                        } else ReaderScreen(route.example, imported, back)
                    }
                })
            }
        }
    }
}

@Composable private fun HomeScreen(open: (String) -> Unit, pick: () -> Unit, error: String?) {
    var search by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) { DocumentIcon(Modifier.padding(12.dp).size(28.dp)) }
            Column { Text("PdfX", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold); Text("Developer catalog", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("KOTLIN MULTIPLATFORM", style = MaterialTheme.typography.labelMedium)
                Text("Read without limits.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text("Compare Compose and platform readers, with shared downloads and disk cache.")
                Button(onClick = pick, modifier = Modifier.fillMaxWidth()) { Text("Open a PDF from Files") }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search examples") }, singleLine = true, shape = RoundedCornerShape(14.dp))
        val examples = listOf(
            Triple("reader", "Document reader", "Read a five-page document with zoom, page navigation and thumbnails."),
            Triple("horizontal", "Horizontal reader", "Compare continuous scrolling and page snapping, including RTL."),
            Triple("large", "Large document", "Explore lazy rendering and caching with 100 pages."),
            Triple("invalid", "Invalid document", "Observe native open failure and retry behavior."),
            Triple("protected", "Password-protected PDF", "Unlock a real encrypted fixture with a sample password."),
            Triple("capabilities", "Capability explorer", "Inspect what the current renderer supports."),
            Triple("search", "Text search", "Find Section across five pages and navigate highlighted results."),
            Triple("selection", "Text selection", "Long press a word, view the highlight and copy it."),
            Triple("links", "Document links", "Follow internal page links and confirm external website links."),
            Triple("outline", "Bookmarks & outline", "Navigate a real nested table of contents."),
            Triple("remote", "Remote PDF", "HTTPS streaming, resume, offline cache and download progress."),
            Triple("native", "Native vs Compose", "Compare platform gestures, selection and reading with the same PDF."),
            Triple("performance", "Performance & diagnostics", "Measure frame callbacks, render cache and 100-page stress test."),
        ).filter { (it.second + " " + it.third).contains(search, ignoreCase = true) }
        Text("Reading experiences", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        examples.forEach { (id, title, desc) ->
            OutlinedCard(onClick = { open(id) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DocumentIcon(Modifier.size(27.dp)); Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }; Text("›", style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
        if (examples.isEmpty()) Text("No matching examples.")
        Text("Android PdfRenderer / PDFBox • Apple Core Graphics / PDFKit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun DocumentIcon(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(color, Offset(w*.17f,h*.06f),Size(w*.66f,h*.88f), style = Stroke(width = w*.075f))
        repeat(3) { i -> val y = h*(.38f+i*.15f); drawLine(color,Offset(w*.29f,y),Offset(w*.70f,y),strokeWidth=w*.055f) }
    }
}

@Composable private fun ReaderScreen(example: String, imported: SelectedPdf?, back: () -> Unit) {
    val title = when(example) { "imported" -> imported?.title ?: "Imported PDF"; "large" -> "Large document"; "horizontal" -> "Horizontal reader"; "invalid" -> "Invalid document"; "protected" -> "Protected PDF"; "capabilities" -> "Capability explorer"; "search" -> "Text search"; "selection" -> "Text selection"; "links" -> "Document links"; "outline" -> "Bookmarks & outline"; "remote" -> "Remote PDF"; "native" -> "Native vs Compose"; "performance" -> "Performance & diagnostics"; else -> "Document reader" }
    var urlInput by rememberSaveable { mutableStateOf("https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf") }
    var remoteUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var remoteAttempt by remember { mutableIntStateOf(0) }
    var advanced by rememberSaveable { mutableStateOf(example in setOf("search", "selection", "links", "outline", "capabilities", "protected", "remote")) }
    val engine = rememberCatalogEngine(advanced)
    val downloads = rememberCatalogDownloads()
    val remoteEngine = rememberCatalogRemoteEngine(engine)
    val cacheStats by downloads.metrics.collectAsState()
    LaunchedEffect(downloads) { downloads.inspectCache() }
    var native by rememberSaveable { mutableStateOf(example == "native") }
    var rasterCacheEnabled by rememberSaveable { mutableStateOf(false) }
    val rasterCache = rememberCatalogRasterCache("fixture-v3-${example}-${if (advanced) "advanced" else "default"}")
    val allowRasterCache = example in setOf("reader","large","horizontal","search","selection","links","outline","capabilities","native","performance")
    val progress by remoteEngine.downloadState.collectAsState()
    val uriHandler = LocalUriHandler.current
    var externalLink by remember { mutableStateOf<String?>(null) }
    var linkError by remember { mutableStateOf(false) }
    val source = remember(example, imported, remoteUrl) { when(example) { "imported" -> checkNotNull(imported).source; "large", "performance" -> PdfFixtures.document(100); "invalid" -> PdfFixtures.invalid(); "protected" -> PdfDocumentSource.Bytes(ProtectedFixture.bytes()); "search", "selection", "links", "outline", "capabilities", "native" -> PdfFixtures.interactiveDocument(); "remote" -> remoteUrl?.let { PdfDocumentSource.Url(it) }; else -> PdfFixtures.document() } }
    val state = rememberSaveablePdfViewerState()
    var horizontal by rememberSaveable { mutableStateOf(example == "horizontal") }
    var snap by rememberSaveable { mutableStateOf(example == "horizontal") }
    var rtl by rememberSaveable { mutableStateOf(false) }
    var thumbs by rememberSaveable { mutableStateOf(false) }
    var tools by rememberSaveable { mutableStateOf(example in setOf("capabilities","native")) }
    var tiles by rememberSaveable { mutableStateOf(true) }
    var fitPage by rememberSaveable { mutableStateOf(false) }
    var urlError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val effectiveFitPage = fitPage || horizontal || snap
    val config = PdfViewerConfig(scrollDirection = if (horizontal) PdfScrollDirection.Horizontal else PdfScrollDirection.Vertical, readingDirection = if (rtl) PdfReadingDirection.RightToLeft else PdfReadingDirection.LeftToRight, pageMode = if (snap) PdfPageMode.PageSnap else PdfPageMode.Continuous, pageFit = if (effectiveFitPage) PdfPageFit.Page else PdfPageFit.Width, enableTileRendering = tiles, rasterDiskCache = rasterCache.takeIf { rasterCacheEnabled && allowRasterCache })
    val diagnostics by state.renderDiagnostics.collectAsState()
    var rasterBytes by remember { mutableStateOf(0L) }
    LaunchedEffect(rasterCache, diagnostics.renderCount, rasterCacheEnabled) { rasterBytes = rasterCache.sizeBytes() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp,vertical=4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick=back) { Text("‹ Back") }; Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines=1); TextButton(onClick={tools=!tools}) { Text(if(tools) "Hide tools" else "Tools") }
        }
        if (example in setOf("native","performance","remote")) {
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(!native, {native=false}, {Text("Compose")})
                FilterChip(native, {native=true}, {Text("Platform")}, enabled=isPlatformPdfViewerAvailable())
                if(!isPlatformPdfViewerAvailable()) Text("Native unavailable", style=MaterialTheme.typography.bodySmall)
            }
        }
        if (example == "performance") PerformancePanel(diagnostics, rasterBytes, cacheStats, native, Modifier.fillMaxWidth().padding(horizontal=12.dp))
        if (example == "remote") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(urlInput, { urlInput = it; urlError = false }, Modifier.fillMaxWidth(), label = { Text("HTTPS PDF URL") }, singleLine = true, isError = urlError)
                if (urlError) Text("Enter a valid HTTPS URL.", color = MaterialTheme.colorScheme.error)
                Button(onClick = {
                    val candidate = urlInput.trim()
                    if (!candidate.startsWith("https://", ignoreCase = true) || candidate.length <= 8) urlError = true
                    else { remoteUrl = candidate; remoteAttempt++ }
                }, modifier = Modifier.fillMaxWidth()) { Text("Open remote document") }
                if (remoteUrl != null) when (val current = progress) {
                    is PdfRemoteDownloadState.Downloading -> {
                        val total = current.totalBytes
                        if (total != null && total > 0) LinearProgressIndicator(progress = { (current.downloadedBytes.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("${current.downloadedBytes / 1024} KB · ${current.bytesPerSecond / 1024} KB/s${if(current.isResuming) " · Resuming" else ""}", style = MaterialTheme.typography.labelSmall)
                    }
                    is PdfRemoteDownloadState.Ready -> Text(if (current.usedCachedFile) "Opened from cache" else "Downloaded ${current.byteCount / 1024} KB", style = MaterialTheme.typography.labelSmall)
                    PdfRemoteDownloadState.Revalidating -> Text("Checking cached document", style = MaterialTheme.typography.labelSmall)
                    is PdfRemoteDownloadState.Error -> Text("Download failed. Check the URL and try again.", color = MaterialTheme.colorScheme.error)
                    PdfRemoteDownloadState.Idle -> Unit
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween) {
                    Text("${cacheStats.files} cached · ${cacheStats.bytes/1024} KB",style=MaterialTheme.typography.labelSmall)
                    TextButton(onClick={remoteUrl=null}){Text("Close / cancel")}
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick={scope.launch{downloads.inspectCache()}}){Text("Inspect cache")}
                    TextButton(onClick={scope.launch{downloads.clearCache()}}){Text("Clear cache")}
                }
            }
        }
        val instruction = when(example) {
            "search" -> "Open Search and search for Section. Use Previous / Next result to jump between matches."
            "selection" -> "Long press a word to highlight it. Use Copy to copy the selected text."
            "links" -> "Scroll to the two blue links near the bottom of each page."
            "outline" -> "Open Contents to navigate the document's embedded bookmarks."
            else -> null
        }
        instruction?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (example == "protected") Text("Sample password: pdfx-demo", Modifier.padding(horizontal=16.dp,vertical=6.dp), style=MaterialTheme.typography.bodySmall)
        if (tools && !native) {
            Column(Modifier.fillMaxWidth().heightIn(max=230.dp).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { FilterChip(horizontal, {horizontal=!horizontal}, {Text("Horizontal")}); FilterChip(snap,{snap=!snap},{Text("Snap")}); FilterChip(rtl,{rtl=!rtl},{Text("RTL")}) }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { FilterChip(thumbs,{thumbs=!thumbs},{Text("Thumbnails")}); FilterChip(tiles,{tiles=!tiles},{Text("Tiles")}); FilterChip(effectiveFitPage,{fitPage=!fitPage},{Text("Fit page")}, enabled = !horizontal && !snap) }
                Row(verticalAlignment=Alignment.CenterVertically) { Text("Zoom ${(state.zoom*100).toInt()}%",Modifier.weight(1f)); TextButton({scope.launch{state.zoomTo((state.zoom-.5f).coerceAtLeast(1f))}}){Text("−")}; TextButton({scope.launch{state.zoomTo((state.zoom+.5f).coerceAtMost(5f))}}){Text("+")}; TextButton({scope.launch{state.resetZoom()}}){Text("Reset")} }
                if (platformHasPdfBox) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!advanced, { advanced = false }, { Text("PdfRenderer") })
                        FilterChip(advanced, { advanced = true }, { Text("PDFBox") })
                    }
                }
                if (allowRasterCache) Row(verticalAlignment=Alignment.CenterVertically) {
                    FilterChip(rasterCacheEnabled,{rasterCacheEnabled=!rasterCacheEnabled},{Text("Raster cache")})
                    TextButton({scope.launch{rasterCache.clear();rasterBytes=rasterCache.sizeBytes()}}){Text("Clear")}
                }
                Text("Renderer capabilities", style=MaterialTheme.typography.labelLarge)
                Text("Search ${if(state.capabilities.supportsTextSearch) "available" else "unavailable"} · Selection ${if(state.capabilities.supportsTextSelection) "available" else "unavailable"}\nLinks ${if(state.capabilities.supportsLinkInteraction) "available" else "unavailable"} · Outline ${if(state.capabilities.supportsOutline) "available" else "unavailable"}",style=MaterialTheme.typography.bodySmall)
                if(state.pageCount>0) PdfPageNavigator(state)

            }
            HorizontalDivider()
        }
        if (source != null) key(remoteAttempt) { PdfAdaptiveReader(document=source, modifier=Modifier.weight(1f).fillMaxWidth(), viewerMode=if(native) PdfViewerMode.Platform else PdfViewerMode.Compose, state=state, config=config, showThumbnails=thumbs, renderEngine=engine, downloads=if(example=="remote") downloads else null, onLinkClick = { link ->
            if (link is PdfLink.External) externalLink = link.uri
        }) } else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment=Alignment.Center) {
            Text("Enter a PDF URL to get started.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        externalLink?.let { url ->
            val isWeb = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
            AlertDialog(onDismissRequest = { externalLink = null }, title = { Text("External link") }, text = { Text(url) }, confirmButton = {
                if (isWeb) TextButton(onClick = {
                    externalLink = null
                    try { uriHandler.openUri(url) } catch (_: Exception) { linkError = true }
                }) { Text("Open browser") }
            }, dismissButton = { TextButton(onClick = { externalLink = null }) { Text("Close") } })
        }
        if (linkError) AlertDialog(onDismissRequest = { linkError = false }, title = { Text("Unable to open link") }, confirmButton = { TextButton(onClick = { linkError = false }) { Text("OK") } })
    }
}
