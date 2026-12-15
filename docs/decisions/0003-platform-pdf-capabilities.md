# Decision 0003: Platform PDF capabilities and optional backends

## Context

The library has a `minSdk` of 21 and currently uses Android's framework `PdfRenderer`. Basic rendering is available at that minimum. Password loading, text extraction, search, and selection are newer platform capabilities: the relevant APIs are available on Android API 35 and also through S Extension 13 where the platform exposes them.

An API surface that promises those features on every supported device while only delegating to the framework renderer would be misleading.

## Decision

- Keep the baseline renderer dependency-free and usable on API 21+ for local rendering.
- Expose the real password opening path through framework `PdfRenderer` on API 35+.
- Make Android's framework renderer the default on every supported Android API level. It is the only renderer used by the sample application.
- Keep `pdf-renderer-pdfbox` explicit-only. It is Apache-2.0 with a larger Java dependency graph (including Bouncy Castle), and is never selected automatically by `PdfRenderEngines.platformFirst(context)`.
- Expose text/search and selection as API-35 platform capabilities by default. `PdfViewerConfig` turns a requested feature into a safe no-op when the current renderer or Android version does not support it, and `PdfViewerState.capabilities` enables consumers to hide the related controls.
- Do not create public forms, annotation, or editing APIs until they have an end-to-end renderer implementation and tests.
- Treat a future renderer that covers API 21–34 as an optional backend module. Its binary size, security update policy, licence, native ABI impact, and redistribution terms must be approved before adoption.

## Consequences

Apps use the lightweight framework renderer by default on API 21+. On API 21–34, rendering, tiles, thumbnails, and navigation remain available, while platform password opening, text/search, selection, links, and outline are unavailable. Optional controls are ignored without errors and can be hidden through `PdfViewerState.capabilities`. Password-protected documents are an exception because the renderer cannot open the document at all, so they continue to return a clear opening error. PdfBox remains available only for applications that choose its explicit compatibility trade-offs. Advanced text interaction such as range handles and multi-word selection remains absent rather than being exposed as a fake API.

## References

- [Android `PdfRenderer.Page`](https://developer.android.com/reference/android/graphics/pdf/PdfRenderer.Page) documents text extraction, search, and selection as API 35 APIs.
- [Android `PdfPageTextContent`](https://developer.android.com/reference/android/graphics/pdf/content/PdfPageTextContent) documents S Extension 13 availability for text content.
