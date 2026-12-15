# 0007: Capability-based interactive PDF navigation

## Status

Accepted.

## Context

Links, bookmarks, thumbnails, and long-document navigation add useful reader behavior, but the
Android framework exposes different metadata on different API levels. Opening external URIs inside
a rendering library would also silently bypass a consuming app's navigation and security policy.

## Decision

`pdf-core` declares optional `PdfLinkDocument` and `PdfOutlineDocument` capabilities rather than
making links or bookmarks mandatory on every renderer. The viewer queries links only for currently
composed pages. Internal destinations use a non-animated page request. External URIs are emitted to
the host through a callback and `PdfEvent`; the library does not dispatch an intent or open a URL.

The Android framework renderer implements links on API 35+. PdfBox implements links and outline
extraction. The platform backend does not pretend to provide an outline where Android has no API.

Thumbnail rendering uses low quality and a separate, bounded LRU cache. Direct page entry uses a
non-animated navigation request. A drag thumb with a continuously rendered preview is deferred
until it can be designed and tested without undermining large-document memory limits.

## Consequences

- Consumers select PdfBox explicitly if bookmark support is essential on API 35+.
- External links remain safe by default because the host owns scheme validation and dispatch.
- The visible page cache remains protected from thumbnail eviction.
- The public API can grow with renderer capabilities without forcing every custom renderer to parse
  navigation metadata.
