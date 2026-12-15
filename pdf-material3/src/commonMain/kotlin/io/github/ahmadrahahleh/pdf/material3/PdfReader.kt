package io.github.ahmadrahahleh.pdf.material3

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.ahmadrahahleh.pdf.compose.*
import io.github.ahmadrahahleh.pdf.core.*
import kotlinx.coroutines.launch

/** Optional Material 3 shell. The core viewer remains independently usable. */
@Composable
public fun PdfReader(
    document: PdfDocumentSource,
    modifier: Modifier = Modifier,
    state: PdfViewerState = rememberSaveablePdfViewerState(),
    config: PdfViewerConfig = PdfViewerConfig(),
    renderEngine: PdfRenderEngine? = null,
    showThumbnails: Boolean = false,
    onLinkClick: (PdfLink) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var searchVisible by rememberSaveable { mutableStateOf(false) }
    var outlineVisible by remember { mutableStateOf(false) }
    val selection by state.selectionState.collectAsState()
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var copied by remember(selection) { mutableStateOf(false) }
    val selected = (selection as? PdfSelectionState.Selected)?.selection
    PdfViewerTheme(PdfViewerUiStyle(
        statusTextStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        pageIndicatorTextStyle = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        pageNavigatorTextStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        outlineTextStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        searchTextStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
        searchStatusTextStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
        searchBorderColor = MaterialTheme.colorScheme.outline,
        searchActionColor = MaterialTheme.colorScheme.primary,
    )) {
        Column(modifier) {
            if (state.pageCount > 0) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { scope.launch { state.previousPage() } }, enabled = state.currentPage > 0) { Text("Previous") }
                    PdfPageIndicator(state)
                    TextButton(onClick = { scope.launch { state.nextPage() } }, enabled = state.currentPage + 1 < state.pageCount) { Text("Next") }
                }
                if (state.capabilities.supportsTextSearch || state.capabilities.supportsOutline) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                        if (state.capabilities.supportsTextSearch) TextButton(onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible) state.clearSearch()
                        }) { Text(if (searchVisible) "Close search" else "Search") }
                        if (state.capabilities.supportsOutline) TextButton(onClick = { outlineVisible = true }) { Text("Contents") }
                    }
                }
                if (searchVisible && state.capabilities.supportsTextSearch) PdfSearchBar(state, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                if (selected != null && state.capabilities.supportsTextSelection) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(selected.text, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { copied = state.copySelectionTo { clipboard.setText(AnnotatedString(it)) } }) { Text(if (copied) "Copied" else "Copy") }
                            TextButton(onClick = { state.clearSelection() }) { Text("Clear") }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                PdfViewer(document = document, modifier = Modifier.fillMaxSize(), state = state, config = config, renderEngine = renderEngine,
                    loading = { Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(); Text("Opening document") } },
                    error = { _, retry -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) { Text("Unable to open this document"); Button(onClick = retry) { Text("Try again") } } },
                    passwordRequired = { invalid, submit -> PdfPasswordPrompt(invalid, submit) }, onLinkClick = onLinkClick)
            }
            if (showThumbnails && state.pageCount > 0) PdfThumbnailList(state, Modifier.fillMaxWidth().height(120.dp), readingDirection = config.readingDirection)
            if (outlineVisible && state.capabilities.supportsOutline) PdfContentsDialog(state) { outlineVisible = false }
        }
    }
}

@Composable
private fun PdfPasswordPrompt(invalid: Boolean, submit: (CharArray) -> Unit) {
    var password by remember { mutableStateOf("") }
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Protected document", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), isError = invalid)
        if (invalid) Text("Incorrect password", color = MaterialTheme.colorScheme.error)
        Button(onClick = { val chars = password.toCharArray(); try { submit(chars) } finally { chars.fill('\u0000'); password = "" } }, enabled = password.isNotEmpty()) { Text("Unlock PDF") }
    }
}

private data class ContentsRow(val depth: Int, val item: PdfOutlineItem)
private fun List<PdfOutlineItem>.contentsRows(depth: Int = 0): List<ContentsRow> = flatMap {
    listOf(ContentsRow(depth, it)) + it.children.contentsRows(depth + 1)
}

@Composable private fun PdfContentsDialog(state: PdfViewerState, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val outline by state.outlineState.collectAsState()
    val loadState by state.loadState.collectAsState()
    LaunchedEffect(state, loadState) { state.loadOutline() }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Document contents") },
        text = {
            when (val value = outline) {
                PdfOutlineState.Idle, PdfOutlineState.Loading -> CircularProgressIndicator()
                PdfOutlineState.Empty -> Text("This PDF does not contain bookmarks.")
                is PdfOutlineState.Error -> Column {
                    Text("Unable to read document contents.")
                    TextButton(onClick = { scope.launch { state.loadOutline() } }) { Text("Retry") }
                }
                is PdfOutlineState.Items -> {
                    val rows = remember(value) { value.items.contentsRows() }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(rows) { row ->
                            val destination = row.item.destination
                            Row(Modifier.fillMaxWidth().clickable(enabled = destination != null) {
                                scope.launch { if (state.selectOutlineItem(row.item)) dismiss() }
                            }.padding(start = (row.depth.coerceAtMost(5) * 14).dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(row.item.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (destination != null) Text("${destination.page + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
    )
}
