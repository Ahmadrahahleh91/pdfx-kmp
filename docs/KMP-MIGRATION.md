# KMP migration notes — 0.13.0-alpha01

## Architecture decisions

- Keep the original `io.github.ahmadrahahleh.pdf` package and Android renderer, PDFBox and network sources. Reuse common viewer logic instead of building a second independent iOS viewer.
- `pdf-core` and `pdf-compose` are KMP. `pdf-renderer` and the optional legacy/network backends remain Android-specific; `pdf-renderer-ios` provides the Apple backend. Platform bitmap and source types are bridged via expect/actual. Core has no Compose dependency.
- Use Core Graphics on iOS without adding a proprietary PDF SDK. The first release uses PNG-encoded rasters; the cache budget estimates decoded plus encoded bytes. An iOS image decode/render performance benchmark and page rotation/tile alignment tests remain necessary.
- Keep renderer capabilities explicit: unsupported search, selection, links and outlines are not advertised on iOS. Optional network transport remains Android-only until a separate cross-platform downloader is validated.
- Android minSdk rises from 21 to 23 for this migration. iOS is ARM64 (device and simulator) only. Build versions follow the related PermissionX/FormX project structure. Maven publication has not been attempted.
- Original Android unit tests and instrumentation tests are retained. Original standalone sample and macrobenchmark are archived as source; their old tasks are not wired into the new default project.

## Verification performed in the migration environment

- Compiled shared core contracts, the plain Kotlin iOS adapter types, and synthetic fixture generators using the installed Kotlin JVM compiler with multiplatform smoke-test flags. This is not Kotlin/Native or Android compilation.
- Ran a JVM fixture smoke test. Opened and rasterized generated 1-, 5- and 100-page PDFs using an independent PDF parser. Verified encrypted fixture rejects an incorrect password and opens using `pdfx-demo`.
- Full Gradle build, Kotlin/Native compilation, Xcode signing/linking, Android and iOS device behavior and visual regression testing remain unverified. In particular, validate native API signatures, orientation, tile alignment and picker behavior on the supported devices.

## Device acceptance checklist

1. Build Android catalog and run Android host tests. Check platform render, protected document on supported OS versions, error retry, memory use and document picker.
2. Build the iOS framework on macOS and run the Xcode catalog. Test 5-page and 100-page PDFs, pinch zoom, horizontal/vertical modes, RTL direction, thumbnail navigation, invalid/protected documents, local document picking and document teardown.
3. Verify rotated/cropped documents and tile alignment at high zoom; benchmark cache pressure and native renderer allocation.
4. Port the iOS text/selection/link/outline contracts (e.g. PDFKit) and optional remote download/cache implementation in the next phase.
