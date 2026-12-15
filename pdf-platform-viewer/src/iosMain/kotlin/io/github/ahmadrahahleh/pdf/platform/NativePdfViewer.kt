package io.github.ahmadrahahleh.pdf.platform

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import io.github.ahmadrahahleh.pdf.compose.PdfPageMode
import io.github.ahmadrahahleh.pdf.compose.PdfScrollDirection
import io.github.ahmadrahahleh.pdf.compose.PdfViewerConfig
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import kotlinx.cinterop.*
import platform.Foundation.*
import platform.PDFKit.*
import platform.UIKit.UIColor

// Kotlin/Native imports these PDFKit enum values as integers.
private const val PDF_MODE_SINGLE_PAGE: PDFDisplayMode = 0L
private const val PDF_MODE_SINGLE_PAGE_CONTINUOUS: PDFDisplayMode = 1L
private const val PDF_DIRECTION_VERTICAL: PDFDisplayDirection = 0L
private const val PDF_DIRECTION_HORIZONTAL: PDFDisplayDirection = 1L

public actual fun isPlatformPdfViewerAvailable(): Boolean = true

@OptIn(ExperimentalForeignApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable internal actual fun NativePdfViewer(source: PdfDocumentSource, modifier: Modifier, config: PdfViewerConfig) {
    var documentResult by remember(source) { mutableStateOf<PDFDocument?>(null) }
    var opening by remember(source) { mutableStateOf(true) }
    LaunchedEffect(source) {
        documentResult = try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { openDocument(source) } } catch (e:kotlinx.coroutines.CancellationException) { throw e } catch (_:Exception) { null }
        opening=false
    }
    if (opening) { CircularProgressIndicator(modifier=Modifier.padding(20.dp)); return }
    val document = documentResult
    if (document == null) { Text("Unable to open PDF", modifier); return }
    var password by remember { mutableStateOf("") }
    var locked by remember(document) { mutableStateOf(document.isLocked) }
    if (locked) {
        Column(modifier.padding(16.dp)) {
            Text("Protected PDF")
            OutlinedTextField(password,{password=it}, label={Text("Password")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation())
            Button({ locked = !document.unlockWithPassword(password); password = "" }) { Text("Unlock") }
        }; return
    }
    val view = remember(document) { PDFView(frame = platform.CoreGraphics.CGRectMake(0.0,0.0,0.0,0.0)).apply { this.document = document; autoScales = true; backgroundColor = UIColor(white = 0.5, alpha = 1.0) } }
    LaunchedEffect(view, config.pageMode, config.scrollDirection) {
        val page = view.currentPage
        view.displayMode = if (config.pageMode == PdfPageMode.Continuous) PDF_MODE_SINGLE_PAGE_CONTINUOUS else PDF_MODE_SINGLE_PAGE
        view.displayDirection = if (config.scrollDirection == PdfScrollDirection.Horizontal) PDF_DIRECTION_HORIZONTAL else PDF_DIRECTION_VERTICAL
        view.autoScales = true
        page?.let { view.goToPage(it) }
    }
    var query by remember(document) { mutableStateOf("") }
    var searchVisible by remember { mutableStateOf(false) }
    var matches by remember(document) { mutableStateOf<List<PDFSelection>>(emptyList()) }
    var match by remember(document) { mutableIntStateOf(0) }
    var outline by remember { mutableStateOf(false) }
    fun jump(i: Int) { if (matches.isNotEmpty()) { match = (i + matches.size) % matches.size; view.goToSelection(matches[match]); view.setCurrentSelection(matches[match], animate = true) } }
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceEvenly) {
            TextButton({ view.goToPreviousPage(null) }) { Text("Previous") }
            TextButton({ view.goToNextPage(null) }) { Text("Next") }
            TextButton({ searchVisible=!searchVisible; if(!searchVisible){matches=emptyList();view.highlightedSelections=emptyList<PDFSelection>();view.clearSelection()} }, enabled=config.enableTextSearch && document.allowsCopying) { Text("Search") }
            TextButton({ outline=true }, enabled=config.enableOutline) { Text("Contents") }
        }
        if (searchVisible) {
            OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().padding(horizontal=8.dp),singleLine=true,label={Text("Find in document")})
            Row { TextButton({ matches = if(query.isBlank()) emptyList() else document.findString(query, withOptions = NSCaseInsensitiveSearch).filterIsInstance<PDFSelection>(); view.highlightedSelections=matches; jump(0) }) {Text("Find")}; TextButton({jump(match-1)}){Text("Previous")}; TextButton({jump(match+1)}){Text("Next")}; Text("${if(matches.isEmpty()) 0 else match+1}/${matches.size}") }
        }
        // PDFView owns native zoom, pan, link interaction and selection handles.
        UIKitView(factory={view}, modifier=Modifier.weight(1f).fillMaxWidth(), properties=UIKitInteropProperties(interactionMode=UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled=true), onRelease={it.document=null})
    }
    if(outline) {
        val rows=remember(document) { val all=mutableListOf<Pair<Int,PDFOutline>>(); fun visit(node:PDFOutline,depth:Int) { if(depth>20 || all.size>=1000)return; for(i in 0 until node.numberOfChildren.toInt()) { val child=node.childAtIndex(i.toULong()) ?: continue; all.add(depth to child); visit(child,depth+1) } }; document.outlineRoot?.let{visit(it,0)}; all }
        AlertDialog(onDismissRequest={outline=false},title={Text("Document contents")},text={ androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max=360.dp)) { items(rows.size) { i -> val (depth,node)=rows[i]; TextButton(onClick={node.destination?.let{view.goToDestination(it)};outline=false},modifier=Modifier.padding(start=(depth.coerceAtMost(5)*10).dp)){Text(node.label ?: "Untitled")} }; if(rows.isEmpty()) item {Text("No outline")} } },confirmButton={TextButton({outline=false}){Text("Close")}})
    }
}
@OptIn(ExperimentalForeignApi::class)
private fun openDocument(source: PdfDocumentSource): PDFDocument? = when(source) {
    is PdfDocumentSource.Path -> openPath(source.path)
    is PdfDocumentSource.File -> openPath(source.file.path)
    is PdfDocumentSource.Uri -> openPath(source.uri.path)
    is PdfDocumentSource.Asset -> if (source.path.startsWith('/') || source.path.split('/').any { it == ".." }) null else NSBundle.mainBundle.resourcePath?.let { openPath("$it/${source.path}") }
    is PdfDocumentSource.Bytes -> source.bytes.let { bytes -> if(bytes.isEmpty()) null else bytes.usePinned { PDFDocument(data=NSData.create(bytes=it.addressOf(0), length=bytes.size.toULong())) } }
    else -> null
}

@OptIn(ExperimentalForeignApi::class)
private fun openPath(path: String): PDFDocument? {
    val size=(NSFileManager.defaultManager.attributesOfItemAtPath(path,error=null)?.get(NSFileSize) as? NSNumber)?.longLongValue
    if(size==null||size !in 1..100L*1024*1024)return null
    return NSData.dataWithContentsOfFile(path, options = NSDataReadingMappedIfSafe, error = null)?.let { PDFDocument(data=it) }
}
