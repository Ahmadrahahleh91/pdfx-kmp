package io.github.ahmadrahahleh.pdf.sample

import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import io.github.ahmadrahahleh.pdf.compose.PdfViewer
import io.github.ahmadrahahleh.pdf.compose.PdfViewerConfig
import io.github.ahmadrahahleh.pdf.compose.PdfPageFit
import io.github.ahmadrahahleh.pdf.compose.PdfOutline
import io.github.ahmadrahahleh.pdf.compose.PdfPageMode
import io.github.ahmadrahahleh.pdf.compose.PdfSelectionState
import io.github.ahmadrahahleh.pdf.compose.PdfSearchBar
import io.github.ahmadrahahleh.pdf.compose.PdfThumbnailList
import io.github.ahmadrahahleh.pdf.compose.PdfViewerState
import io.github.ahmadrahahleh.pdf.compose.rememberSaveablePdfViewerState
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.network.PdfNetworkRenderEngine
import io.github.ahmadrahahleh.pdf.network.PdfRemoteDownloadState
import io.github.ahmadrahahleh.pdf.renderer.AndroidPdfRenderEngine
import java.io.File
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val benchmarkDocument = intent
            .getStringExtra(EXTRA_PDF_FILE_PATH)
            ?.let(::File)
            ?.takeIf { it.isFile && it.canRead() }
            ?.let(PdfDocumentSource::File)
            ?: intent
            .getStringExtra(EXTRA_REMOTE_PDF_URL)
            ?.takeIf { it.startsWith("https://") }
            ?.let(PdfDocumentSource::Url)
        val benchmarkInitialZoom = intent
            .getFloatExtra(EXTRA_INITIAL_ZOOM, DEFAULT_INITIAL_ZOOM)
            .takeIf { it > 0f }
            ?: DEFAULT_INITIAL_ZOOM
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PdfViewerSample(
                        initialDocument = benchmarkDocument,
                        initialZoom = benchmarkInitialZoom,
                        showBenchmarkDiagnostics = intent.getBooleanExtra(
                            EXTRA_ENABLE_MACROBENCHMARK_DIAGNOSTICS,
                            false,
                        ),
                    )
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun PdfViewerSample(
    initialDocument: PdfDocumentSource? = null,
    initialZoom: Float = DEFAULT_INITIAL_ZOOM,
    showBenchmarkDiagnostics: Boolean = false,
) {
    val context = LocalContext.current
    var source by remember { mutableStateOf(initialDocument) }
    var remoteUrl by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showOutline by remember { mutableStateOf(false) }
    var showThumbnails by remember { mutableStateOf(false) }
    var requestedExternalLink by remember { mutableStateOf<String?>(null) }
    val viewerState = rememberSaveablePdfViewerState(initialZoom = initialZoom)
    val capabilities = viewerState.capabilities
    val selectionState by viewerState.selectionState.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val localRenderEngine = remember(context) { AndroidPdfRenderEngine(context) }
    val networkRenderEngine = remember(context, localRenderEngine) {
        PdfNetworkRenderEngine(context = context, delegate = localRenderEngine)
    }
    val remoteDownloadState by networkRenderEngine.downloadState.collectAsState()
    val renderEngine = if (source is PdfDocumentSource.Url) {
        networkRenderEngine
    } else {
        localRenderEngine
    }
    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        source = uri?.let(PdfDocumentSource::Uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(onClick = { documentPicker.launch(arrayOf("application/pdf")) }) {
            Text(stringResource(R.string.sample_choose_pdf))
        }
        OutlinedTextField(
            value = remoteUrl,
            onValueChange = { remoteUrl = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.sample_remote_url)) },
            singleLine = true,
        )
        Button(
            enabled = remoteUrl.isNotBlank(),
            onClick = { source = PdfDocumentSource.Url(remoteUrl) },
        ) {
            Text(stringResource(R.string.sample_load_remote_pdf))
        }
        if (source is PdfDocumentSource.Url) {
            when (val download = remoteDownloadState) {
                is PdfRemoteDownloadState.Downloading -> Text(
                    download.totalBytes?.let { totalBytes ->
                        stringResource(
                            R.string.sample_download_progress_total,
                            download.downloadedBytes / 1024,
                            totalBytes / 1024,
                            if (download.isResuming) stringResource(R.string.sample_resuming_suffix) else "",
                        )
                    } ?: stringResource(
                        R.string.sample_download_progress,
                        download.downloadedBytes / 1024,
                        if (download.isResuming) stringResource(R.string.sample_resuming_suffix) else "",
                    ),
                )

                is PdfRemoteDownloadState.Revalidating -> Text(stringResource(R.string.sample_checking_cache))
                is PdfRemoteDownloadState.Ready -> Text(
                    stringResource(
                        R.string.sample_remote_ready,
                        download.byteCount / 1024,
                        if (download.usedCachedFile) stringResource(R.string.sample_cache_suffix) else "",
                    ),
                )

                is PdfRemoteDownloadState.Error -> Text(stringResource(R.string.sample_remote_failed))
                PdfRemoteDownloadState.Idle -> Unit
            }
        }

        val selectedSource = source
        if (selectedSource == null) {
            Text(stringResource(R.string.sample_choose_local_pdf))
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp),
            ) {
                PdfViewer(
                    document = selectedSource,
                    state = viewerState,
                    renderEngine = renderEngine,
                    config = PdfViewerConfig(
                        pageMode = PdfPageMode.Continuous,
                        pageFit = PdfPageFit.Width,
                    ),
                    onLinkClick = { link ->
                        requestedExternalLink = (link as? io.github.ahmadrahahleh.pdf.core.PdfLink.External)?.uri
                    },
                    passwordRequired = { previousPasswordWasInvalid, onSubmit ->
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                if (previousPasswordWasInvalid) {
                                    stringResource(R.string.sample_password_not_accepted)
                                } else {
                                    stringResource(R.string.sample_password_required)
                                },
                            )
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text(stringResource(R.string.sample_password)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                            )
                            Button(
                                enabled = passwordInput.isNotEmpty(),
                                onClick = {
                                    val password = passwordInput.toCharArray()
                                    passwordInput = ""
                                    onSubmit(password)
                                    password.fill('\u0000')
                                },
                            ) {
                                Text(stringResource(R.string.sample_open_protected_pdf))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (viewerState.pageCount > 0) {
                    PdfReaderControls(
                        state = viewerState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp),
                        onPreviousPage = {
                            coroutineScope.launch { viewerState.previousPage() }
                        },
                        onNextPage = {
                            coroutineScope.launch { viewerState.nextPage() }
                        },
                    )
                }
            }
            if (viewerState.pageCount > 0) {
                if (showBenchmarkDiagnostics) {
                    Text(
                        stringResource(
                            R.string.sample_page_indicator,
                            viewerState.currentPage + 1,
                            viewerState.pageCount,
                        ),
                    )
                    Text(stringResource(R.string.sample_benchmark_zoom, viewerState.zoom))
                    Text(stringResource(R.string.sample_benchmark_zoomed, viewerState.zoom > 1.01f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showThumbnails = !showThumbnails }) {
                        Text(stringResource(if (showThumbnails) R.string.sample_hide_thumbnails else R.string.sample_show_thumbnails))
                    }
                    if (capabilities.supportsOutline) {
                        Button(onClick = { showOutline = !showOutline }) {
                            Text(stringResource(if (showOutline) R.string.sample_hide_outline else R.string.sample_show_outline))
                        }
                    }
                }
                if (showThumbnails) {
                    PdfThumbnailList(
                        state = viewerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(128.dp),
                    )
                }
                if (showOutline && capabilities.supportsOutline) {
                    PdfOutline(
                        state = viewerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                    )
                }
                requestedExternalLink?.let { link ->
                    Text(stringResource(R.string.sample_external_link_requested, link))
                }
                if (capabilities.supportsTextSearch) {
                    PdfSearchBar(
                        state = viewerState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (capabilities.supportsTextSelection && selectionState is PdfSelectionState.Selected) {
                    val selectionLabel = stringResource(R.string.sample_pdf_selection)
                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as ClipboardManager
                            viewerState.copySelectionTo { selectedText ->
                                clipboard.setPrimaryClip(
                                    ClipData.newPlainText(selectionLabel, selectedText),
                                )
                            }
                        },
                    ) {
                        Text(stringResource(R.string.sample_copy_selection))
                    }
                }
            }
        }
    }
}

/**
 * Keeps the essential reading controls close to the document without covering it with a
 * persistent fast-scroll track or an editable page-number field.
 */
@androidx.compose.runtime.Composable
private fun PdfReaderControls(
    state: PdfViewerState,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentPage = state.currentPage
    val pageCount = state.pageCount
    val isRightToLeft = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pageDescription = stringResource(
        R.string.sample_page_indicator,
        currentPage + 1,
        pageCount,
    )
    val previousPageDescription = stringResource(R.string.sample_previous_page)
    val nextPageDescription = stringResource(R.string.sample_next_page)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                enabled = currentPage > 0,
                onClick = onPreviousPage,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = previousPageDescription },
            ) {
                Text(
                    text = if (isRightToLeft) "›" else "‹",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            Text(
                text = stringResource(
                    R.string.sample_compact_page_indicator,
                    currentPage + 1,
                    pageCount,
                ),
                modifier = Modifier
                    .semantics { contentDescription = pageDescription }
                    .padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelLarge.copy(
                    textDirection = TextDirection.Ltr,
                ),
            )
            IconButton(
                enabled = currentPage < pageCount - 1,
                onClick = onNextPage,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = nextPageDescription },
            ) {
                Text(
                    text = if (isRightToLeft) "‹" else "›",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
    }
}

/** Public launch extra used only by the standalone Macrobenchmark module. */
const val EXTRA_REMOTE_PDF_URL: String = "io.github.ahmadrahahleh.pdf.sample.extra.REMOTE_PDF_URL"

/** Public launch extra used only by the standalone Macrobenchmark module. */
const val EXTRA_PDF_FILE_PATH: String = "io.github.ahmadrahahleh.pdf.sample.extra.PDF_FILE_PATH"

/** Public launch extra used only by the standalone Macrobenchmark module. */
const val EXTRA_ENABLE_MACROBENCHMARK_DIAGNOSTICS: String =
    "io.github.ahmadrahahleh.pdf.sample.extra.ENABLE_MACROBENCHMARK_DIAGNOSTICS"

/** Public launch extra used only by the standalone Macrobenchmark module. */
const val EXTRA_INITIAL_ZOOM: String = "io.github.ahmadrahahleh.pdf.sample.extra.INITIAL_ZOOM"

private const val DEFAULT_INITIAL_ZOOM = 1f
