# Decision 0005: Isolate remote PDF downloads in an optional module

## Context

The core and renderer modules accept local, repeatable document sources. Giving those modules an
implicit network implementation would add `INTERNET` permission, transport policy, caching,
credential handling, and a new attack surface to every consumer, including consumers that only
open user-picked local PDFs.

Remote PDFs also need a seekable file for Android's `PdfRenderer`. The library must avoid
unbounded downloads, accidental cleartext transport, credential forwarding to unrelated hosts,
and content mistakenly treated as a PDF.

## Decision

`pdf-core` exposes the immutable `PdfDocumentSource.Url` value, but it does not open network
connections. `pdf-network` provides `PdfNetworkRenderEngine`, an optional decorator around an
existing local `PdfRenderEngine`. When it receives a URL source, it downloads a validated PDF to
the app-private cache and delegates using `PdfDocumentSource.File`. All other sources pass through
unchanged.

The default policy is HTTPS-only and applies connect/read timeouts, a 50 MiB per-file limit, a
128 MiB bounded cache, and a 24-hour freshness duration. Redirects are handled manually, limited
to five, and blocked when they cross an origin. If an application opts into cross-origin redirects,
the decorator removes `Authorization`, `Cookie`, and `Proxy-Authorization` headers. The cache key
is a SHA-256 digest of the URL and the supplied headers; neither is written to cache filenames or
metadata. The response must contain `%PDF-` within its first 1,024 bytes.

## Consequences

- Local-only consumers keep no network dependency or `INTERNET` permission.
- Apps use the Android platform renderer on every supported API by default and can apply the same
  network decorator around it. An app that explicitly opts into PdfBox can wrap that renderer too.
- Remote PDFs are currently fully downloaded before rendering. There is no streaming viewer, HTTP
  range loading, resume support, ETag validation, or application-wide shared download manager.
- Applications should use short-lived credentials and select an explicit cache/freshness policy
  for sensitive or highly dynamic documents.
