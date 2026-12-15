package io.github.ahmadrahahleh.pdf.core

/** PNG-encoded raster produced by the native renderer. */
public actual class PdfBitmap(public val png: ByteArray, public val width: Int, public val height: Int)
public actual open class PdfFile(public val path: String)
public actual abstract class PdfUri {
    public abstract val path: String
    public actual abstract override fun toString(): String
}
public actual abstract class PdfInputStream { public abstract fun readBytes(): ByteArray }
