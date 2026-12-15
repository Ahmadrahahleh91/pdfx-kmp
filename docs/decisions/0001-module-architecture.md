# 0001: Three real modules for the first vertical slice

## Status

Accepted

## Decision

The first release contains only `pdf-core`, `pdf-renderer`, and `pdf-compose`.

- `pdf-core` owns source models, contracts, errors, and no Compose types.
- `pdf-renderer` owns the Android framework backend and all `Context`/file-descriptor work.
- `pdf-compose` owns composables, gestures, viewport state, scheduling, and the default backend wiring.
- `sample` is a consumer and cannot be a dependency of a library module.

Optional features are intentionally absent until their implementation is real. This avoids an artifact graph of empty modules and prevents OCR, annotation, forms, or network dependencies from being transitively installed for basic viewing.

## Consequences

The v0.1 artifact graph is small and build-isolated. Adding text, search, annotations, forms, OCR, or remote download later requires a new module only when it has a working vertical slice and tests.
