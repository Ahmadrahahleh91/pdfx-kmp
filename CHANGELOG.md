# Alpha03 — iOS compile hotfix

- Disambiguate coroutine cancellation in the shared and legacy iOS downloaders.
- Use Kotlin/Native integral PDFKit display-mode and direction constants and a UIKit grayscale initializer.
- No dependency or public API changes. iOS compilation requires validation on macOS/Xcode.

# Alpha03 — development snapshot

- Optional platform PDF viewers with shared Compose fallback.
- Shared Ktor/Okio download manager, document cache, safe resume and progress.
- Optional raster disk cache, cache diagnostics and double-tap animation.
- Native comparison, remote and performance catalog examples.
- Full platform build and device validation pending. See the [reader backend guide](docs/reader-backends.md).

# Changelog

## 0.13.0-alpha02 — advanced PDF features

- Match the abstract Android Uri.toString contract without changing the Android typealias.
- Add PDFKit-backed text search, word selection, internal/external links and document outline on iOS, with Core Graphics rasterization retained.
- Add optional iOS HTTPS-to-temporary-file streaming with progress and cleanup.
- Add Catalog examples, PDFBox selection on Android, nested outline dialog, copy/clear selection and collapsible search.
- Add native acceptance tests; full native build and execution remain pending.


## 0.13.0-alpha01 — focal-point zoom fix

- Anchor continuous pinch zoom to the page under the fingers, including signed scroll offsets.
- Keep a stable pointer viewport and persist the focal pan in both continuous and paged modes.
- Defer high-resolution tile rendering and adjacent-page prefetch during pinch; retain a preview.
- Correct unclipped page bounds for tile mapping and horizontal RTL direction.
- Add focal-point arithmetic regression tests; native device validation is pending.

## 0.13.0-alpha01 — KMP migration

- Shared PDF contracts, Compose viewer and rendering scheduler.
- Native Core Graphics renderer for iOS, existing Android renderers preserved.
- Material 3 reader, shared catalog, fixture and snapshot helpers.
- Initial KMP build/device validation pending. See docs/KMP-MIGRATION.md.

Previous Android releases: docs/ANDROID-CHANGELOG.md.

### iOS raster zoom follow-up

- Normalize the PDF crop and rotation before explicitly scaling the raster, including tiles.
- Use the tapped point for double-tap zoom and the viewport center for public zoom commands.
- Place tiles using physical coordinates in RTL as well as LTR.
- Add raster geometry regression tests; device rendering and gesture testing remain required.
