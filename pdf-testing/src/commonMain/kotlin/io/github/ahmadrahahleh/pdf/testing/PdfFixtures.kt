package io.github.ahmadrahahleh.pdf.testing

import io.github.ahmadrahahleh.pdf.core.*

/** Synthetic, deterministic fixtures without network or bundled third-party documents. */
public object PdfFixtures {
    public fun invalid(): PdfDocumentSource.Bytes = PdfDocumentSource.Bytes("Not a PDF".encodeToByteArray())

    /** Valid ASCII PDF with indexed pages, selectable text and a correct byte-offset xref. */
    public fun document(pageCount: Int = 5): PdfDocumentSource.Bytes = PdfDocumentSource.Bytes(bytes(pageCount))
    public fun bytes(pageCount: Int = 5): ByteArray = buildPdf(pageCount, interactive = false)

    /** A true PDF with selectable text, internal/external annotations and nested bookmarks. */
    public fun interactiveDocument(): PdfDocumentSource.Bytes = PdfDocumentSource.Bytes(interactiveBytes())
    public fun interactiveBytes(): ByteArray = buildPdf(5, interactive = true)

    private fun buildPdf(pageCount: Int, interactive: Boolean): ByteArray {
        require(pageCount in 1..200)
        val objects = mutableListOf<String>()
        val firstExtra = 4 + 2 * pageCount
        val outlineRoot = firstExtra + 2 * pageCount
        objects += if (interactive) "<< /Type /Catalog /Pages 2 0 R /Outlines $outlineRoot 0 R >>" else "<< /Type /Catalog /Pages 2 0 R >>"
        objects += "<< /Type /Pages /Count $pageCount /Kids [${(0 until pageCount).joinToString(" ") { "${4 + it * 2} 0 R" }}] >>"
        objects += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
        val sections = listOf("Overview", "Getting started", "Reading experience", "Navigation", "Performance notes")
        repeat(pageCount) { index ->
            val pageObject = 4 + index * 2
            val annots = if (interactive) " /Annots [${firstExtra + index * 2} 0 R ${firstExtra + index * 2 + 1} 0 R]" else ""
            objects += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents ${pageObject + 1} 0 R$annots >>"
            val content = buildString {
                append("0.10 0.20 0.36 rg 0 720 595 122 re f\n1 1 1 rg BT /F1 12 Tf 42 802 Td (PDFX / DOCUMENT SERIES) Tj ET\n")
                append("BT /F1 28 Tf 42 752 Td (${sections[index % sections.size]}) Tj ET\n")
                append("0.13 0.18 0.25 rg BT /F1 14 Tf 42 670 Td (Document viewer test - page ${index + 1}) Tj ET\n")
                append("BT /F1 11 Tf 42 636 Td (Explore zoom, scrolling, thumbnails and page navigation.) Tj ET\n")
                repeat(4) { row ->
                    val y = 536 - row * 100
                    append("0.92 0.94 0.97 rg 42 $y 511 80 re f\n0.12 0.22 0.38 rg BT /F1 15 Tf 58 ${y+50} Td (Section ${row+1}) Tj ET\n")
                    append("0.25 0.32 0.40 rg BT /F1 11 Tf 58 ${y+28} Td (This is a synthetic sample of a real PDF page.) Tj ET\n")
                }
                if (interactive) {
                    val target = (index + 1) % pageCount + 1
                    append("0.10 0.34 0.65 rg BT /F1 13 Tf 42 175 Td (Go to page $target) Tj ET\n")
                    append("BT /F1 13 Tf 42 140 Td (Open example.com) Tj ET\n")
                    append("0.10 0.34 0.65 RG 42 172 m 125 172 l S 42 137 m 152 137 l S\n")
                }
                append("0.25 0.32 0.40 rg BT /F1 11 Tf 42 48 Td (PDFX CATALOG) Tj ET BT /F1 11 Tf 480 48 Td (${index+1} / $pageCount) Tj ET\n")
            }
            objects += "<< /Length ${content.length} >>\nstream\n${content}endstream"
        }
        if (interactive) {
            repeat(pageCount) { index ->
                val nextPage = 4 + 2 * ((index + 1) % pageCount)
                objects += "<< /Type /Annot /Subtype /Link /Rect [40 167 175 193] /Border [0 0 0] /Dest [$nextPage 0 R /XYZ 0 842 null] >>"
                objects += "<< /Type /Annot /Subtype /Link /Rect [40 132 175 158] /Border [0 0 0] /A << /S /URI /URI (https://example.com/) >> >>"
            }
            // Four root items, with page 3 nested beneath the page 2 item.
            val a = outlineRoot + 1; val b = a + 1; val c = b + 1; val d = c + 1; val e = d + 1
            objects += "<< /Type /Outlines /First $a 0 R /Last $e 0 R /Count 5 >>"
            objects += "<< /Title (Overview) /Parent $outlineRoot 0 R /Next $b 0 R /Dest [4 0 R /Fit] >>"
            objects += "<< /Title (Getting started) /Parent $outlineRoot 0 R /Prev $a 0 R /Next $d 0 R /First $c 0 R /Last $c 0 R /Count 1 /Dest [6 0 R /Fit] >>"
            objects += "<< /Title (Reading experience) /Parent $b 0 R /Dest [8 0 R /Fit] >>"
            objects += "<< /Title (Navigation) /Parent $outlineRoot 0 R /Prev $b 0 R /Next $e 0 R /Dest [10 0 R /Fit] >>"
            objects += "<< /Title (Performance notes) /Parent $outlineRoot 0 R /Prev $d 0 R /Dest [12 0 R /Fit] >>"
        }
        return buildString {
            append("%PDF-1.4\n")
            val offsets = mutableListOf<Int>()
            objects.forEachIndexed { index, body -> offsets += length; append("${index+1} 0 obj\n$body\nendobj\n") }
            val xref = length
            append("xref\n0 ${objects.size+1}\n0000000000 65535 f \n")
            offsets.forEach { append("${it.toString().padStart(10, '0')} 00000 n \n") }
            append("trailer\n<< /Size ${objects.size+1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        }.encodeToByteArray()
    }
}

/** Inject a deterministic open failure to exercise recovery UI without a real renderer. */
public class FailingPdfRenderEngine(private val failure: PdfException = PdfException.InvalidDocument()) : PdfRenderEngine {
    override suspend fun open(source: PdfDocumentSource, password: CharArray?): PdfDocument = throw failure
}
