package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap as androidImageBitmap
import io.github.ahmadrahahleh.pdf.renderer.AndroidPdfRenderEngine
import java.util.concurrent.locks.ReentrantLock
@Composable internal actual fun rememberPlatformPdfRenderEngine(): PdfRenderEngine {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidPdfRenderEngine(context) }
}
@Composable internal actual fun PdfBitmap.asImageBitmap(): ImageBitmap = remember(this) { androidImageBitmap() }
internal actual fun PdfBitmap.byteSize(): Long = allocationByteCount.toLong().coerceAtLeast(1)
internal actual fun PdfBitmap.releaseUnpublished() { recycle() }
internal actual class PdfLock actual constructor() { private val delegate = ReentrantLock(); actual fun lock() = delegate.lock(); actual fun unlock() = delegate.unlock() }

internal actual fun PdfBitmap.pixelWidth(): Int = width
internal actual fun PdfBitmap.pixelHeight(): Int = height
internal actual fun encodePdfRaster(bitmap: PdfBitmap): ByteArray? = java.io.ByteArrayOutputStream().use { if(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) it.toByteArray() else null }
internal actual fun decodePdfRaster(bytes: ByteArray): PdfBitmap? {
    val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
    android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth.toLong()*bounds.outHeight>8_388_608L)return null
    return android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size)
}
