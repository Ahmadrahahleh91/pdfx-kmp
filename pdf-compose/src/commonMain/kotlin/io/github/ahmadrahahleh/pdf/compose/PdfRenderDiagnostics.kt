package io.github.ahmadrahahleh.pdf.compose

/** Counters for the active Compose renderer; not total process memory or GPU frame presentation. */
public data class PdfRenderDiagnostics(
    val memoryCacheBytes: Long = 0,
    val memoryHits: Long = 0,
    val memoryMisses: Long = 0,
    val diskHits: Long = 0,
    val renderCount: Long = 0,
    val pendingRequests: Int = 0,
)
