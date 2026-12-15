package io.github.ahmadrahahleh.pdf.renderer.pdfbox

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentCapabilities
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfDestination
import io.github.ahmadrahahleh.pdf.core.PdfException
import io.github.ahmadrahahleh.pdf.core.PdfLink
import io.github.ahmadrahahleh.pdf.core.PdfLinkDocument
import io.github.ahmadrahahleh.pdf.core.PdfOutlineDocument
import io.github.ahmadrahahleh.pdf.core.PdfOutlineItem
import io.github.ahmadrahahleh.pdf.core.PdfPageInfo
import io.github.ahmadrahahleh.pdf.core.PdfPageRegion
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.core.PdfRenderedPage
import io.github.ahmadrahahleh.pdf.core.PdfRenderedTile
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTileRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTiledDocument
import io.github.ahmadrahahleh.pdf.core.PdfSearchMatch
import io.github.ahmadrahahleh.pdf.core.PdfTextContent
import io.github.ahmadrahahleh.pdf.core.PdfTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfSelectableTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfTextBounds
import io.github.ahmadrahahleh.pdf.core.PdfTextPoint
import io.github.ahmadrahahleh.pdf.core.PdfTextSelection
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Optional PdfBox-Android renderer for Android API 21–34.
 *
 * This module is intentionally separate from `pdf-compose`: only applications that need legacy
 * protected-document and text capabilities need to package PdfBox and Bouncy Castle. It is also a
 * valid renderer on API 35+, although [PdfRenderEngines.platformFirst] always selects the
 * framework renderer by default.
 */
public class PdfBoxPdfRenderEngine(
    context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfRenderEngine {
    private val applicationContext: Context = context.applicationContext ?: context
    private val sourceResolver = PdfBoxSourceResolver(applicationContext)

    init {
        PDFBoxResourceLoader.init(applicationContext)
    }

    override suspend fun open(
        source: PdfDocumentSource,
        password: CharArray?,
    ): PdfDocument = withContext(dispatcher) {
        coroutineContext.ensureActive()
        val openedSource = sourceResolver.open(source)
        try {
            val document = if (password == null) {
                PDDocument.load(openedSource.file, memoryUsageSetting())
            } else {
                PDDocument.load(
                    openedSource.file,
                    password.concatToString(),
                    memoryUsageSetting(),
                )
            }
            PdfBoxDocument(
                document = document,
                temporarySource = openedSource.temporaryFile,
                dispatcher = dispatcher,
            )
        } catch (error: Throwable) {
            openedSource.deleteTemporaryFile()
            throw error.asPdfBoxOpenException(passwordWasProvided = password != null)
        }
    }

    private fun memoryUsageSetting(): MemoryUsageSetting = MemoryUsageSetting
        .setupMixed(MAX_MAIN_MEMORY_BYTES)
        .setTempDir(applicationContext.cacheDir)
}

/**
 * Creates the Android framework renderer for every supported Android API level.
 *
 * This factory is retained for source compatibility with earlier releases. PdfBox is now only used
 * when an application constructs [PdfBoxPdfRenderEngine] explicitly.
 */
public object PdfRenderEngines {
    public fun platformFirst(context: Context): PdfRenderEngine =
        io.github.ahmadrahahleh.pdf.renderer.AndroidPdfRenderEngine(context)
}

private class PdfBoxDocument(
    private val document: PDDocument,
    private val temporarySource: File?,
    private val dispatcher: CoroutineDispatcher,
) : PdfSelectableTextDocument,
    PdfTiledDocument,
    PdfLinkDocument,
    PdfOutlineDocument,
    PdfDocumentCapabilities {
    private val mutex = Mutex()
    private val renderer = PDFRenderer(document).apply {
        isSubsamplingAllowed = true
    }
    private var isImageSubsamplingSupported = true
    private var closed = false

    override val pageCount: Int = document.numberOfPages
    override val supportsTextSearch: Boolean = document.currentAccessPermission.canExtractContent()
    override val supportsTextSelection: Boolean = supportsTextSearch
    override val supportsLinks: Boolean = true
    override val supportsOutline: Boolean = true

    override suspend fun pageInfo(page: Int): PdfPageInfo = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            checkPage(page)
            val pdfPage = document.getPage(page)
            val box = pdfPage.mediaBox
            val rotation = pdfPage.rotation.normalizedRotation()
            PdfPageInfo(
                page = page,
                widthPoints = (if (rotation.isQuarterTurn()) box.height else box.width)
                    .roundToInt()
                    .coerceAtLeast(1),
                heightPoints = (if (rotation.isQuarterTurn()) box.width else box.height)
                    .roundToInt()
                    .coerceAtLeast(1),
                rotationDegrees = rotation,
            )
        }
    }

    override suspend fun renderPage(page: Int, request: PdfRenderRequest): PdfRenderedPage =
        withContext(dispatcher) {
            mutex.withLock {
                checkOpen()
                checkPage(page)
                coroutineContext.ensureActive()
                try {
                    val pdfPage = document.getPage(page)
                    val pageWidthPoints = pdfPage.visualWidthPoints().coerceAtLeast(1f)
                    val rawBitmap = renderImage(
                        page,
                        request.widthPx / pageWidthPoints,
                    )
                    val outputBitmap = if (
                        rawBitmap.width == request.widthPx && rawBitmap.height == request.heightPx
                    ) {
                        rawBitmap
                    } else {
                        Bitmap.createScaledBitmap(
                            rawBitmap,
                            request.widthPx,
                            request.heightPx,
                            true,
                        ).also { rawBitmap.recycle() }
                    }
                    PdfRenderedPage(
                        page = page,
                        bitmap = outputBitmap,
                        widthPx = outputBitmap.width,
                        heightPx = outputBitmap.height,
                    )
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    throw PdfException.RenderingFailed(error)
                }
            }
        }

    override suspend fun renderTile(page: Int, request: PdfTileRenderRequest): PdfRenderedTile =
        withContext(dispatcher) {
            mutex.withLock {
                checkOpen()
                checkPage(page)
                coroutineContext.ensureActive()
                try {
                    val pdfPage = document.getPage(page)
                    val mediaBox = pdfPage.mediaBox
                    val rotation = pdfPage.rotation.normalizedRotation()
                    request.region.requireWithin(
                        pageWidthPoints = pdfPage.visualWidthPoints(),
                        pageHeightPoints = pdfPage.visualHeightPoints(),
                    )
                    val unrotatedRegion = request.region.toUnrotatedRegion(
                        rotationDegrees = rotation,
                        pageWidthPoints = mediaBox.width,
                        pageHeightPoints = mediaBox.height,
                    )
                    val originalCropBox = pdfPage.cropBox
                    try {
                        pdfPage.cropBox = PDRectangle(
                            mediaBox.lowerLeftX + unrotatedRegion.leftPoints,
                            mediaBox.lowerLeftY + mediaBox.height - unrotatedRegion.bottomPoints,
                            unrotatedRegion.widthPoints,
                            unrotatedRegion.heightPoints,
                        )
                        val rawBitmap = renderImage(
                            page,
                            request.widthPx / request.region.widthPoints,
                        )
                        val outputBitmap = if (
                            rawBitmap.width == request.widthPx && rawBitmap.height == request.heightPx
                        ) {
                            rawBitmap
                        } else {
                            Bitmap.createScaledBitmap(
                                rawBitmap,
                                request.widthPx,
                                request.heightPx,
                                true,
                            ).also { rawBitmap.recycle() }
                        }
                        PdfRenderedTile(
                            page = page,
                            region = request.region,
                            bitmap = outputBitmap,
                            widthPx = outputBitmap.width,
                            heightPx = outputBitmap.height,
                        )
                    } finally {
                        pdfPage.cropBox = originalCropBox
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    throw PdfException.RenderingFailed(error)
                }
            }
        }

    /**
     * PdfBox-Android can calculate an invalid crop rectangle for some ICC-based images when
     * image subsampling is on. Once that happens for a document, use the full-resolution decode
     * path for its remaining renders. This keeps normal documents on the faster path while
     * allowing the affected document to remain usable.
     */
    private fun renderImage(page: Int, scale: Float): Bitmap {
        renderer.isSubsamplingAllowed = isImageSubsamplingSupported
        return try {
            renderer.renderImage(page, scale, ImageType.ARGB)
        } catch (error: IllegalArgumentException) {
            if (!isImageSubsamplingSupported || !error.isImageSubsamplingCropFailure()) {
                throw error
            }
            isImageSubsamplingSupported = false
            renderer.isSubsamplingAllowed = false
            renderer.renderImage(page, scale, ImageType.ARGB)
        }
    }

    override suspend fun textContents(page: Int): List<PdfTextContent> = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            checkPage(page)
            if (!supportsTextSearch) throw PdfException.UnsupportedFeature("Text extraction is not permitted.")
            val text = extractPageText(page)
            if (text.isEmpty()) emptyList() else listOf(PdfTextContent(page = page, text = text))
        }
    }

    override suspend fun searchText(page: Int, query: String): List<PdfSearchMatch> =
        withContext(dispatcher) {
            require(query.isNotBlank()) { "Search query must not be blank." }
            mutex.withLock {
            checkOpen()
            checkPage(page)
            if (!supportsTextSearch) throw PdfException.UnsupportedFeature("Text extraction is not permitted.")
            searchTextWithBounds(page, query)
            }
        }

    override suspend fun selectWord(page: Int, point: PdfTextPoint): PdfTextSelection? =
        withContext(dispatcher) {
            mutex.withLock {
                checkOpen()
                checkPage(page)
                if (!supportsTextSelection) throw PdfException.UnsupportedFeature("Text extraction is not permitted.")
                selectWordAt(page, point)
            }
        }

    override suspend fun links(page: Int): List<PdfLink> = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            checkPage(page)
            val pdfPage = document.getPage(page)
            val mediaBox = pdfPage.mediaBox
            val rotation = pdfPage.rotation.normalizedRotation()
            pdfPage.annotations.mapNotNull { annotation ->
                val link = annotation as? PDAnnotationLink ?: return@mapNotNull null
                val rectangle = link.rectangle ?: return@mapNotNull null
                val bounds = rectangle.toPdfLinkBounds(mediaBox)
                    ?.toVisualBounds(rotation, mediaBox.width, mediaBox.height)
                    ?.let(::listOf)
                    ?: return@mapNotNull null
                when (val action = link.action) {
                    is PDActionURI -> action.uri?.takeIf(String::isNotBlank)?.let { uri ->
                        PdfLink.External(page = page, bounds = bounds, uri = uri)
                    }

                    is PDActionGoTo -> action.destination.toPdfDestination(document)?.let { destination ->
                        PdfLink.Internal(page = page, bounds = bounds, destination = destination)
                    }

                    else -> link.destination.toPdfDestination(document)?.let { destination ->
                        PdfLink.Internal(page = page, bounds = bounds, destination = destination)
                    }
                }
            }
        }
    }

    override suspend fun outline(): List<PdfOutlineItem> = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            document.documentCatalog.documentOutline
                ?.children()
                ?.map { item -> item.toPdfOutlineItem() }
                .orEmpty()
        }
    }

    override suspend fun close() {
        withContext(dispatcher + NonCancellable) {
            mutex.withLock {
                if (closed) return@withLock
                closed = true
                try {
                    document.close()
                } finally {
                    temporarySource?.delete()
                }
            }
        }
    }

    private fun checkOpen() {
        check(!closed) { "This PdfDocument has already been closed." }
    }

    private fun checkPage(page: Int) {
        require(page in 0 until pageCount) {
            "Page $page is outside the document range 0..${pageCount - 1}."
        }
    }

    private fun extractPageText(page: Int): String = PDFTextStripper().run {
        startPage = page + 1
        endPage = page + 1
        getText(document)
    }

    private fun selectWordAt(page: Int, point: PdfTextPoint): PdfTextSelection? {
        val glyphs = capturePageGlyphs(page)
        val targetIndex = glyphs.indexOfFirst { glyph -> glyph.contains(point) }
            .takeIf { it >= 0 }
            ?: glyphs.indices.minByOrNull { index -> glyphs[index].distanceSquaredTo(point) }
                ?.takeIf { glyphs[it].isNear(point) }
            ?: return null
        if (glyphs[targetIndex].text.isBlank()) return null

        var start = targetIndex
        while (start > 0 && glyphs[start].belongsToSameWordAs(glyphs[start - 1])) start -= 1
        var end = targetIndex
        while (end < glyphs.lastIndex && glyphs[end + 1].belongsToSameWordAs(glyphs[end])) end += 1
        val word = glyphs.subList(start, end + 1)
        val text = word.joinToString(separator = "") { it.text }.trim()
        if (text.isEmpty()) return null
        return PdfTextSelection(
            page = page,
            text = text,
            bounds = word.map(PdfBoxGlyph::bounds),
        )
    }

    private fun searchTextWithBounds(page: Int, query: String): List<PdfSearchMatch> {
        val glyphs = capturePageGlyphs(page)
        val pageText = glyphs.joinToString(separator = "") { glyph -> glyph.text }
        return buildList {
            var startIndex = pageText.indexOf(query)
            while (startIndex >= 0) {
                add(
                    PdfSearchMatch(
                        page = page,
                        startIndex = startIndex,
                        length = query.length,
                        bounds = glyphs.boundsForCharacterRange(
                            startIndex = startIndex,
                            endIndex = startIndex + query.length,
                        ),
                    ),
                )
                startIndex = pageText.indexOf(query, startIndex = startIndex + query.length)
            }
        }
    }

    private fun capturePageGlyphs(page: Int): List<PdfBoxGlyph> {
        val pdfPage = document.getPage(page)
        return PdfBoxPositionCapturingStripper(
            page = page,
            rotationDegrees = pdfPage.rotation.normalizedRotation(),
            pageWidthPoints = pdfPage.mediaBox.width,
            pageHeightPoints = pdfPage.mediaBox.height,
        ).run {
            getText(document)
            glyphs
        }
    }

    private fun PDOutlineItem.toPdfOutlineItem(): PdfOutlineItem = PdfOutlineItem(
        title = title.takeIf(String::isNotBlank) ?: "Untitled",
        destination = runCatching { findDestinationPage(document) }
            .getOrNull()
            ?.let { destinationPage -> document.pages.indexOf(destinationPage) }
            ?.takeIf { page -> page >= 0 }
            ?.let(::PdfDestination),
        children = children().map { child -> child.toPdfOutlineItem() },
    )
}

private class PdfBoxPositionCapturingStripper(
    page: Int,
    private val rotationDegrees: Int,
    private val pageWidthPoints: Float,
    private val pageHeightPoints: Float,
) : PDFTextStripper() {
    val glyphs: MutableList<PdfBoxGlyph> = mutableListOf()

    init {
        startPage = page + 1
        endPage = page + 1
        sortByPosition = true
    }

    override fun processTextPosition(text: TextPosition) {
        val width = text.widthDirAdj.coerceAtLeast(0f)
        val height = text.heightDir.coerceAtLeast(0f)
        val unrotatedBounds = PdfTextBounds(
            left = text.xDirAdj.coerceAtLeast(0f),
            top = text.yDirAdj.coerceAtLeast(0f),
            right = (text.xDirAdj + width).coerceAtLeast(0f),
            bottom = (text.yDirAdj + height).coerceAtLeast(0f),
        )
        glyphs += PdfBoxGlyph(
            text = text.unicode,
            bounds = unrotatedBounds.toVisualBounds(
                rotationDegrees = rotationDegrees,
                pageWidthPoints = pageWidthPoints,
                pageHeightPoints = pageHeightPoints,
            ),
        )
        super.processTextPosition(text)
    }
}

private data class PdfBoxGlyph(
    val text: String,
    val bounds: PdfTextBounds,
) {
    private val width: Float get() = bounds.right - bounds.left
    private val height: Float get() = bounds.bottom - bounds.top

    fun contains(point: PdfTextPoint): Boolean =
        point.x in bounds.left..bounds.right && point.y in bounds.top..bounds.bottom

    fun distanceSquaredTo(point: PdfTextPoint): Float {
        val centerX = bounds.left + width / 2f
        val centerY = bounds.top + height / 2f
        return (centerX - point.x) * (centerX - point.x) + (centerY - point.y) * (centerY - point.y)
    }

    fun isNear(point: PdfTextPoint): Boolean = distanceSquaredTo(point) <= NEAR_TEXT_DISTANCE_SQUARED

    fun belongsToSameWordAs(previous: PdfBoxGlyph): Boolean {
        if (text.isBlank() || previous.text.isBlank()) return false
        val sameLine = abs(bounds.top - previous.bounds.top) <= maxOf(height, previous.height) * 0.75f
        val gap = bounds.left - previous.bounds.right
        val maximumGap = maxOf(previous.width * 1.5f, 4f)
        return sameLine && gap in -previous.width..maximumGap
    }
}

private fun List<PdfBoxGlyph>.boundsForCharacterRange(
    startIndex: Int,
    endIndex: Int,
): List<PdfTextBounds> = buildList {
    var glyphStart = 0
    for (glyph in this@boundsForCharacterRange) {
        val glyphEnd = glyphStart + glyph.text.length
        if (glyphEnd > startIndex && glyphStart < endIndex && glyph.text.isNotBlank()) {
            add(glyph.bounds)
        }
        if (glyphStart >= endIndex) return@buildList
        glyphStart = glyphEnd
    }
}

private const val NEAR_TEXT_DISTANCE_SQUARED: Float = 576f

private fun PdfPageRegion.requireWithin(
    pageWidthPoints: Float,
    pageHeightPoints: Float,
) {
    require(rightPoints <= pageWidthPoints && bottomPoints <= pageHeightPoints) {
        "Tile bounds must remain inside the PDF page."
    }
}

private fun PDDestination?.toPdfDestination(document: PDDocument): PdfDestination? {
    val pageDestination = when (this) {
        is PDPageDestination -> this
        is PDNamedDestination -> document.documentCatalog.findNamedDestinationPage(this)
        else -> null
    } ?: return null
    return pageDestination.retrievePageNumber()
        .takeIf { page -> page in 0 until document.numberOfPages }
        ?.let(::PdfDestination)
}

private fun PDRectangle.toPdfLinkBounds(mediaBox: PDRectangle): PdfTextBounds? {
    val left = (lowerLeftX - mediaBox.lowerLeftX).coerceIn(0f, mediaBox.width)
    val top = (mediaBox.upperRightY - upperRightY).coerceIn(0f, mediaBox.height)
    val right = (upperRightX - mediaBox.lowerLeftX).coerceIn(0f, mediaBox.width)
    val bottom = (mediaBox.upperRightY - lowerLeftY).coerceIn(0f, mediaBox.height)
    return if (right > left && bottom > top) {
        PdfTextBounds(left = left, top = top, right = right, bottom = bottom)
    } else {
        null
    }
}

private fun com.tom_roush.pdfbox.pdmodel.PDPage.visualWidthPoints(): Float =
    if (rotation.normalizedRotation().isQuarterTurn()) mediaBox.height else mediaBox.width

private fun com.tom_roush.pdfbox.pdmodel.PDPage.visualHeightPoints(): Float =
    if (rotation.normalizedRotation().isQuarterTurn()) mediaBox.width else mediaBox.height

private fun Int.normalizedRotation(): Int {
    val normalized = ((this % 360) + 360) % 360
    return normalized.takeIf { it in setOf(0, 90, 180, 270) } ?: 0
}

private fun Int.isQuarterTurn(): Boolean = this == 90 || this == 270

/** Maps a visual top-left tile rectangle back into the page's unrotated PDF coordinate system. */
private fun PdfPageRegion.toUnrotatedRegion(
    rotationDegrees: Int,
    pageWidthPoints: Float,
    pageHeightPoints: Float,
): PdfPageRegion = when (rotationDegrees) {
    0 -> this
    90 -> PdfPageRegion(
        leftPoints = topPoints,
        topPoints = pageHeightPoints - rightPoints,
        rightPoints = bottomPoints,
        bottomPoints = pageHeightPoints - leftPoints,
    )

    180 -> PdfPageRegion(
        leftPoints = pageWidthPoints - rightPoints,
        topPoints = pageHeightPoints - bottomPoints,
        rightPoints = pageWidthPoints - leftPoints,
        bottomPoints = pageHeightPoints - topPoints,
    )

    270 -> PdfPageRegion(
        leftPoints = pageWidthPoints - bottomPoints,
        topPoints = leftPoints,
        rightPoints = pageWidthPoints - topPoints,
        bottomPoints = rightPoints,
    )

    else -> error("Unsupported normalized page rotation: $rotationDegrees")
}

private fun PdfTextBounds.toVisualBounds(
    rotationDegrees: Int,
    pageWidthPoints: Float,
    pageHeightPoints: Float,
): PdfTextBounds {
    fun transform(x: Float, y: Float): Pair<Float, Float> = when (rotationDegrees) {
        0 -> x to y
        90 -> (pageHeightPoints - y) to x
        180 -> (pageWidthPoints - x) to (pageHeightPoints - y)
        270 -> y to (pageWidthPoints - x)
        else -> error("Unsupported normalized page rotation: $rotationDegrees")
    }
    val corners = listOf(
        transform(left, top),
        transform(right, top),
        transform(left, bottom),
        transform(right, bottom),
    )
    return PdfTextBounds(
        left = corners.minOf { it.first },
        top = corners.minOf { it.second },
        right = corners.maxOf { it.first },
        bottom = corners.maxOf { it.second },
    )
}

private class PdfBoxSourceResolver(
    private val context: Context,
) {
    fun open(source: PdfDocumentSource): PdfBoxOpenedSource = when (source) {
        is PdfDocumentSource.File -> openFile(source.file)
        is PdfDocumentSource.Path -> openFile(File(source.path))
        is PdfDocumentSource.Uri -> copyToTemporaryFile {
            context.contentResolver.openInputStream(source.uri)
                ?: throw FileNotFoundException("Unable to open ${source.uri}")
        }
        is PdfDocumentSource.Bytes -> copyToTemporaryFile { source.bytes.inputStream() }
        is PdfDocumentSource.Stream -> copyToTemporaryFile(source.openStream)
        is PdfDocumentSource.Asset -> copyToTemporaryFile { context.assets.open(source.path) }
        is PdfDocumentSource.Resource -> copyToTemporaryFile {
            context.resources.openRawResource(source.resourceId)
        }
        is PdfDocumentSource.Url -> throw PdfException.UnsupportedFeature(
            "Remote URLs require the optional pdf-network renderer wrapper.",
        )
    }

    private fun openFile(file: File): PdfBoxOpenedSource {
        if (!file.isFile || !file.canRead()) {
            throw PdfException.SourceUnavailable(FileNotFoundException(file.path))
        }
        return PdfBoxOpenedSource(file = file, temporaryFile = null)
    }

    private fun copyToTemporaryFile(openStream: () -> java.io.InputStream): PdfBoxOpenedSource {
        val directory = File(context.cacheDir, "pdf-viewer-pdfbox").apply {
            if (!exists() && !mkdirs()) {
                throw PdfException.SourceUnavailable(
                    IOException("Unable to create the PDF cache directory."),
                )
            }
        }
        val temporaryFile = try {
            File.createTempFile("document-", ".pdf", directory).also { outputFile ->
                openStream().use { input ->
                    outputFile.outputStream().buffered().use { output -> input.copyTo(output) }
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            throw PdfException.SourceUnavailable(error)
        }
        return PdfBoxOpenedSource(file = temporaryFile, temporaryFile = temporaryFile)
    }
}

private data class PdfBoxOpenedSource(
    val file: File,
    val temporaryFile: File?,
) {
    fun deleteTemporaryFile() {
        temporaryFile?.delete()
    }
}

private fun Throwable.asPdfBoxOpenException(passwordWasProvided: Boolean): PdfException = when (this) {
    is PdfException -> this
    is InvalidPasswordException -> if (passwordWasProvided) {
        PdfException.InvalidPassword(this)
    } else {
        PdfException.PasswordRequired(this)
    }
    is IOException, is IllegalArgumentException -> PdfException.InvalidDocument(this)
    else -> PdfException.InvalidDocument(this)
}

private fun Throwable.isImageSubsamplingCropFailure(): Boolean =
    message?.contains("must be <= bitmap.height()") == true &&
        stackTrace.any {
            it.className == "com.tom_roush.pdfbox.pdmodel.graphics.image.SampledImageReader"
        }

private const val MAX_MAIN_MEMORY_BYTES: Long = 16L * 1024L * 1024L
