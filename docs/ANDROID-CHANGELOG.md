# Changelog

All notable changes are documented here.

## 0.12.0-SNAPSHOT

### Added

- Chrome-style continuous vertical interaction: live centroid-anchored pinch in/out, diagonal
  one-finger panning while zoomed, and a configurable dark viewport behind fixed page gaps.
- A multi-touch input regression test that captures zoom-in before/after release, zoomed pan,
  zoom-out before/after release, and the separator between adjacent pages.
- `pdf-network` range requests, ETag/Last-Modified cache revalidation, bounded ETag-validated resume files, and non-sensitive `PdfRemoteDownloadState` progress.
- PdfBox visual page dimensions and tile-coordinate conversion for 90/180/270-degree page rotation.
- Two-level visible tile rendering: a low-resolution tile is shown before its requested quality.
- Two-dimensional pan for a zoomed paged reader, while minimum-zoom page swipes remain available.
- `PdfFastScroll`, a draggable page thumb with a low-quality live thumbnail preview.
- Character-position bounds for PdfBox search matches, enabling the existing Compose highlight layer on Android 21–34.
- A PdfBox-Android compatibility retry for ICC-based image documents whose subsampled decode computes an invalid bitmap crop; only the affected document switches to full-resolution image decoding.
- Android `PdfRenderer` is now the default renderer on every supported Android API level; PdfBox is explicit-only and is removed from the sample application.
- `PdfViewerConfig` feature flags and `PdfViewerState.capabilities`, which turn unavailable text search, selection, links, and outline features into safe no-ops and allow hosts to hide their controls.
- Sample controls for optional HTTPS remote loading and download-state feedback, outline, thumbnail rail, direct page entry, fast scroll, and safe external-link reporting.

### Limitations

- The remote wrapper reports progressive download state, but the bundled renderers open only after a complete local seekable PDF is available. Linearized page rendering over an incomplete range-backed file is not claimed.
- Device validation still requires a large 500+ page fixture and a fixture containing a 90-degree rotated page.
- PdfBox-Android does not fully rasterize isolated PDF transparency groups. It is no longer selected automatically; applications that explicitly opt in must retain fixture-based rendering QA.
- The ICC-image compatibility retry favors correctness over memory and speed for that one opened document because PdfBox image subsampling stays disabled after its first invalid-crop failure.

## 0.11.0-SNAPSHOT

### Added

- Backend-neutral `PdfLinkDocument`, `PdfOutlineDocument`, `PdfLink`, `PdfDestination`, and immutable bookmark contracts.
- API 35+ Android-framework link extraction for URI and in-document destinations, plus PdfBox link extraction for Android 21–34.
- PdfBox outline/bookmark extraction, including nested items and page destinations.
- Tap activation for rendered-page links. Internal links navigate directly; external links emit `PdfEvent.LinkClicked` and the `PdfViewer(onLinkClick = …)` callback for host-controlled handling.
- Optional `PdfOutline`, `PdfThumbnail`, `PdfThumbnailList`, `PdfPageNavigator`, and `PdfPageIndicator` Compose components.
- A separate configurable 1–32 MiB thumbnail LRU cache (8 MiB default), low-quality thumbnail rendering, and non-animated `jumpToPage` navigation.
- Unit coverage for direct jumps, outline navigation, external-link events, navigation-contract validation, and the thumbnail-cache configuration.

### Limitations

- Android's API 35 `PdfRenderer` exposes links but not a bookmark/outline API. Use `PdfBoxPdfRenderEngine` explicitly where a PDF outline is required on API 35+.
- The library deliberately does not open external URIs. Consumers must validate and dispatch them according to their own security and UX policy.
- A draggable fast-scroll thumb with an attached live thumbnail preview is future work.

## 0.10.0-SNAPSHOT

### Added

- `PdfTiledDocument`, `PdfPageRegion`, and tile request/result contracts for backend-neutral partial-page rendering.
- Real tile rendering in both bundled backends: Android `PdfRenderer` uses a translated matrix and PdfBox renders a temporarily cropped page under its existing document mutex.
- A low-resolution visible-page preview followed by the requested full quality, plus viewport-intersecting Tiles for pages over the configurable 4 Mi-pixel threshold.
- Bounds for Tiles: configurable 256–1,024 px tile size, 1–32 simultaneous visible Tiles, and validation that their maximum ARGB working set fits the configured bitmap cache.
- Unit tests for preview dimensions, large-page tile planning, tile bounds, and memory-budget validation; a device large-PDF validation protocol.

### Limitations

- Macrobenchmark, leak checks, and physical 50 MiB / 500+ page PDFs are not bundled because this repository does not yet contain licensed redistributable fixtures or a device test setup.
- Tile geometry for rotated pages, multi-resolution tile pyramids, and in-page drag panning for paged mode remain future work.

## 0.9.0-SNAPSHOT

### Added

- Optional `pdf-network` artifact with `PdfNetworkRenderEngine`, a decorator that materializes `PdfDocumentSource.Url` into the app-private cache before delegating to any local renderer.
- Bounded HTTP(S) download policy: HTTPS by default, connect/read timeouts, 50 MiB per-download limit, five manual redirects, PDF-header validation, and a 128 MiB LRU-style disk cache with a 24-hour freshness window.
- Redirect protection: cross-origin redirects are disabled by default and sensitive request headers are stripped if an app explicitly enables them.
- Network policy unit tests for cleartext rejection, redirect handling, credential stripping, and cache-key isolation.

### Limitations

- Remote PDFs are fully downloaded before opening; HTTP range requests, streaming display, resumable downloads, and cache revalidation with ETags are future work.

## 0.8.0-SNAPSHOT

### Added

- Per-document render queue that serves visible pages ahead of all speculative work.
- Forward-first prefetch ordering, atomic replacement of the prefetch window, and cancellation of obsolete queued or active prefetch work.

### Limitations

- Rendering remains whole-page and bounded by the existing pixel cap. Tile rendering and low-resolution previews are not implemented yet.

## 0.7.0-SNAPSHOT

### Added

- `PdfSearchState.Searching` progress, an active search-result index, and selected-match access.
- `selectSearchResult`, `nextSearchResult`, and `previousSearchResult`; navigating between results wraps around and requests the matching page.
- A distinct `PdfViewerConfig.activeSearchHighlightColor` layer and `PdfEvent.SearchResultSelected`.
- Search controls and progress in the standalone sample application.

## 0.6.0-SNAPSHOT

### Added

- Page-local `PdfTextSelection`, `PdfTextPoint`, and `PdfSelectableTextDocument` contracts.
- Long-press word selection in `PdfViewer`, visual selection highlights, `PdfSelectionState`, and a host-owned `copySelectionTo` callback.
- Framework word selection on Android 35+ and PdfBox character-position word selection on Android 21–34.
- Configurable `PdfViewerConfig.selectionHighlightColor` and `PdfEvent.TextSelected`.

### Limitations

- Selection is a single word on a single page. Range drag handles, keyboard/mouse selection, rotated text, and dedicated RTL selection behavior are not implemented yet.
- PdfBox still does not expose geometric bounds for document-search results, so API 21–34 search matches do not receive visual search highlights.

## 0.5.0-SNAPSHOT

### Added

- Visual search highlights above the rendered page bitmap when search matches contain PDF-point bounds.
- Configurable `PdfViewerConfig.searchHighlightColor`.

### Limitations

- Visual highlights are available with platform search on Android 35+ only. PdfBox search results remain text-only until character-position geometry is implemented.

## 0.4.0-SNAPSHOT

### Added

- Backend-neutral `PdfTextDocument`, text content, bounds, and search-match contracts.
- Text extraction and page-local search in Android's renderer on API 35+.
- Text extraction and page-local search in the optional PdfBox renderer on API 21–34.
- Cancellable, document-wide `PdfViewerState.search` with a bounded `PdfSearchState` result.

### Limitations

- Only API 35+ platform search results contain geometry for visual highlights.
- Text selection, copying, and the visual text/highlight layer are intentionally not exposed yet.

## 0.3.0-SNAPSHOT

### Added

- Optional `pdf-renderer-pdfbox` module based on PdfBox-Android 2.0.27.0 (Apache-2.0).
- `PdfRenderEngines.platformFirst(context)`, which selects Android's renderer on API 35+ and PdfBox on API 21–34.

### Notes

- The optional module brings PdfBox and Bouncy Castle to the app that opts in; it is not a dependency of `pdf-compose`.
- Text, search, selection, and annotations are not claimed yet: their public contracts and end-to-end tests still need implementation.

## 0.2.0-SNAPSHOT

### Added

- Horizontal continuous scrolling and horizontal or vertical paged viewing.
- Single-page and page-snap modes, fit width/height/page/custom scale, and restored scroll offset/viewing mode.
- A strict render-pixel cap to bound bitmap allocation during zoom.
- Password-required state, retry, and a host-owned `CharArray` submission slot for Android API 35+.

### Limitations

- Password handling through the built-in renderer is API 35+ only.
- Text extraction, search, and selection remain intentionally absent until a backend policy covers the library's minSdk range.

## 0.1.0-SNAPSHOT

### Added

- Independent Gradle library repository with `pdf-core`, `pdf-renderer`, and `pdf-compose`.
- Local PDF sources, Android `PdfRenderer` backend, lazy Compose pages, caching, prefetching, zoom, state restoration, and a consumer-only sample.

### Known limitations

- This is not a published or stable artifact.
- For the current multiplatform release, see the [reader backend guide](reader-backends.md).
