# PDF reader backends and document caching

## Modules and use

- `pdf-platform-viewer` is optional; `PdfAdaptiveReader` selects `PdfViewerMode.Compose` or `Platform`. Apple uses PDFKit PDFView with its own native gestures, selection, navigation, search and outline. Android uses Jetpack `PdfViewerFragment` (1.0.0-alpha15), requiring an AppCompatActivity, API 31 and SDK extension 13. Build with `-PpdfxJetpackViewer=false` for the API 23+ catalog without Jetpack PDF; an unavailable platform reader falls back to Compose. Android native viewer owns its layout/search; not every Compose option maps to native behavior. Switching reader modes does not transfer exact zoom, scroll or search state. Native PDFKit search is synchronous; benchmark large documents before production use.
- `pdf-network` provides `PdfDownloadManager`, `KtorPdfRenderEngine`, `createPdfHttpClient()`. Both platforms share the same streaming, retry, cache and Range validation logic. OkHttp and Darwin are transport engines only. The old platform-specific downloader classes remain for source compatibility; the catalog uses the new shared downloader.
- `pdf-compose` keeps bounded L1 bitmap cache, supports an opt-in L2 raster/thumbnail PNG cache and diagnostics, and animates Double Tap. Rendering and prefetch are deferred during zoom.

```kotlin
// A directory supplied by the host app; one manager per dedicated directory.
val client = createPdfHttpClient()
val manager = PdfDownloadManager(client, cacheDirectory, PdfDownloadConfig())
// Reuse across screens. Close client at app shutdown.
PdfAdaptiveReader(
    document = PdfDocumentSource.Url("https://example.com/file.pdf"),
    viewerMode = PdfViewerMode.Platform,
    downloads = manager,
    modifier = Modifier.fillMaxSize(),
)
```

Use `KtorPdfRenderEngine(localRenderer, manager)` to load URLs with the existing `PdfReader` or `PdfViewer` API. `cacheDirectory` is an app-owned Okio Path. `PdfDownloadManager` accepts a custom Ktor HttpClient and filesystem. Ensure injected clients do not follow redirects or forward credentials to other origins; do not log authorization headers. The default transport rejects redirects. HTTP URLs are not accepted by this new downloader. Streaming writes chunks to disk, and the completed document is opened by the renderer; progressive page display before the download completes is not implemented.

## Document capabilities

- Android’s default `AndroidPdfRenderEngine` provides search, word selection and links on API 35+. For outlines or these features on older supported Android devices, use the optional PDFBox backend.
- On iOS, the shared renderer uses Core Graphics for rasterization and PDFKit for search, word selection, link annotations and outlines. Search needs a text layer. Document copy permissions can restrict text interactions.
- Shared-reader internal links jump to the destination page. The app handles external links through `onLinkClick`. An outline reflects the contents embedded in the PDF.

## Download and cache behavior

Default max file 50 MiB, L3 budget 250 MiB, local TTL 7 days, three concurrent transfers, two retry attempts. Strong ETag and validated Content-Range are required for safe resume; a server without a strong validator causes a full download. In-process cacheable requests for the same key are serialized/deduplicated. Cancellation closes the response and retains a resumable partial only when safe. File leases protect opened documents against eviction. `clearCache` skips active requests and leases; close readers first. `inspectCache()` reports managed file bytes/count plus hit/miss counters. Cache entries with validators are revalidated after TTL; offline stale reuse is configurable and excludes authorization/permanent/invalid PDF failures. The implementation is a document cache, not a complete RFC HTTP caching proxy. Response cache directives are handled conservatively, and positive server max-age is not used as a separate TTL. Header-bearing requests are not persistently cached without a non-secret account partition. Supply unique directories or namespaces per account and disable persistent cache for implicit credentials unless correctly partitioned. The cache is app-private, not independently encrypted. Do not share its directory between manager instances/processes. Header signature is checked before opening; complete structural validation is left to the PDF renderer.

`PdfRasterDiskCache(directory, documentRevision, maxBytes)` is optional. Set `PdfViewerConfig(rasterDiskCache = cache)` only for non-sensitive PDFs with immutable document revision, renderer identity and exclusive directory. L1 and L2 counters report managed cache contents, not the device's total memory. Use unique L2 namespaces for changed content/rendering.

## Catalog acceptance tests

1. Native vs Compose: compare the interactive PDF at the same page; pinch, double-tap, select words, navigate internal links, search and outline where supported. Verify Android native fallback on a device below the extension requirement. Native controls do not share all Compose settings.
2. Performance & diagnostics: 100-page document, enable raster cache in Tools, repeat page/thumbnail visits and inspect counters; toggle native versus Compose; run the 5-second frame-clock measurement during scrolling/zoom. This measures Compose callback cadence and longest gap, not actual GPU-presented FPS or total process memory. Use Android Studio profiler/Perfetto and Xcode Instruments for those.
3. Remote PDF: open a real HTTPS PDF, close/cancel, reopen; check cache hit and offline reopening. For resume, use a large test PDF from a server that supports strong ETag and byte ranges. Clear cache after closing the document. Network speed/progress are live; no simulated benchmark scores.
4. Verify different URLs can download concurrently via `PdfDownloadManager.acquire` and identical cacheable requests avoid duplicate transfers. See common MockEngine tests. Exercise cancellation, HTTP errors, changed ETag, cache eviction and password handling with both renderers.
5. Test Android content URIs, iOS raster scaling, page modes and RTL. Native Android layout is controlled by Jetpack; do not expect shared Layout/Tile/RTL controls to override it.
