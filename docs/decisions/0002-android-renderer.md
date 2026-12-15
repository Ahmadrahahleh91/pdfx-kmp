# 0002: Android framework PdfRenderer backend for v0.1

## Status

Accepted

## Decision

Use `android.graphics.pdf.PdfRenderer` for the initial backend, behind `PdfRenderEngine` and `PdfDocument` contracts.

All non-file sources are materialized to a temporary file in the app cache directory before opening. This gives the renderer a seekable `ParcelFileDescriptor` and means streams and content URIs do not retain an Activity context. The temporary file, descriptor, renderer, and opened pages are closed when the composable's document session ends.

## Consequences

The initial viewer supports Android API 21+ and is suitable for basic rendering. Password submission, text extraction, search, annotations, form editing, and richer modern framework APIs are intentionally deferred because this backend slice does not implement them end to end.
