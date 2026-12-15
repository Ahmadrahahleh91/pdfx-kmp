package io.github.ahmadrahahleh.pdf.network
internal data class PdfContentRange(val first: Long, val last: Long, val total: Long)
internal fun parsePdfContentRange(value: String?): PdfContentRange? {
    val m = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(value ?: return null) ?: return null
    val first = m.groupValues[1].toLongOrNull() ?: return null
    val last = m.groupValues[2].toLongOrNull() ?: return null
    val total = m.groupValues[3].toLongOrNull() ?: return null
    return if (first <= last && last < total) PdfContentRange(first,last,total) else null
}
