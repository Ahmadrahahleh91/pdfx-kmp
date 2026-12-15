# Large PDF and memory validation protocol

## Purpose

The automated unit tests cover the deterministic safety rules: preview dimensions, tile bounds,
visible-tile cap, and the maximum ARGB working set. They cannot measure Android graphics memory,
real PDF parsing, or frame pacing. The renderer now also has device tests that download (or accept)
a redistributable large fixture, open it through `AndroidPdfRenderEngine`, render first/middle/last
pages plus a Tile, record native-heap samples, and repeatedly open/render/close the document.
The `pdf-macrobenchmark` module additionally measures page-swipe frame timing and initial display
at 2.5× zoom against the non-debuggable sample release. Run this protocol on physical Android
21–34 and 35+ devices before a release that promises large-document support.

## Automated renderer check

Run the default 100-page fixture over HTTPS:

```bash
./gradlew :pdf-renderer:connectedDebugAndroidTest --no-daemon \
  -Pandroid.testInstrumentationRunnerArguments.pdfFixtureUrl=https://pub-5ea671879c154aac9028d8a43062ba45.r2.dev/network-test.pdf
```

The test accepts `minPages`, `minBytes`, `maxOpenMillis`, `maxRenderMillis`, `maxTileMillis`,
`maxPeakNativeHeapDeltaBytes`, and `maxRetainedNativeHeapBytes` instrumentation arguments. Timings
are reported as `PDF_PERF` log entries. Keep budgets out of the default test until they are
baselined on the exact device class; emulator timings are regression signals, not release targets.

### Repeated lifecycle / retained-memory check

The same device test has `repeatedOpenRenderClose_doesNotExceedOptionalRetainedHeapGrowthBudget`.
It opens, renders one page, closes every resource, requests GC, and records native heap after every
cycle. Its default is 10 cycles. Pass `maxRetainedNativeHeapGrowthBytes` only after establishing a
budget for a specific device family.

```bash
ANDROID_SERIAL=<device-id> ./gradlew :pdf-renderer:connectedDebugAndroidTest --no-daemon \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.ahmadrahahleh.pdf.renderer.LargePdfPerformanceTest#repeatedOpenRenderClose_doesNotExceedOptionalRetainedHeapGrowthBudget \
  -Pandroid.testInstrumentationRunnerArguments.pdfFixturePath=/data/local/tmp/compose-pdf-viewer-network-test.pdf \
  -Pandroid.testInstrumentationRunnerArguments.openCloseIterations=10
```

For an emulator without DNS/network access, push a licensed fixture to `/data/local/tmp` and pass
`pdfFixturePath` to `adb shell am instrument`. The test never deletes an injected local fixture.

### Emulator baselines

All runs used the same 38,589,556-byte / 100-page fixture. These are successful regression
signals only, not physical-device release targets.

| Runtime | Open | Slowest page | Tile | Native heap before → live peak → after close |
| --- | ---: | ---: | ---: | --- |
| API 21 ARM64 | 61 ms | 80 ms | 59 ms | 7.23 → 40.29 → 8.54 MiB |
| API 34 ARM64 ATD | 253 ms | 404 ms | 302 ms | 4.89 → 7.95 → 4.93 MiB |
| API 35 ARM64 ATD | 106 ms | 220 ms | 55 ms | 5.37 → 9.04 → 5.46 MiB |
| API 36.1 ARM64 | 54 ms | 168 ms | 117 ms | 5.81 → 9.50 → 5.91 MiB |

## Macrobenchmark on a physical device

Push a licensed local fixture once, then run the separate `pdf-macrobenchmark` release test:

```bash
adb -s <device-id> push /absolute/path/network-test.pdf \
  /data/local/tmp/compose-pdf-viewer-network-test.pdf

ANDROID_SERIAL=<device-id> ./gradlew :pdf-macrobenchmark:connectedReleaseAndroidTest --no-daemon \
  -Pandroid.testInstrumentationRunnerArguments.pdfFixturePath=/data/local/tmp/compose-pdf-viewer-network-test.pdf
```

The suite runs five iterations of each case:

| Test | What it measures |
| --- | --- |
| `pageSwipe_frameTiming` | Warm, already-rendered page swipe with `FrameTimingMetric`; this is the scrolling-smoothness measure. |
| `zoomedPageRender_startupTiming` | Cold launch until first display with the viewer initially at 2.5×; this measures the zoomed rendering path without relying on vendor-specific synthetic pinch input. |

The release sample is installed before the macrobenchmark starts. `CompilationMode.Ignore()` is
intentional: this Samsung's package verifier times out when the benchmark framework reinstalls the
target for compilation. Consequently, these are steady-state measurements and do **not** include
APK installation or compilation. Keep the compilation state consistent when comparing runs.

### Physical-device baseline — Samsung SM-A235F, Android 13 / API 33

Fixture: 38,589,556 bytes, 100 pages, supplied locally at the path above.

| Check | Result |
| --- | --- |
| Open, distant-page render, and Tile | Pass. Open: 71 ms; slowest page: 293 ms; Tile: 201 ms. Native heap: 7,808,048 bytes before, 11,565,224 bytes peak, 7,805,952 bytes after close. |
| Repeated open / render / close (10 cycles) | Pass. Native heap after first / last close: 8,039,648 / 8,045,456 bytes; highest post-close value: 8,057,520 bytes; retained growth: 17,872 bytes (17.5 KiB). |
| 2.5× initial display (5 cold iterations) | Pass. `timeToInitialDisplayMs`: min 441.7, median 538.8, max 607.0. |
| Page swipe (5 warm iterations) | Pass. Frame CPU P50/P90/P95/P99: 12.3/16.2/19.0/25.7 ms. Frame overrun P50/P90/P95/P99: 6.4/14.4/17.1/19.0 ms. |

The device was at 21% battery, and Benchmark reported that it may throttle performance below 25%.
Treat these figures as a regression baseline only; re-run after charging to at least 25% before
using them as a release target.

### Physical-device baseline — Samsung SM-A266B, Android 16 / API 36

The following renderer checks passed against local, user-supplied fixtures:

| Fixture and check | Result |
| --- | --- |
| 63.5 MiB / 50-page image-heavy PDF | Open: 163 ms; slowest page: 64 ms; Tile: 41 ms. Native heap: 6,852,368 bytes before, 14,099,952 bytes peak, 6,978,864 bytes after close. |
| 500-page PDF | Open: 64 ms; slowest page: 6 ms; Tile: 1 ms. Native heap: 6,843,504 bytes before, 11,444,064 bytes peak, 7,013,248 bytes after close. |
| 10 open / render / close cycles, 63.5 MiB image-heavy PDF | Native heap after first / last close: 6,987,056 / 6,949,616 bytes; highest post-close value: 6,987,056 bytes; retained growth: 0 bytes. |

These are device-specific regression signals. The 500-page fixture is intentionally small on disk,
so it validates lazy page metadata and navigation scale rather than image decode pressure.

## Required redistributable fixtures

Keep fixtures outside the source tree until their licenses are recorded. The minimum set is:

| Fixture | Minimum characteristic | Checks |
| --- | --- | --- |
| `large-images.pdf` | 50 MiB or larger, image-heavy | Decode pressure and cache eviction. |
| `500-pages.pdf` | 500 or more pages | Open time, lazy page metadata, and fast scrolling. |
| `large-drawing.pdf` | One page larger than 4 Mi layout pixels at 4–5× zoom | Preview-to-tile replacement and sharp visible regions. |
| `password.pdf` | Password-protected | API 35+ framework path; verify the expected unsupported opening result on API 21–34. |
| `broken.pdf` | Invalid/truncated | Failure cleanup and no stale bitmap retention. |

## Device matrix

Run every case with `AndroidPdfRenderEngine(context)` and the default 64 MiB cache:

| API range | Backend | Required cases |
| --- | --- | --- |
| 21–34 | Android `PdfRenderer` | Large images, 500 pages, drawing Tiles, invalid/truncated PDF, and expected failure for protected PDF. |
| 35+ | Android `PdfRenderer` | Large images, 500 pages, drawing Tiles, protected PDF. |

### Failure-mapping check

`PdfOpenFailureTest` accepts `pdfFixturePath` for a corrupt file and `passwordFixturePath` for a
protected file. It verifies that corruption maps to `PdfException.InvalidDocument`; a protected
document maps to `PdfException.UnsupportedFeature` on API 21–34 and `PdfException.PasswordRequired`
on API 35+ before a password is supplied.

```bash
ANDROID_SERIAL=<device-id> ./gradlew :pdf-renderer:connectedDebugAndroidTest --no-daemon \
  -Pandroid.testInstrumentationRunnerArguments.class=io.github.ahmadrahahleh.pdf.renderer.PdfOpenFailureTest \
  -Pandroid.testInstrumentationRunnerArguments.pdfFixturePath=/data/local/tmp/broken.pdf \
  -Pandroid.testInstrumentationRunnerArguments.passwordFixturePath=/data/local/tmp/password.pdf
```

## Acceptance checks

1. Open time does not grow because the viewer pre-renders every page; only visible pages and configured previews may render.
2. At high zoom on `large-drawing.pdf`, the preview appears first and only viewport-intersecting tiles replace it. No full-resolution page request is emitted.
3. Fast continuous scrolling cancels obsolete work and maintains visible-page priority.
4. Repeated open/close and orientation changes do not retain the Activity or steadily increase native bitmap memory.
5. Under the configured cache budget, no out-of-memory error or recycled-bitmap draw occurs.
6. Record first-page latency, zoom-to-sharp latency, peak native heap, Java heap, dropped frames, and cache configuration for each run.

## Automation follow-up

The physical API 36 runs now cover a 50 MiB+ image-heavy file, 500 pages, and repeated lifecycle
memory. The physical API 33 failure-mapping run covers the supplied corrupt and protected fixtures.
Next, add a large-drawing fixture for 4–5× Tile inspection, then repeat the protected-PDF check on
physical API 35+ to confirm the password-required state. Do not commit large PDFs without their
source, license, and redistribution terms.
