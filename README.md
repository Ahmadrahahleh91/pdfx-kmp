<div align="center">

<img src=".github/readme-mark.svg" alt="PdfX project mark" width="88" height="88" />

# PdfX KMP

**A PDF reader for Compose Multiplatform on Android and iOS.**

<p>
  <a href="https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-material3/0.13.0-alpha03/pdf-material3-0.13.0-alpha03.pom"><img alt="GitLab Maven: 0.13.0-alpha03" src="https://img.shields.io/badge/GitLab-0.13.0--alpha03-155F9D?style=for-the-badge&amp;labelColor=27303F&amp;logo=gitlab&amp;logoColor=white"></a>
  <img alt="Kotlin: 2.4.10" src="https://img.shields.io/badge/Kotlin-2.4.10-155F9D?style=for-the-badge&amp;labelColor=27303F&amp;logo=kotlin&amp;logoColor=white">
  <img alt="Compose Multiplatform: 1.10.3" src="https://img.shields.io/badge/Compose-1.10.3-155F9D?style=for-the-badge&amp;labelColor=27303F&amp;logo=jetpackcompose&amp;logoColor=white">
  <img alt="Targets: Android / iOS" src="https://img.shields.io/badge/Targets-Android%20%2F%20iOS-475569?style=for-the-badge&amp;labelColor=27303F">
</p>

<p>
  <img alt="Reader: Material 3" src="https://img.shields.io/badge/Reader-Material%203-475569?style=flat-square&amp;labelColor=27303F">
  <img alt="Renderers: Native" src="https://img.shields.io/badge/Renderers-Native-475569?style=flat-square&amp;labelColor=27303F">
  <img alt="Sources: Bytes / Path / URL" src="https://img.shields.io/badge/Sources-Bytes%20%2F%20Path%20%2F%20URL-475569?style=flat-square&amp;labelColor=27303F">
  <a href="LICENSE"><img alt="License: Apache 2.0" src="https://img.shields.io/badge/License-Apache%202.0-475569?style=flat-square&amp;labelColor=27303F"></a>
</p>

[✨ Features](#features) · [📦 Install](#installation) · [🚀 Quick start](#quick-start) · [🧱 Architecture](#architecture)

[🛠️ Reading recipes](#reading-recipes) · [🧩 Modules and backends](#modules-and-backends) · [🧪 Testing](#testing) · [▶️ Sample app](#catalog) · [📚 Project links](#license-and-releases)

</div>

---

<a name="about-pdfx"></a>

## 📄 About PdfX

Open a PDF from bytes or a local path and add zoom, paging and thumbnails to a shared Compose screen. Use the Material 3 reader for ready-made controls or build your own around the viewer state.

> **0.13.0-alpha03** is an alpha release. Native capabilities depend on the rendering backend, Android API level and document permissions.

<a name="features"></a>

## ✨ Features

| Capability | What you can build |
| --- | --- |
| 📖 **Reading and navigation** | Build a Material 3 reader or custom Compose UI with paging, fit modes, thumbnails, pinch and double-tap zoom. |
| 📂 **Local and remote sources** | Open bytes or a file, use a platform file picker, or add HTTPS downloads with progress and disk caching. |
| 🔎 **Interactive documents** | Offer search, text selection, links and outlines when supported by the document and backend. |
| 🔒 **Protected PDFs** | Prompt for a password and let the reader retry on a compatible backend. |
| 🖼️ **Rendering choices** | Use shared Compose rendering, optional native hosts, or an Android PDFBox backend. |
| 🧪 **Testing** | Exercise loading, errors, passwords and navigation with document fixtures and viewer state snapshots. |

<a name="installation"></a>

## 📦 Installation

Add the GitLab Maven repository to `settings.gradle.kts`. The published packages support anonymous downloads.

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://gitlab.com/api/v4/projects/89599810/packages/maven")
            content { includeGroup("io.github.ahmadrahahleh91") }
        }
    }
}
```

Add the Material 3 reader to `commonMain` in your shared module's `build.gradle.kts`.

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.ahmadrahahleh91:pdf-material3:0.13.0-alpha03")
        }
    }
}
```

Use `pdf-compose` for a viewer without the Material 3 reader shell. Kotlin imports keep the `io.github.ahmadrahahleh.pdf` package prefix. The Maven group is `io.github.ahmadrahahleh91`.

<a name="quick-start"></a>

## 🚀 Quick start

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.material3.PdfReader

@Composable
fun DocumentScreen(pdfBytes: ByteArray) {
    PdfReader(
        document = PdfDocumentSource.Bytes(pdfBytes),
        modifier = Modifier.fillMaxSize(),
        showThumbnails = true,
    )
}
```

Use `PdfDocumentSource.Path` with an accessible file path, or add `pdf-network` for streamed downloads and disk caching. For custom controls, use `PdfViewer` with `rememberSaveablePdfViewerState()`. Inspect the viewer's capabilities before exposing search, selection or outline actions. PDF links are passed through `onLinkClick` for the host app to handle.

<a name="reading-recipes"></a>

## 🛠️ Reading recipes

<a name="choose-the-right-source-and-renderer"></a>

### 📂 Choose the right source and renderer

- **File picker or local file.** Use `PdfDocumentSource.Path` for an accessible file on either platform. On Android, use the document-picker URI source when the app receives a content URI.
- **Document already in memory.** Use `PdfDocumentSource.Bytes` with the file data. For larger PDFs, prefer supplying an accessible file path to avoid holding the document in memory.
- **HTTPS download.** Add `pdf-network` and wrap a local `PdfRenderEngine` with the shared `KtorPdfRenderEngine` and a `PdfDownloadManager`. Pass the wrapper and `PdfDocumentSource.Url` to the reader. The engine downloads the document to a local file before rendering.
- **Search, selection and outline.** Inspect the capabilities exposed by your viewer state and display the controls that the current backend and document support.

See the [remote PDF design and cache policy](docs/decisions/0005-remote-pdf-network-module.md) and the [catalog implementation](samples/catalog/shared/src/commonMain/kotlin/io/github/ahmadrahahleh/pdf/catalog/CatalogApp.kt) for working configurations.

<a name="open-a-remote-pdf"></a>

### ☁️ Open a remote PDF

Add `pdf-network` at the same version as the reader. Create a `PdfDownloadManager` with an app-owned cache directory and a Ktor client, then reuse it across screens that share a cache. Use the [Android setup](samples/catalog/shared/src/androidMain/kotlin/io/github/ahmadrahahleh/pdf/catalog/CatalogEngines.kt) or [iOS setup](samples/catalog/shared/src/iosMain/kotlin/io/github/ahmadrahahleh/pdf/catalog/CatalogEngines.kt) to construct the local engine and cache.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.material3.PdfReader
import io.github.ahmadrahahleh.pdf.network.KtorPdfRenderEngine
import io.github.ahmadrahahleh.pdf.network.PdfDownloadManager

@Composable
fun RemoteDocument(
    url: String,
    localEngine: PdfRenderEngine,
    downloads: PdfDownloadManager,
) {
    val engine = remember(localEngine, downloads) {
        KtorPdfRenderEngine(localEngine, downloads)
    }
    PdfReader(document = PdfDocumentSource.Url(url), renderEngine = engine)
}
```

<a name="bring-your-own-controls"></a>

### 🎛️ Bring your own controls

Keep a `rememberSaveablePdfViewerState()` and pass it to `PdfViewer`. Call `nextPage()` or `previousPage()` in a coroutine, derive available controls from `state.capabilities`, and pass your own loading, password and error composables. The app receives document links through `onLinkClick`. See the [capability and fallback guide](docs/reader-backends.md) for backend differences.

<a name="architecture"></a>

## 🧱 Architecture

The shared viewer accepts a render engine. A download engine can materialize remote files before delegating rendering to a local engine.

```mermaid
flowchart TD
    m3["pdf-material3<br/>Reader controls"] --> compose["pdf-compose<br/>Viewer and state"]
    compose --> core["pdf-core<br/>Document and renderer contracts"]
    network["pdf-network<br/>Downloads and cache"] --> core
    native["pdf-platform-viewer<br/>Optional native host"] --> m3
    native --> network
    classDef focal fill:#155F9D,color:#FFFFFF,stroke:#155F9D
    class core focal
```

<details>
<summary>🧭 Why is search or selection missing?</summary>

Check `state.capabilities` for the open document. Search, text selection and links depend on the active backend and the document. See the [backend capabilities guide](docs/reader-backends.md) to pick an appropriate renderer.

</details>

**Explore further**

[Backend capabilities](docs/reader-backends.md) · [Download and cache design](docs/decisions/0005-remote-pdf-network-module.md) · [Catalog](#catalog)

<a name="modules-and-backends"></a>

## 🧩 Modules and backends

| Artifact | Use it for | Targets |
| --- | --- | --- |
| [`pdf-core`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-core/0.13.0-alpha03/pdf-core-0.13.0-alpha03.pom) | Source, document, renderer and event contracts | Android, iOS |
| [`pdf-compose`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-compose/0.13.0-alpha03/pdf-compose-0.13.0-alpha03.pom) | Compose viewer, navigation, gestures and render scheduling | Android, iOS |
| [`pdf-material3`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-material3/0.13.0-alpha03/pdf-material3-0.13.0-alpha03.pom) | Reader controls, thumbnails and loading, password and error UI | Android, iOS |
| [`pdf-network`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-network/0.13.0-alpha03/pdf-network-0.13.0-alpha03.pom) | Ktor streaming, resume and document disk cache | Android, iOS |
| [`pdf-platform-viewer`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-platform-viewer/0.13.0-alpha03/pdf-platform-viewer-0.13.0-alpha03.pom) | Jetpack PDF and PDFKit host with Compose fallback | Android, iOS |
| [`pdf-renderer`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-renderer/0.13.0-alpha03/pdf-renderer-0.13.0-alpha03.pom) | Default native Android PdfRenderer backend | Android |
| [`pdf-renderer-ios`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-renderer-ios/0.13.0-alpha03/pdf-renderer-ios-0.13.0-alpha03.pom) | Core Graphics rendering and PDFKit text, links and outline | iOS |
| [`pdf-renderer-pdfbox`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-renderer-pdfbox/0.13.0-alpha03/pdf-renderer-pdfbox-0.13.0-alpha03.pom) | Optional PDFBox backend for advanced Android capabilities | Android |
| [`pdf-testing`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-testing/0.13.0-alpha03/pdf-testing-0.13.0-alpha03.pom) | Documents, encrypted cases and failure fixtures | Android, iOS |
| [`pdf-compose-testing`](https://gitlab.com/api/v4/projects/89599810/packages/maven/io/github/ahmadrahahleh91/pdf-compose-testing/0.13.0-alpha03/pdf-compose-testing-0.13.0-alpha03.pom) | Viewer state snapshots and assertions | Android, iOS |

The optional Jetpack PDF host builds with Android API 31 as its minimum and checks SDK extension 13 at runtime. Text search, selection and links use the appropriate Android PdfRenderer APIs from API 35 or the optional PDFBox backend. See the [reader capabilities guide](docs/reader-backends.md) for backend details.

<a name="testing"></a>

## 🧪 Testing

Use `pdf-testing` for sample, invalid and interactive PDF fixtures, and `pdf-compose-testing` for viewer-state snapshots. Cover open and retry behavior, page navigation, and capability-driven controls with the fixtures. Exercise native viewers and protected or large files on your supported OS versions using the [large PDF validation guide](docs/testing/large-pdf-validation.md).

<a name="catalog"></a>

## ▶️ Catalog

Use JDK 21 and Android SDK 37. On iOS, open [PdfXCatalog.xcodeproj](samples/catalog/iosApp/PdfXCatalog.xcodeproj) and run the iOS 16+ catalog on an Apple Silicon simulator or signed device.

```bash
./gradlew :samples:catalog:assembleDebug
./gradlew :pdf-core:testAndroidHostTest :pdf-compose:testAndroidHostTest
```

Try opening a local document, then explore search, links, outline and remote PDFs. To build the catalog for Android API 23+ without the Jetpack host, pass `-PpdfxJetpackViewer=false`. See the [migration notes](docs/KMP-MIGRATION.md) for platform limits.

<a name="license-and-releases"></a>

## 📚 License and releases

[Backend capabilities](docs/reader-backends.md) · [Remote PDFs and caching](docs/decisions/0005-remote-pdf-network-module.md) · [KMP migration](docs/KMP-MIGRATION.md)

[Apache-2.0](LICENSE) · [Publishing guide](PUBLISHING.md) · [Changelog](CHANGELOG.md)
