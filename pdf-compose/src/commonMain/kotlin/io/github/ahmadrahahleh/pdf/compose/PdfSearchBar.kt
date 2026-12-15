package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import io.github.ahmadrahahleh.pdf.compose.resources.Res
import io.github.ahmadrahahleh.pdf.compose.resources.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * A lightweight, Material-free document-search control for [PdfViewer].
 *
 * It is intentionally not displayed when the chosen renderer does not support text search (the
 * bundled platform renderer exposes this capability on Android API 35 and later). The query is
 * saved across configuration changes, while the viewer keeps ownership of cancellable searching,
 * highlighted matches, and result navigation.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
public fun PdfSearchBar(
    state: PdfViewerState,
    modifier: Modifier = Modifier,
) {
    if (!state.capabilities.supportsTextSearch) return

    val uiStyle = currentPdfViewerUiStyle
    val searchState by state.searchState.collectAsState()
    val searchQueryDescription = stringResource(Res.string.pdf_viewer_search_query_description)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    val submitSearch: () -> Unit = {
        scope.launch { state.search(query) }
    }
    val isSearching = searchState is PdfSearchState.Searching
    val hasResults = (searchState as? PdfSearchState.Results)?.matches?.isNotEmpty() == true

    Column(modifier = modifier) {
        BasicTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .border(BorderStroke(1.dp, uiStyle.searchBorderColor))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics {
                    contentDescription = searchQueryDescription
                },
            textStyle = uiStyle.searchTextStyle,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
        )

        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PdfSearchAction(
                label = stringResource(Res.string.pdf_viewer_search_action),
                enabled = query.isNotBlank() && !isSearching,
                color = uiStyle.searchActionColor,
                onClick = submitSearch,
            )
            PdfSearchAction(
                label = stringResource(Res.string.pdf_viewer_previous_search_result),
                enabled = hasResults,
                color = uiStyle.searchActionColor,
                onClick = { scope.launch { state.previousSearchResult() } },
            )
            PdfSearchAction(
                label = stringResource(Res.string.pdf_viewer_next_search_result),
                enabled = hasResults,
                color = uiStyle.searchActionColor,
                onClick = { scope.launch { state.nextSearchResult() } },
            )
            PdfSearchAction(
                label = stringResource(Res.string.pdf_viewer_clear_search),
                enabled = query.isNotEmpty() || searchState !is PdfSearchState.Idle,
                color = uiStyle.searchActionColor,
                onClick = {
                    query = ""
                    state.clearSearch()
                },
            )
        }

        PdfSearchStatus(
            state = searchState,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun PdfSearchStatus(
    state: PdfSearchState,
    modifier: Modifier = Modifier,
) {
    val text = when (state) {
        PdfSearchState.Idle -> return
        is PdfSearchState.Searching -> stringResource(
            Res.string.pdf_viewer_searching_progress,
            state.scannedPageCount,
            state.totalPageCount,
        )

        is PdfSearchState.Results -> when {
            state.matches.isEmpty() -> stringResource(Res.string.pdf_viewer_no_search_results)
            state.hasMore -> stringResource(
                Res.string.pdf_viewer_search_result_indicator_with_more,
                (state.selectedResultIndex ?: 0) + 1,
                state.matches.size,
            )

            else -> stringResource(
                Res.string.pdf_viewer_search_result_indicator,
                (state.selectedResultIndex ?: 0) + 1,
                state.matches.size,
            )
        }

        is PdfSearchState.Error -> stringResource(Res.string.pdf_viewer_search_failed)
    }
    SelectionContainer {
        BasicText(
            text = text,
            modifier = modifier,
            style = currentPdfViewerUiStyle.searchStatusTextStyle,
        )
    }
}

@Composable
private fun PdfSearchAction(
    label: String,
    enabled: Boolean,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    BasicText(
        text = label,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .wrapContentWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        style = currentPdfViewerUiStyle.searchTextStyle.copy(color = color),
    )
}
