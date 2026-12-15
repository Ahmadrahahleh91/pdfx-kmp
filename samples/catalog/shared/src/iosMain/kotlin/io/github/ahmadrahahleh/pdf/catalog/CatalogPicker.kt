package io.github.ahmadrahahleh.pdf.catalog

import androidx.compose.runtime.*
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
@Composable internal actual fun rememberPdfPicker(onSelected: (SelectedPdf) -> Unit, onError: (String) -> Unit): () -> Unit {
    val selected = rememberUpdatedState(onSelected); val error = rememberUpdatedState(onError)
    val scope = rememberCoroutineScope()
    val bridge = remember { PdfPickerBridge() }
    SideEffect {
        bridge.onSelected = { url ->
            scope.launch {
                try {
                    val file = withContext(Dispatchers.Default) { importPdf(url) }
                    selected.value(file)
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (_: Exception) { error.value("Unable to import this PDF. The limit is 100 MB.") }
            }
        }
        bridge.onError = { error.value(it) }
    }
    DisposableEffect(bridge) { onDispose { bridge.dispose() } }
    return { bridge.show() }
}

@OptIn(ExperimentalForeignApi::class)
private class PdfPickerBridge : NSObject(), UIDocumentPickerDelegateProtocol {
    var onSelected: (NSURL) -> Unit = {}
    var onError: (String) -> Unit = {}
    private var picker: UIDocumentPickerViewController? = null
    fun show() {
        if (picker != null) return
        val type = UTType.typeWithMIMEType("application/pdf") ?: return onError("PDF type unavailable.")
        val scenes = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().filter { it.activationState == UISceneActivationStateForegroundActive }
        val window = scenes.flatMap { it.windows.filterIsInstance<UIWindow>() }.firstOrNull { it.isKeyWindow() } ?: UIApplication.sharedApplication.keyWindow
        var top = window?.rootViewController ?: return onError("No active window.")
        while (top.presentedViewController != null) top = top.presentedViewController ?: break
        val controller = UIDocumentPickerViewController(forOpeningContentTypes = listOf(type), asCopy = true).apply { allowsMultipleSelection = false; delegate = this@PdfPickerBridge }
        picker = controller
        top.presentViewController(controller, animated = true, completion = null)
    }
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) { picker = null; (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onSelected) }
    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) { picker = null }
    fun dispose() { picker?.delegate = null; picker?.dismissViewControllerAnimated(false, completion = null); picker = null; onSelected = {}; onError = {} }
}
@OptIn(ExperimentalForeignApi::class)
private fun importPdf(url: NSURL): SelectedPdf {
    val scoped = url.startAccessingSecurityScopedResource()
    try {
        val path = url.path ?: error("Missing path")
        val size = (NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)?.get(NSFileSize) as? NSNumber)?.longLongValue
        require(size != null && size in 1..100L*1024*1024)
        val data = NSData.dataWithContentsOfFile(path) ?: error("Unreadable file")
        require(data.length.toLong() in 1..100L*1024*1024)
        val bytes = ByteArray(data.length.toInt()); bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return SelectedPdf(PdfDocumentSource.Bytes(bytes), url.lastPathComponent ?: "Imported PDF")
    } finally { if (scoped) url.stopAccessingSecurityScopedResource() }
}
