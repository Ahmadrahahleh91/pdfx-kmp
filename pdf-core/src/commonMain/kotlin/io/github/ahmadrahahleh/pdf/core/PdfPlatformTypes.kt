package io.github.ahmadrahahleh.pdf.core

/** Platform bitmap; Android retains its original Bitmap type. */
public expect class PdfBitmap
public expect open class PdfFile
public expect abstract class PdfUri {
    public abstract override fun toString(): String
}
public expect abstract class PdfInputStream
