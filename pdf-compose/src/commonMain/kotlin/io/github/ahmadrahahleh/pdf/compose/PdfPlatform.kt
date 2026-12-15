package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine

@Composable internal expect fun rememberPlatformPdfRenderEngine(): PdfRenderEngine
@Composable internal expect fun PdfBitmap.asImageBitmap(): ImageBitmap
internal expect fun PdfBitmap.byteSize(): Long
internal expect fun PdfBitmap.releaseUnpublished()
internal expect class PdfLock() { fun lock(); fun unlock() }
internal inline fun <T> PdfLock.withLock(block: () -> T): T { lock(); try { return block() } finally { unlock() } }

/** Bounded, access-ordered cache; published bitmaps are never recycled while UI may hold them. */
internal class PdfBitmapCache<K>(initialMaxSize: Int) {
    private val lock = PdfLock()
    private val entries = LinkedHashMap<K, PdfBitmap>()
    private var limit = initialMaxSize.toLong()
    private var size = 0L
    fun sizeBytes(): Long = lock.withLock { size }
    fun get(key: K): PdfBitmap? = lock.withLock { entries.remove(key)?.also { entries[key] = it } }
    fun put(key: K, value: PdfBitmap) = lock.withLock {
        entries.remove(key)?.let { size -= it.byteSize() }
        val bytes = value.byteSize()
        if (bytes > limit) return@withLock
        entries[key] = value; size += bytes; trim()
    }
    fun resize(maxSize: Int) = lock.withLock { limit = maxSize.toLong(); trim() }
    fun evictAll() = lock.withLock { entries.clear(); size = 0 }
    private fun trim() { while (size > limit && entries.isNotEmpty()) { val first = entries.entries.iterator(); size -= first.next().value.byteSize(); first.remove() } }
}

internal expect fun PdfBitmap.pixelWidth(): Int
internal expect fun PdfBitmap.pixelHeight(): Int

/** The default native raster engine for the current platform. */
@Composable public fun rememberPdfRenderEngine(): PdfRenderEngine = rememberPlatformPdfRenderEngine()
