import io.github.ahmadrahahleh.pdf.network.*
import io.github.ahmadrahahleh.pdf.compose.*
import kotlin.math.abs
fun main() {
    var checked = 0
    for (total in 1L..100L) for (first in 0 until total) {
        check(parsePdfContentRange("bytes $first-${total-1}/$total") == PdfContentRange(first,total-1,total));checked++
        check(parsePdfContentRange("bytes $first-$total/$total") == null);checked++
    }
    for (p in -50..50 step 5) for (f in 1..100 step 5) for (scale in 1..5) {
        val before=p.toFloat();val focus=f.toFloat();val s=scale.toFloat();val next=anchoredPdfScrollOffset(before,focus,focus,s)
        check(abs((before+focus)*s-(next+focus))<0.01f);checked++
    }
    println("Passed $checked pure range and anchored-zoom cases")
}
