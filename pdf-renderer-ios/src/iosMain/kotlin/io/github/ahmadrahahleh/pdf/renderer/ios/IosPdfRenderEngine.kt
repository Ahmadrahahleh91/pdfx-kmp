package io.github.ahmadrahahleh.pdf.renderer.ios

import io.github.ahmadrahahleh.pdf.core.*
import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.*
import platform.Foundation.*
import platform.PDFKit.PDFDocument as ApplePdfDocument
import platform.PDFKit.PDFPage
import platform.PDFKit.PDFSelection
import kotlinx.coroutines.CancellationException
import platform.PDFKit.PDFAnnotation
import platform.PDFKit.PDFActionGoTo
import platform.PDFKit.PDFActionURL
import platform.PDFKit.PDFOutline
import platform.PDFKit.PDFDestination as ApplePdfDestination
import kotlinx.coroutines.ensureActive
import platform.PDFKit.URL
import platform.PDFKit.destination
import kotlin.coroutines.coroutineContext
import platform.UIKit.*
import platform.posix.memcpy
import kotlin.math.roundToInt

/** Native Core Graphics renderer. All PDF access is serialized per document. */
@OptIn(ExperimentalForeignApi::class)
public class IosPdfRenderEngine : PdfRenderEngine {
    override suspend fun open(source: PdfDocumentSource, password: CharArray?): PdfDocument {
        var acquired: NativeDocument? = null
        try {
            return withContext(Dispatchers.Default) {
                openNative(source, password).also { acquired = it }
            }
        } catch (error: CancellationException) {
            acquired?.close()
            throw error
        }
    }

    private fun openNative(source: PdfDocumentSource, password: CharArray?): NativeDocument {
        // File-backed sources stay seekable; do not copy downloaded PDFs into Kotlin byte arrays.
        val path = when (source) {
            is PdfDocumentSource.Path -> source.path
            is PdfDocumentSource.File -> source.file.path
            is PdfDocumentSource.Uri -> source.uri.path
            is PdfDocumentSource.Asset -> {
                require(!source.path.startsWith('/') && source.path.split('/').none { it == ".." })
                val root = NSBundle.mainBundle.resourcePath ?: throw PdfException.SourceUnavailable()
                "$root/${source.path}"
            }
            else -> null
        }
        val appleData: NSData
        val provider: CGDataProviderRef
        if (path != null) {
            val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)
            val size = (attributes?.get(NSFileSize) as? NSNumber)?.longLongValue
            if (size == null || size !in 1L..MAX_DOCUMENT_BYTES.toLong()) throw PdfException.SourceUnavailable()
            appleData = NSData.dataWithContentsOfFile(path, options = NSDataReadingMappedIfSafe, error = null)
                ?: throw PdfException.SourceUnavailable()
            provider = CGDataProviderCreateWithFilename(path) ?: throw PdfException.InvalidDocument()
        } else {
            val bytes = when (source) {
                is PdfDocumentSource.Bytes -> source.bytes
                is PdfDocumentSource.Stream -> source.openStream().readBytes()
                is PdfDocumentSource.Resource -> throw PdfException.UnsupportedFeature("Android resource IDs are not supported on iOS. Use Bytes or Path.")
                is PdfDocumentSource.Url -> throw PdfException.UnsupportedFeature("Use IosPdfNetworkRenderEngine for remote PDF sources.")
                else -> throw PdfException.SourceUnavailable()
            }
            if (bytes.isEmpty() || bytes.size > MAX_DOCUMENT_BYTES) throw PdfException.InvalidDocument()
            appleData = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
            val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) }
                ?: throw PdfException.InvalidDocument()
            provider = try { CGDataProviderCreateWithCFData(data) } finally { CFRelease(data) }
                ?: throw PdfException.InvalidDocument()
        }
        val document = try { CGPDFDocumentCreateWithProvider(provider) } finally { CGDataProviderRelease(provider) }
            ?: throw PdfException.InvalidDocument()
        try {
            if (CGPDFDocumentIsEncrypted(document) && !CGPDFDocumentIsUnlocked(document)) {
                if (password == null) throw PdfException.PasswordRequired()
                if (!CGPDFDocumentUnlockWithPassword(document, password.concatToString())) throw PdfException.InvalidPassword()
            }
            val count = CGPDFDocumentGetNumberOfPages(document).toLong()
            if (count !in 1..Int.MAX_VALUE.toLong()) throw PdfException.InvalidDocument()
            val pdfKit = ApplePdfDocument(data = appleData)
            val usablePdfKit = pdfKit?.takeIf { kit ->
                (!kit.isLocked || (password != null && kit.unlockWithPassword(password.concatToString()))) &&
                    kit.pageCount.toLong() == count
            }
            return NativeDocument(document, count.toInt(), usablePdfKit)
        } catch (error: Throwable) {
            CGPDFDocumentRelease(document)
            throw error
        }
    }

    private companion object { const val MAX_DOCUMENT_BYTES = 100 * 1024 * 1024 }
}

@OptIn(ExperimentalForeignApi::class)
private class NativeDocument(
    private var native: CGPDFDocumentRef?,
    override val pageCount: Int,
    private var pdfKit: ApplePdfDocument?,
) : PdfTiledDocument, PdfSelectableTextDocument, PdfLinkDocument, PdfOutlineDocument, PdfDocumentCapabilities {
    private val mutex = Mutex()
    // Respect copy/extraction permissions for protected documents.
    override val supportsTextSearch = pdfKit?.allowsCopying == true
    override val supportsTextSelection = supportsTextSearch
    override val supportsLinks = pdfKit != null
    override val supportsOutline = pdfKit != null

    private fun page(index: Int): CGPDFPageRef {
        require(index in 0 until pageCount) { "Page index is outside the document." }
        return CGPDFDocumentGetPage(checkNotNull(native), (index + 1).toULong()) ?: throw PdfException.InvalidDocument()
    }
    private fun info(index: Int, page: CGPDFPageRef): PdfPageInfo {
        val rect = CGPDFPageGetBoxRect(page, kCGPDFCropBox)
        val (w, h) = rect.useContents { size.width to size.height }
        val rotation = ((CGPDFPageGetRotationAngle(page) % 360) + 360) % 360
        val swap = rotation == 90 || rotation == 270
        return PdfPageInfo(index, (if (swap) h else w).roundToInt().coerceAtLeast(1), (if (swap) w else h).roundToInt().coerceAtLeast(1), rotation.takeIf { it in listOf(0,90,180,270) } ?: 0)
    }
    override suspend fun pageInfo(page: Int): PdfPageInfo = withContext(Dispatchers.Default) { mutex.withLock { info(page, page(page)) } }

    override suspend fun renderPage(page: Int, request: PdfRenderRequest): PdfRenderedPage = withContext(Dispatchers.Default) {
        mutex.withLock {
            val nativePage = page(page)
            val bitmap = draw(nativePage, info(page, nativePage), request.widthPx, request.heightPx, null)
            PdfRenderedPage(page, bitmap, request.widthPx, request.heightPx)
        }
    }
    override suspend fun renderTile(page: Int, request: PdfTileRenderRequest): PdfRenderedTile = withContext(Dispatchers.Default) {
        mutex.withLock {
            val nativePage = page(page)
            val bitmap = draw(nativePage, info(page, nativePage), request.widthPx, request.heightPx, request.region)
            PdfRenderedTile(page, request.region, bitmap, request.widthPx, request.heightPx)
        }
    }

    private fun kitPage(index: Int): PDFPage {
        require(index in 0 until pageCount)
        return pdfKit?.pageAtIndex(index.toULong()) ?: throw PdfException.UnsupportedFeature("PDFKit content is unavailable.")
    }

    /** Use the same crop/rotation transform as the raster pipeline for accurate hit tests. */
    private fun geometry(index: Int): IosPageGeometry {
        val p = page(index)
        val dimensions = info(index, p)
        val crop = CGPDFPageGetBoxRect(p, kCGPDFCropBox)
        val (w, h) = crop.useContents { size.width to size.height }
        val rotated = dimensions.rotationDegrees == 90 || dimensions.rotationDegrees == 270
        val nativeW = if (rotated) h else w
        val nativeH = if (rotated) w else h
        return IosPageGeometry(
            nativeW, nativeH, dimensions.widthPoints.toDouble(), dimensions.heightPoints.toDouble(),
            CGPDFPageGetDrawingTransform(p, kCGPDFCropBox, CGRectMake(0.0, 0.0, nativeW, nativeH), 0, true),
        )
    }

    private fun PDFSelection.highlightBounds(p: PDFPage, g: IosPageGeometry): List<PdfTextBounds> {
        val lines = selectionsByLine().filterIsInstance<PDFSelection>().ifEmpty { listOf(this) }
        return lines.mapNotNull { g.toVisual(it.boundsForPage(p)) }
    }

    override suspend fun textContents(page: Int): List<PdfTextContent> = withContext(Dispatchers.Default) {
        mutex.withLock {
            if (!supportsTextSearch) throw PdfException.UnsupportedFeature("Text extraction is unavailable.")
            val p = kitPage(page)
            val text = p.string.orEmpty()
            val count = minOf(text.length.toULong(), p.numberOfCharacters)
            if (count == 0uL) return@withLock emptyList()
            val selection = p.selectionForRange(NSMakeRange(0uL, count))
            val g = geometry(page)
            listOf(PdfTextContent(page, text, selection?.highlightBounds(p, g).orEmpty()))
        }
    }

    override suspend fun searchText(page: Int, query: String): List<PdfSearchMatch> = withContext(Dispatchers.Default) {
        require(query.isNotBlank())
        mutex.withLock {
            if (!supportsTextSearch) throw PdfException.UnsupportedFeature("Text search is unavailable.")
            val p = kitPage(page)
            val text = p.string.orEmpty()
            val g = geometry(page)
            buildList {
                var cursor = 0
                while (cursor < text.length) {
                    coroutineContext.ensureActive()
                    val start = text.indexOf(query, cursor)
                    if (start < 0) break
                    val end = start + query.length
                    val selection = if (end.toULong() <= p.numberOfCharacters) p.selectionForRange(NSMakeRange(start.toULong(), query.length.toULong())) else null
                    add(PdfSearchMatch(page, start, query.length, selection?.highlightBounds(p, g).orEmpty()))
                    cursor = end
                }
            }
        }
    }

    override suspend fun selectWord(page: Int, point: PdfTextPoint): PdfTextSelection? = withContext(Dispatchers.Default) {
        mutex.withLock {
            if (!supportsTextSelection) throw PdfException.UnsupportedFeature("Text selection is unavailable.")
            val p = kitPage(page)
            val g = geometry(page)
            val selection = p.selectionForWordAtPoint(g.toNative(point)) ?: return@withLock null
            val text = selection.string?.takeIf { it.isNotBlank() } ?: return@withLock null
            val bounds = selection.highlightBounds(p, g)
            if (bounds.none { point.x in it.left..it.right && point.y in it.top..it.bottom }) return@withLock null
            PdfTextSelection(page, text, bounds)
        }
    }

    private fun destination(value: ApplePdfDestination?): PdfDestination? {
        val kit = pdfKit ?: return null
        val target = value?.page ?: return null
        val index = kit.indexForPage(target).toLong()
        if (index !in 0L until pageCount.toLong()) return null
        // The shared viewer navigates by page; destination coordinates are optional.
        return PdfDestination(index.toInt())
    }

    override suspend fun links(page: Int): List<PdfLink> = withContext(Dispatchers.Default) {
        mutex.withLock {
            val p = kitPage(page)
            val g = geometry(page)
            p.annotations.filterIsInstance<PDFAnnotation>().mapNotNull { annotation ->
                val bounds = g.toVisual(annotation.bounds) ?: return@mapNotNull null
                val action = annotation.action
                val dest = destination(annotation.destination ?: (action as? PDFActionGoTo)?.destination)
                if (dest != null) PdfLink.Internal(page, listOf(bounds), dest)
                else (annotation.URL ?: (action as? PDFActionURL)?.URL)?.absoluteString
                    ?.takeIf { it.isNotBlank() }?.let { PdfLink.External(page, listOf(bounds), it) }
            }
        }
    }

    override suspend fun outline(): List<PdfOutlineItem> = withContext(Dispatchers.Default) {
        mutex.withLock {
            val root = pdfKit?.outlineRoot ?: return@withLock emptyList()
            var budget = 10_000
            fun children(parent: PDFOutline, depth: Int): List<PdfOutlineItem> {
                if (depth > 64 || budget <= 0) return emptyList()
                return buildList {
                    for (index in 0 until parent.numberOfChildren.toInt().coerceIn(0, 10_000)) {
                        if (budget-- <= 0) break
                        val child = parent.childAtIndex(index.toULong()) ?: continue
                        val dest = destination(child.destination ?: (child.action as? PDFActionGoTo)?.destination)
                        add(PdfOutlineItem(child.label?.takeIf { it.isNotBlank() } ?: "Untitled", dest, children(child, depth + 1)))
                    }
                }
            }
            children(root, 0)
        }
    }

    private fun draw(page: CGPDFPageRef, info: PdfPageInfo, width: Int, height: Int, region: PdfPageRegion?): PdfBitmap {
        require(width > 0 && height > 0 && width.toLong() * height <= 8_388_608L) { "Render request exceeds the bitmap limit." }
        val w = width.toDouble(); val h = height.toDouble()
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(w, h), true, 1.0)
        try {
            val context = UIGraphicsGetCurrentContext() ?: throw PdfException.RenderingFailed()
            CGContextSetRGBFillColor(context, 1.0, 1.0, 1.0, 1.0)
            CGContextFillRect(context, CGRectMake(0.0, 0.0, w, h))
            CGContextTranslateCTM(context, 0.0, h)
            CGContextScaleCTM(context, 1.0, -1.0)
            // Normalize crop origin and page rotation at the PDF's native point size first.
            // CGPDFPageGetDrawingTransform can center an unscaled page in an oversized rect.
            // Explicit scaling is essential for both Retina rasterization and zoomed tiles.
            val crop = CGPDFPageGetBoxRect(page, kCGPDFCropBox)
            val (cropWidth, cropHeight) = crop.useContents { size.width to size.height }
            val rotation = ((CGPDFPageGetRotationAngle(page) % 360) + 360) % 360
            val rotated = rotation == 90 || rotation == 270
            val nativeWidth = if (rotated) cropHeight else cropWidth
            val nativeHeight = if (rotated) cropWidth else cropHeight
            val raster = pdfRasterTransform(
                pageWidth = info.widthPoints.toDouble(),
                pageHeight = info.heightPoints.toDouble(),
                nativeWidth = nativeWidth,
                nativeHeight = nativeHeight,
                width = w,
                height = h,
                region = region,
            )
            CGContextTranslateCTM(context, raster.translateX, raster.translateY)
            CGContextScaleCTM(context, raster.scaleX, raster.scaleY)
            CGContextConcatCTM(
                context,
                CGPDFPageGetDrawingTransform(
                    page, kCGPDFCropBox, CGRectMake(0.0, 0.0, nativeWidth, nativeHeight), 0, true,
                ),
            )
            CGContextDrawPDFPage(context, page)
            val image = UIGraphicsGetImageFromCurrentImageContext() ?: throw PdfException.RenderingFailed()
            val png = UIImagePNGRepresentation(image) ?: throw PdfException.RenderingFailed()
            return PdfBitmap(png.toBytes(), width, height)
        } finally { UIGraphicsEndImageContext() }
    }

    override suspend fun close() = withContext(NonCancellable + Dispatchers.Default) {
        mutex.withLock { native?.let { CGPDFDocumentRelease(it) }; native = null; pdfKit = null }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toBytes(): ByteArray {
    val count = length.toLong()
    require(count in 0..Int.MAX_VALUE.toLong())
    return ByteArray(count.toInt()).also { bytes -> if (bytes.isNotEmpty()) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) } }
}
