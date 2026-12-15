package io.github.ahmadrahahleh.pdf.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import io.github.ahmadrahahleh.pdf.core.PdfRenderEngine
import io.github.ahmadrahahleh.pdf.renderer.ios.IosPdfRenderEngine
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
import platform.Foundation.NSRecursiveLock
@Composable internal actual fun rememberPlatformPdfRenderEngine(): PdfRenderEngine = remember { IosPdfRenderEngine() }
@Composable internal actual fun PdfBitmap.asImageBitmap(): ImageBitmap = remember(this) { Image.makeFromEncoded(png).toComposeImageBitmap() }
internal actual fun PdfBitmap.byteSize(): Long = width.toLong() * height * 4L + png.size
internal actual fun PdfBitmap.releaseUnpublished() = Unit
internal actual class PdfLock actual constructor() { private val delegate = NSRecursiveLock(); actual fun lock() = delegate.lock(); actual fun unlock() = delegate.unlock() }

internal actual fun PdfBitmap.pixelWidth(): Int = width
internal actual fun PdfBitmap.pixelHeight(): Int = height
internal actual fun encodePdfRaster(bitmap: PdfBitmap): ByteArray? = bitmap.png
internal actual fun decodePdfRaster(bytes: ByteArray): PdfBitmap? {
    if(bytes.size<24||!bytes.copyOfRange(0,8).contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10)))return null
    fun intAt(i:Int):Int=(0..3).fold(0){n,j->(n shl 8) or (bytes[i+j].toInt() and 255)}
    val w=intAt(16);val h=intAt(20)
    if(w<=0||h<=0||w.toLong()*h>8_388_608L)return null
    return PdfBitmap(bytes,w,h)
}
