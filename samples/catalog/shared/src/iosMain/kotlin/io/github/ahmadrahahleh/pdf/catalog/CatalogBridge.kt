package io.github.ahmadrahahleh.pdf.catalog
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController
public fun createPdfXCatalogViewController(): UIViewController = ComposeUIViewController { PdfXCatalogApp() }
