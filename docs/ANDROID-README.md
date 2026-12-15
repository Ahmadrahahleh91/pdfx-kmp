# Compose PDF Viewer

An independent, Compose-first Android PDF viewer SDK. The current `0.12.0-SNAPSHOT` implements local and optional remote PDF sources, resumable range downloads and ETag revalidation, optional legacy rendering, multi-resolution tile rendering, text search highlights, PDF links, bookmarks, thumbnails, fast scroll, direct-page navigation, and a stable state API.

## Status

`0.12.0-SNAPSHOT` describes the legacy Android viewer. For the current multiplatform release, see the [PdfX README](../README.md) and [reader backend guide](reader-backends.md).

## Requirements

- Android minSdk 21
- JDK 17
- Jetpack Compose

## Modules

| Module | Purpose |
| --- | --- |
| `pdf-core` | Immutable sources, renderer contracts, errors, and events. No Compose dependency. |
| `pdf-renderer` | Android `PdfRenderer` implementation and safe temporary-source handling. |
| `pdf-compose` | `PdfViewer`, state, gestures, lazy rendering, cache, and Compose integration. |
| `pdf-renderer-pdfbox` | Optional Apache-2.0 PdfBox renderer for Android 21–34; adds PdfBox and Bouncy Castle only when selected. |
| `pdf-network` | Optional HTTP(S) download and private disk-cache decorator for a local renderer. |
| `sample` | Consumer demo that uses the Android platform renderer on every supported API level. |

## Quick start

Once published, the consumer dependency will be `io.github.ahmadrahahleh.pdfviewer:pdf-compose`.

```kotlin
val state = rememberSaveablePdfViewerState()

PdfViewer(
    document = PdfDocumentSource.Uri(uri),
    state = state,
    modifier = Modifier.fillMaxSize(),
)
```

The local source types currently supported are:

```kotlin
PdfDocumentSource.File(file)
PdfDocumentSource.Uri(uri)
PdfDocumentSource.Bytes(bytes)
PdfDocumentSource.Stream { inputStream }
PdfDocumentSource.Asset("documents/book.pdf")
PdfDocumentSource.Resource(R.raw.book)
```

`Stream` must create a new, readable stream each time the document is opened. Non-file sources are copied to the app cache directory so the Android renderer always receives a seekable file descriptor; those temporary files are deleted when the viewer closes the document.

`PdfDocumentSource.Url` is available through the optional network module, described below. It is intentionally rejected by local renderers until they are wrapped with `PdfNetworkRenderEngine`.

## Viewer behavior

Version 0.12 provides continuous or paged documents in both directions, lazy composition, nearby-page prefetching with visible-page priority, duplicate-render coalescing, bounded bitmap caches, low-resolution previews, multi-resolution tile rendering for large pages, pinch zoom, double-tap zoom, paged-mode pan, fast navigation, loading/error state, retry, custom content slots, state restoration, thumbnails, and one-time events. On Android API 35+, the platform also provides highlighted text search, word selection, and PDF links. Pages can be fit to width, height, viewport, or a caller-provided scale. Whole-page render requests are capped at 8,388,608 pixels to prevent a large zoom from allocating an unbounded bitmap.

```kotlin
PdfViewer(
    document = PdfDocumentSource.Uri(uri),
    state = state,
    config = PdfViewerConfig(
        scrollDirection = PdfScrollDirection.Vertical,
        readingDirection = PdfReadingDirection.Auto,
        pageMode = PdfPageMode.Continuous,
        pageFit = PdfPageFit.Width,
        minZoom = 1f,
        maxZoom = 5f,
        preloadPages = 1,
        maxCacheSizeMb = 64,
        maxThumbnailCacheSizeMb = 8,
        enableLowResolutionPreview = true,
        previewRenderScale = 0.25f,
        enableTileRendering = true,
        tileRenderingThresholdPixels = 4_194_304L,
        tileSizePx = 512,
        maxVisibleTiles = 16,
        pageSpacing = 8.dp,
        viewportBackgroundColor = Color(0xFF2B2B2B),
        enableTextSearch = true,
        enableTextSelection = true,
        enableLinkInteraction = true,
        enableOutline = true,
    ),
    loading = { MyLoading() },
    error = { throwable, retry -> MyError(throwable, retry) },
)
```

`PdfPageMode.Continuous` is the Chrome-style reading mode: it uses one lazy document surface,
keeps the content below the two-finger centroid fixed while zooming, supports diagonal one-finger
panning while zoomed, and draws `pageSpacing` over `viewportBackgroundColor` so adjacent pages
stay visually separate. `PdfPageMode.SinglePage` and `PdfPageMode.PageSnap` remain available when
the host intentionally wants a one-page pager.

### Arabic and RTL reading

The library includes Arabic resources for all built-in loading, error, navigation, page, and
thumbnail descriptions. `PdfReadingDirection.Auto` (the default) follows Compose's current layout
direction: an Arabic/RTL host reverses horizontal continuous reading, page snapping, and the
thumbnail rail. Numeric page entry and the page indicator intentionally remain left-to-right so
page numbers are unambiguous.

Override the host direction when the document itself needs a fixed order:

```kotlin
val config = PdfViewerConfig(
    scrollDirection = PdfScrollDirection.Horizontal,
    readingDirection = PdfReadingDirection.RightToLeft,
)

PdfThumbnailList(
    state = state,
    readingDirection = config.readingDirection,
)
PdfFastScroll(
    state = state,
    readingDirection = config.readingDirection,
)
```

### Rendering priority and prefetching

The renderer has one priority queue per open document. A visible page always runs before queued
prefetches. The configured `preloadPages` are scheduled in forward order (next page before the
previous page), and a viewport, zoom, or layout change replaces the speculative window so stale
queued work is cancelled. If an obsolete prefetch is already rendering, a newly visible page
cancels it before the next request starts. This keeps fast scrolling responsive while preserving
deduplication and the bitmap-cache budget.

### Large pages: preview and visible tiles

Each visible page can first show a low-resolution bitmap, then replace it with the configured
whole-page quality. When a laid-out page exceeds `tileRenderingThresholdPixels` (4 Mi pixels by
default), and the selected backend implements `PdfTiledDocument`, the viewer keeps the preview and
renders only the tiles intersecting the viewer viewport. It never schedules a full-resolution
whole-page bitmap for that case. Tiles are 512 × 512 layout pixels by default and are capped to 16
simultaneously visible tiles; their maximum ARGB working set must fit inside `maxCacheSizeMb`.

Both built-in renderers implement the tile contract: the Android framework backend renders each
tile with a translated matrix, while the optional PdfBox backend temporarily restricts its page
crop box under the document mutex. PdfBox also maps 0/90/180/270-degree pages into visual tile
coordinates. Each visible tile can first show a bounded low-resolution level before its requested
quality arrives. A zoomed paged reader supports two-dimensional drag pan without stealing the
normal page swipe when at minimum zoom. For normal pages—or when a custom backend has no tile
capability—it retains the safe capped whole-page path.

Large-document validation is split into fast unit tests (tile bounds, preview dimensions, and the
memory budget) and device validation that needs redistributable PDFs. See
[the large-PDF test protocol](testing/large-pdf-validation.md) before a production release.

### PDF links, bookmarks, thumbnails, and direct-page navigation

Link hit regions are loaded only for composed pages. An internal PDF link moves directly to its
destination without animating through intermediate pages. An external link is never opened by the
library: it is delivered to both `onLinkClick` and `PdfEvent.LinkClicked`, so the consuming app can
apply its own URL policy.

```kotlin
PdfViewer(
    document = PdfDocumentSource.Uri(uri),
    state = state,
    onLinkClick = { link ->
        if (link is PdfLink.External) openUriInMyApp(link.uri)
    },
)
```

Android's platform backend reads external and in-document links on API 35+. The platform API has
no bookmark/outline contract. `PdfViewerState.capabilities` exposes the effective availability of
search, selection, link interaction, and outline after applying both `PdfViewerConfig` and the
current renderer. On Android 21–34, enabling an unavailable feature is a deliberate no-op: the
viewer does not query the renderer and no unsupported-feature error is shown. Use the capability
flags to hide related controls.

`PdfOutline`, `PdfThumbnailList`, `PdfPageNavigator`, `PdfPageIndicator`, and `PdfFastScroll` are optional Compose
building blocks. Thumbnails render at low quality into a separate 8 MiB LRU cache by default, so
they cannot displace the visible-page cache. The number entry uses `jumpToPage`, which scrolls or
pages directly instead of animating across a long document.

```kotlin
Column {
    PdfPageNavigator(state)
    PdfThumbnailList(state)
    PdfOutline(state)
}
```

`PdfOutline` loads after a document becomes ready. Its item callback supplements the built-in
in-document navigation. Place `PdfFastScroll(state)` over the viewer's trailing edge for a
draggable thumb and live low-quality preview.

### Styling optional controls

The viewer itself is intentionally toolbar-free. Build a fully custom reader UI from
`PdfViewerState`, or style the supplied loading/status/navigation/outline components together:

```kotlin
PdfViewerTheme(
    style = PdfViewerUiStyle(
        statusTextStyle = MaterialTheme.typography.bodyLarge,
        pageIndicatorTextStyle = MaterialTheme.typography.labelLarge,
        pageNavigatorTextStyle = MaterialTheme.typography.labelLarge,
        outlineTextStyle = MaterialTheme.typography.bodyMedium,
        searchTextStyle = MaterialTheme.typography.bodyMedium,
        searchStatusTextStyle = MaterialTheme.typography.labelMedium,
        searchBorderColor = MaterialTheme.colorScheme.outline,
        searchActionColor = MaterialTheme.colorScheme.primary,
        fastScrollTrackColor = Color(0x33000000),
        fastScrollThumbColor = Color(0x99000000),
    ),
) {
    PdfViewer(document = source, state = state)
    PdfPageIndicator(state)
}
```

`PdfViewerConfig` remains responsible for rendered-page color, spacing, corners, highlights,
zoom, Tiles, and cache limits. The optional controls never impose a Material dependency on the
library.

### Password-protected PDFs

The built-in Android renderer can open a password-protected PDF only on Android API 35 or later. The viewer reports `PdfLoadState.PasswordRequired` and calls the `passwordRequired` slot. The host owns the input UI and submits a `CharArray`; the viewer copies and clears its copy after the opening attempt and never saves or logs it.

```kotlin
PdfViewer(
    document = PdfDocumentSource.Uri(uri),
    passwordRequired = { wasInvalid, submit ->
        PasswordPrompt(
            showInvalidPassword = wasInvalid,
            onPasswordConfirmed = { value -> submit(value.toCharArray()) },
        )
    },
)
```

On API 21–34, the platform renderer cannot open password-protected PDFs. This is a document-open
limitation rather than an optional viewer control, so it remains an explicit opening error.

### Explicit PdfBox renderer (advanced compatibility only)

The Android framework renderer is the default on every supported API level. PdfBox is not selected
automatically. If an application explicitly accepts its compatibility and fidelity trade-offs, add
the optional artifact and construct `PdfBoxPdfRenderEngine` itself. It is not a transitive dependency
of `pdf-compose`.

```kotlin
dependencies {
    implementation("io.github.ahmadrahahleh.pdfviewer:pdf-renderer-pdfbox:<version>")
}

val engine = remember(context) { PdfBoxPdfRenderEngine(context) }

PdfViewer(
    document = PdfDocumentSource.Uri(uri),
    renderEngine = engine,
)
```

The backend uses PdfBox-Android `2.0.27.0` (Apache-2.0) with Bouncy Castle transitively. Keep it optional, include its third-party notices in a published application, and establish a dependency-update policy before a production release that parses untrusted PDFs. Its Android renderer has a fidelity limitation for some isolated PDF transparency groups. Some ICC-based image documents also trigger an invalid-crop error while PdfBox-Android is subsampling images. The library catches that exact failure, retries the render, and disables image subsampling for that opened document; it remains usable, with a possible memory/performance cost. Retain representative rendering fixtures if you explicitly opt in to this renderer.

### Remote HTTP(S) PDFs and disk cache

Remote loading is opt-in. Add `pdf-network`, wrap the local engine, and use `PdfDocumentSource.Url`. The wrapper downloads the file into the application's private cache and then delegates to the selected local renderer.

```kotlin
dependencies {
    implementation("io.github.ahmadrahahleh.pdfviewer:pdf-network:<version>")
}

val localEngine = remember(context) { AndroidPdfRenderEngine(context) }
val networkEngine = remember(context, localEngine) {
    PdfNetworkRenderEngine(
        context = context,
        delegate = localEngine,
        config = PdfNetworkConfig(
            maxCacheSizeBytes = 128L * 1024L * 1024L,
            maxDownloadBytes = 50L * 1024L * 1024L,
            cacheParentDirectory = context.filesDir,
            cacheDirectoryName = "remote-pdfs",
        ),
    )
}

PdfViewer(
    document = PdfDocumentSource.Url(
        url = "https://example.com/documents/guide.pdf",
        headers = mapOf("Authorization" to "Bearer short-lived-token"),
    ),
    renderEngine = networkEngine,
)
```

`pdf-network` declares `INTERNET`. Its defaults are deliberately conservative: HTTPS only, a 50 MiB per-download limit, a 128 MiB private disk cache, a 24-hour freshness window, and at most five redirects. Cross-origin redirects are rejected by default. If an app explicitly permits them, `Authorization`, `Cookie`, and `Proxy-Authorization` are removed before the redirected request. The downloaded response must contain a PDF header in its first 1,024 bytes.

The network wrapper sends `Range` requests when possible, preserves an interrupted `.part` file
only when it has a matching ETag, and uses `If-Range` to resume safely. Stale cached files are
conditionally revalidated through `If-None-Match` (or `If-Modified-Since` when no ETag exists); a
`304 Not Modified` keeps the existing file. Hosts may render progress without exposing URLs or
request headers:

```kotlin
val networkState by networkEngine.downloadState.collectAsState()
when (networkState) {
    is PdfRemoteDownloadState.Downloading -> ShowDownloadProgress(networkState)
    PdfRemoteDownloadState.Revalidating -> ShowCheckingCache()
    else -> Unit
}
```

The bundled Android and PdfBox renderers still require a complete seekable local file, so this is
progressive *download feedback*, not page rendering before the whole PDF is available. True
linearized/range-backed page display requires a different random-access renderer architecture.

The cache key incorporates the URL and supplied header values without writing either in plaintext.
By default the cache lives under `context.cacheDir`. Set `cacheParentDirectory = context.filesDir`
to retain it outside normal cache eviction; the library still creates and owns only its
`cacheDirectoryName` child folder. A stale cached PDF is used after a download failure by default;
set `allowStaleCacheOnNetworkFailure = false` when freshness is mandatory. The app may call
`networkEngine.clearCache()` from a coroutine to delete every file owned by this module, or remove
one remote PDF and its resume metadata with `networkEngine.removeCachedPdf(source)`.

### Text and search

`PdfViewerState` owns a cancellable document-wide search whose results are bounded to 1,000 by default. A newer call wins over an older in-flight call. Invoke it from an event coroutine, rather than directly while composing:

For the common reader UI, use the built-in `PdfSearchBar`. It supplies an accessible query field,
keyboard Search action, progress, result count, clear, and previous/next controls. It is invisible
when the active renderer does not offer text search, so it is safe to include on API 21–34 too:

```kotlin
PdfViewer(document = source, state = state)
PdfSearchBar(state = state)
```

The component takes its typography and colors from `PdfViewerTheme`. For a fully custom reader,
the lower-level state API remains available:

```kotlin
val searchState by state.searchState.collectAsState()

Button(onClick = { scope.launch { state.search(query) } }) {
    Text("Search")
}
```

`PdfSearchState.Results` contains page-local `PdfSearchMatch` objects. Android 35+ platform results and PdfBox results both carry PDF-point bounds used by the highlight layer. PdfBox derives bounds from its character positions, including its visual transform for rotated pages.

Each completed search selects its first retained match without forcing navigation. Use
`nextSearchResult()`, `previousSearchResult()`, or `selectSearchResult(index)` from a coroutine to
make that match active and navigate to its page; next/previous wrap around. `Searching` reports
the number of scanned pages at a bounded cadence, so a custom UI can show progress without a
recomposition for every page.

```kotlin
when (val result = searchState) {
    is PdfSearchState.Searching -> Text(
        "${result.scannedPageCount} / ${result.totalPageCount}",
    )
    is PdfSearchState.Results -> {
        Text("${(result.selectedResultIndex ?: -1) + 1} / ${result.matches.size}")
        Button(onClick = { scope.launch { state.previousSearchResult() } }) { Text("Previous") }
        Button(onClick = { scope.launch { state.nextSearchResult() } }) { Text("Next") }
    }
    else -> Unit
}
```

Search bounds are now rendered as an overlay above the page bitmap on Android 35+. The color is configurable and follows page size and zoom automatically:

```kotlin
PdfViewer(
    document = PdfDocumentSource.Uri(uri),
    state = state,
    config = PdfViewerConfig(
        searchHighlightColor = Color(0x66_FFD54F),
    ),
)
```

The active result is drawn above the other results and can be customized with
`PdfViewerConfig(activeSearchHighlightColor = Color(0xCC_F57C00))`.

### Text selection and copy

Long-press a rendered page to select the nearest word. The viewer draws the selected word above the
page bitmap and exposes the result through `PdfViewerState.selectionState`. Android's platform
renderer implements it on API 35+, while the optional PdfBox backend implements it on API 21–34
by capturing character positions. The host owns the clipboard interaction:

```kotlin
val selectionState by state.selectionState.collectAsState()

if (selectionState is PdfSelectionState.Selected) {
    Button(
        onClick = {
            state.copySelectionTo { selectedText ->
                copyToMyAppClipboard(selectedText)
            }
        },
    ) {
        Text("Copy selection")
    }
}
```

`copySelectionTo` returns `false` when no text is selected. Selection is deliberately limited to
one word on one page for this release. Drag handles, multi-word ranges, keyboard selection,
rotated text, and dedicated RTL text-selection behavior remain future work. Customize the overlay with
`PdfViewerConfig(selectionHighlightColor = Color(0x66_90CAF9))`.

Pages are zero-based in `PdfViewerState` (`goToPage(0)` opens the first page). User-facing page descriptions are one-based.

## Build and test

Run these commands from this repository only:

```bash
./gradlew clean build
./gradlew test
```

The root project contains no `:app` module and no dependency on `Awn.Android` or another consumer project.

## Publishing

Every library module declares a release Maven publication with sources. Publishing credentials are intentionally not included. Local validation is available with:

```bash
./gradlew publishToMavenLocal
```

Repository coordinates, signing, and the final license must be selected before any public Maven Central release.

## License

No public license has been selected yet. This repository currently grants no publication or redistribution rights; choose a license before release.
