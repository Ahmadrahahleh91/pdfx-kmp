package io.github.ahmadrahahleh.pdf.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.LoadParams
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfDocumentCapabilities
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfDestination
import io.github.ahmadrahahleh.pdf.core.PdfException
import io.github.ahmadrahahleh.pdf.core.PdfLink
import io.github.ahmadrahahleh.pdf.core.PdfLinkDocument
import io.github.ahmadrahahleh.pdf.core.PdfPageInfo
import io.github.ahmadrahahleh.pdf.core.PdfPageRegion
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.core.PdfRenderedPage
import io.github.ahmadrahahleh.pdf.core.PdfRenderedTile
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTileRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTiledDocument
import io.github.ahmadrahahleh.pdf.core.PdfSearchMatch
import io.github.ahmadrahahleh.pdf.core.PdfTextBounds
import io.github.ahmadrahahleh.pdf.core.PdfTextContent
import io.github.ahmadrahahleh.pdf.core.PdfTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfSelectableTextDocument
import io.github.ahmadrahahleh.pdf.core.PdfTextPoint
import io.github.ahmadrahahleh.pdf.core.PdfTextSelection
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Android framework implementation backed by [PdfRenderer].
 *
 * Only an application context is retained, so this engine does not retain an Activity. Rendering is
 * serialized because Android permits only one opened [PdfRenderer.Page] per renderer at a time.
 */
public class AndroidPdfRenderEngine(
    context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfRenderEngine {
    private val applicationContext: Context = context.applicationContext ?: context
    private val sourceResolver: AndroidPdfSourceResolver = AndroidPdfSourceResolver(applicationContext)

    override suspend fun open(
        source: PdfDocumentSource,
        password: CharArray?,
    ): PdfDocument = withContext(dispatcher) {
        coroutineContext.ensureActive()
        val openedSource = sourceResolver.open(source)
        try {
            AndroidPdfDocument(
                renderer = createRenderer(openedSource.fileDescriptor, password),
                fileDescriptor = openedSource.fileDescriptor,
                temporaryFile = openedSource.temporaryFile,
                dispatcher = dispatcher,
            )
        } catch (error: Throwable) {
            openedSource.closeAndDelete()
            throw error.asOpenException(passwordWasProvided = password != null)
        }
    }
}

private fun createRenderer(
    fileDescriptor: ParcelFileDescriptor,
    password: CharArray?,
): PdfRenderer {
    if (password == null) return PdfRenderer(fileDescriptor)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        throw PdfException.UnsupportedFeature(
            "Password-protected PDFs require Android API 35 or a future optional renderer backend.",
        )
    }
    return createPasswordRenderer(fileDescriptor, password)
}

@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private fun createPasswordRenderer(
    fileDescriptor: ParcelFileDescriptor,
    password: CharArray,
): PdfRenderer = PdfRenderer(
    fileDescriptor,
    LoadParams.Builder()
        .setPassword(password.concatToString())
        .build(),
)

private class AndroidPdfDocument(
    private val renderer: PdfRenderer,
    private val fileDescriptor: ParcelFileDescriptor,
    private val temporaryFile: File?,
    private val dispatcher: CoroutineDispatcher,
) : PdfSelectableTextDocument, PdfTiledDocument, PdfLinkDocument, PdfDocumentCapabilities {
    private val mutex = Mutex()
    private var closed = false

    override val pageCount: Int = renderer.pageCount
    override val supportsTextSearch: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
    override val supportsTextSelection: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
    override val supportsLinks: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
    override val supportsOutline: Boolean = false

    override suspend fun pageInfo(page: Int): PdfPageInfo = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            checkPageIndex(page, pageCount)
            renderer.openPage(page).use { rendererPage ->
                PdfPageInfo(
                    page = page,
                    widthPoints = rendererPage.width,
                    heightPoints = rendererPage.height,
                )
            }
        }
    }

    override suspend fun renderPage(page: Int, request: PdfRenderRequest): PdfRenderedPage =
        withContext(dispatcher) {
            mutex.withLock {
                checkOpen()
                checkPageIndex(page, pageCount)
                coroutineContext.ensureActive()
                try {
                    renderer.openPage(page).use { rendererPage ->
                        val bitmap = Bitmap.createBitmap(
                            request.widthPx,
                            request.heightPx,
                            Bitmap.Config.ARGB_8888,
                        )
                        rendererPage.render(
                            bitmap,
                            null,
                            null,
                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                        )
                        PdfRenderedPage(
                            page = page,
                            bitmap = bitmap,
                            widthPx = request.widthPx,
                            heightPx = request.heightPx,
                        )
                    }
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
                checkPageIndex(page, pageCount)
                coroutineContext.ensureActive()
                try {
                    renderer.openPage(page).use { rendererPage ->
                        request.region.requireWithin(
                            pageWidthPoints = rendererPage.width.toFloat(),
                            pageHeightPoints = rendererPage.height.toFloat(),
                        )
                        val bitmap = Bitmap.createBitmap(
                            request.widthPx,
                            request.heightPx,
                            Bitmap.Config.ARGB_8888,
                        )
                        val scaleX = request.widthPx / request.region.widthPoints
                        val scaleY = request.heightPx / request.region.heightPoints
                        val transform = Matrix().apply {
                            setScale(scaleX, scaleY)
                            postTranslate(
                                -request.region.leftPoints * scaleX,
                                -request.region.topPoints * scaleY,
                            )
                        }
                        rendererPage.render(
                            bitmap,
                            null,
                            transform,
                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY,
                        )
                        PdfRenderedTile(
                            page = page,
                            region = request.region,
                            bitmap = bitmap,
                            widthPx = request.widthPx,
                            heightPx = request.heightPx,
                        )
                    }
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    throw PdfException.RenderingFailed(error)
                }
            }
        }

    override suspend fun textContents(page: Int): List<PdfTextContent> = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            checkPageIndex(page, pageCount)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                throw PdfException.UnsupportedFeature(
                    "Text extraction and search require Android API 35 or the optional PdfBox renderer.",
                )
            }
            readTextContents(page)
        }
    }

    override suspend fun searchText(page: Int, query: String): List<PdfSearchMatch> =
        withContext(dispatcher) {
            require(query.isNotBlank()) { "Search query must not be blank." }
            mutex.withLock {
                checkOpen()
                checkPageIndex(page, pageCount)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    throw PdfException.UnsupportedFeature(
                        "Text extraction and search require Android API 35 or the optional PdfBox renderer.",
                    )
                }
                searchPageText(page, query)
            }
        }

    override suspend fun selectWord(page: Int, point: PdfTextPoint): PdfTextSelection? =
        withContext(dispatcher) {
            mutex.withLock {
                checkOpen()
                checkPageIndex(page, pageCount)
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    throw PdfException.UnsupportedFeature(
                        "Text selection requires Android API 35 or the optional PdfBox renderer.",
                    )
                }
                selectPageWord(page, point)
            }
        }

    override suspend fun links(page: Int): List<PdfLink> = withContext(dispatcher) {
        mutex.withLock {
            checkOpen()
            checkPageIndex(page, pageCount)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                throw PdfException.UnsupportedFeature(
                    "PDF links require Android API 35 or the optional PdfBox renderer.",
                )
            }
            readPageLinks(page)
        }
    }

    override suspend fun close() {
        withContext(dispatcher + NonCancellable) {
            mutex.withLock {
                if (closed) return@withLock
                closed = true
                try {
                    renderer.close()
                } finally {
                    try {
                        fileDescriptor.close()
                    } finally {
                        temporaryFile?.delete()
                    }
                }
            }
        }
    }

    private fun checkOpen() {
        check(!closed) { "This PdfDocument has already been closed." }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun readTextContents(page: Int): List<PdfTextContent> = renderer.openPage(page).use {
        rendererPage ->
        rendererPage.textContents.map { textContent ->
            PdfTextContent(
                page = page,
                text = textContent.text,
                bounds = textContent.bounds.map(RectF::toPdfTextBounds),
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun searchPageText(page: Int, query: String): List<PdfSearchMatch> =
        renderer.openPage(page).use { rendererPage ->
            rendererPage.searchText(query).map { match ->
                PdfSearchMatch(
                    page = page,
                    startIndex = match.textStartIndex,
                    length = query.length,
                    bounds = match.bounds.map(RectF::toPdfTextBounds),
                )
            }
        }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun selectPageWord(page: Int, point: PdfTextPoint): PdfTextSelection? =
        renderer.openPage(page).use { rendererPage ->
            val boundary = SelectionBoundary(Point(point.x.roundToInt(), point.y.roundToInt()))
            val selection = rendererPage.selectContent(boundary, boundary) ?: return null
            val selectedContents = selection.selectedTextContents
            val text = selectedContents.joinToString(separator = "") { it.text }
            if (text.isEmpty()) return null
            PdfTextSelection(
                page = page,
                text = text,
                bounds = selectedContents.flatMap { content ->
                    content.bounds.map(RectF::toPdfTextBounds)
                },
            )
        }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun readPageLinks(page: Int): List<PdfLink> = renderer.openPage(page).use { rendererPage ->
        buildList {
            rendererPage.linkContents.forEach { link ->
                val uri = link.uri?.toString()?.takeIf(String::isNotBlank) ?: return@forEach
                add(
                    PdfLink.External(
                        page = page,
                        bounds = link.bounds.map(RectF::toPdfTextBounds),
                        uri = uri,
                    ),
                )
            }
            rendererPage.gotoLinks.forEach { link ->
                val destination = link.destination
                val targetPage = destination.pageNumber
                if (targetPage !in 0 until pageCount) return@forEach
                add(
                    PdfLink.Internal(
                        page = page,
                        bounds = link.bounds.map(RectF::toPdfTextBounds),
                        destination = PdfDestination(
                            page = targetPage,
                            xPoints = destination.xCoordinate.takeIf { it >= 0f },
                            yPoints = destination.yCoordinate.takeIf { it >= 0f },
                            zoom = destination.zoom.takeIf { it > 0f },
                        ),
                    ),
                )
            }
        }
    }
}

private fun RectF.toPdfTextBounds(): PdfTextBounds = PdfTextBounds(
    left = left,
    top = top,
    right = right,
    bottom = bottom,
)

private fun PdfPageRegion.requireWithin(
    pageWidthPoints: Float,
    pageHeightPoints: Float,
) {
    require(rightPoints <= pageWidthPoints && bottomPoints <= pageHeightPoints) {
        "Tile bounds must remain inside the PDF page."
    }
}

private class AndroidPdfSourceResolver(
    private val context: Context,
) {
    fun open(source: PdfDocumentSource): OpenedPdfSource = when (source) {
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

    private fun openFile(file: File): OpenedPdfSource {
        if (!file.isFile || !file.canRead()) {
            throw PdfException.SourceUnavailable(FileNotFoundException(file.path))
        }
        return try {
            OpenedPdfSource(
                fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
                temporaryFile = null,
            )
        } catch (error: IOException) {
            throw PdfException.SourceUnavailable(error)
        }
    }

    private fun copyToTemporaryFile(openStream: () -> java.io.InputStream): OpenedPdfSource {
        val directory = File(context.cacheDir, "pdf-viewer").apply {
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
        return try {
            OpenedPdfSource(
                fileDescriptor = ParcelFileDescriptor.open(temporaryFile, ParcelFileDescriptor.MODE_READ_ONLY),
                temporaryFile = temporaryFile,
            )
        } catch (error: IOException) {
            temporaryFile.delete()
            throw PdfException.SourceUnavailable(error)
        }
    }
}

private data class OpenedPdfSource(
    val fileDescriptor: ParcelFileDescriptor,
    val temporaryFile: File?,
) {
    fun closeAndDelete() {
        try {
            fileDescriptor.close()
        } finally {
            temporaryFile?.delete()
        }
    }
}

internal fun checkPageIndex(page: Int, pageCount: Int) {
    require(page in 0 until pageCount) {
        "Page $page is outside the document range 0..${pageCount - 1}."
    }
}

private fun Throwable.asOpenException(passwordWasProvided: Boolean): PdfException = when (this) {
    is PdfException -> this
    is SecurityException -> if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        PdfException.UnsupportedFeature(
            "Password-protected PDFs require Android API 35 or a future optional renderer backend.",
        )
    } else if (passwordWasProvided) {
        PdfException.InvalidPassword(this)
    } else {
        PdfException.PasswordRequired(this)
    }
    is IllegalArgumentException, is IOException -> PdfException.InvalidDocument(this)
    else -> PdfException.InvalidDocument(this)
}
