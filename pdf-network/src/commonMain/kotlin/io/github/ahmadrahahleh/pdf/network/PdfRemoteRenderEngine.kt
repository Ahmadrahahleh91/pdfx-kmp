package io.github.ahmadrahahleh.pdf.network

import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import kotlinx.coroutines.flow.StateFlow

/** Common contract for remote PDF engines. Progress never includes credentials or URLs. */
public interface PdfRemoteRenderEngine : PdfRenderEngine {
    public val downloadState: StateFlow<PdfRemoteDownloadState>
}
