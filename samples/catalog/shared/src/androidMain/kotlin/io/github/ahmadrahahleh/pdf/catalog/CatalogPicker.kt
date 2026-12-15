package io.github.ahmadrahahleh.pdf.catalog

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource

@Composable internal actual fun rememberPdfPicker(onSelected: (SelectedPdf) -> Unit, onError: (String) -> Unit): () -> Unit {
    val selected = rememberUpdatedState(onSelected)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) selected.value(SelectedPdf(PdfDocumentSource.Uri(uri), "Imported PDF"))
    }
    return { try { launcher.launch(arrayOf("application/pdf")) } catch (_: Exception) { onError("Unable to open the document picker.") } }
}
