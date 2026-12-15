# Decision 0006: Preview first, then render only visible high-resolution tiles

## Context

Rendering a complete page at high zoom produces a large ARGB bitmap. Lowering the quality to a
fixed whole-page pixel cap prevents an immediate out-of-memory failure, but it makes maps,
engineering drawings, and image-heavy pages visibly soft. Prefetching that same high-resolution
whole page amplifies the cost when a reader scrolls quickly through a large document.

## Decision

The viewer now renders a small whole-page preview first. A normal page then receives its requested
whole-page bitmap. If the laid-out page exceeds the configurable tile threshold, the viewer keeps
the preview and requests only the tiles that intersect its visible viewport. It suppresses
full-resolution whole-page prefetch for those pages.

The `PdfTiledDocument` capability keeps region rendering explicit. Android's `PdfRenderer` renders
a tile with a scaled, translated matrix. PdfBox temporarily applies the tile as a crop box while
holding the document mutex, renders it, and restores the original crop box before releasing the
mutex. This lets the optional 21–34 backend follow the same bounded policy without a transitive
performance dependency.

The default policy uses 512 px tiles, at most 16 concurrently visible tiles, and a 4 Mi-pixel
threshold. `PdfViewerConfig` rejects a tile working set that would exceed the configured bitmap
cache capacity.

## Consequences

- Large pages become sharp where the user is looking without allocating a full high-zoom bitmap.
- A small preview avoids a blank page while high-resolution tiles arrive.
- Tiles are keyed by page, source bounds, output size, and quality, so scheduler deduplication and
  the existing cache continue to apply.
- Rotated-page tile geometry, multi-resolution pyramids, instrumentation benchmarks, and physical
  large-PDF fixtures remain separate work. The production validation procedure is documented in
  `docs/testing/large-pdf-validation.md`.
