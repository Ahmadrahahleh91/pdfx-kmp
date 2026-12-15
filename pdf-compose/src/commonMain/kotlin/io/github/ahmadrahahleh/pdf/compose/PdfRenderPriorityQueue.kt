package io.github.ahmadrahahleh.pdf.compose

/**
 * Small priority queue kept in Kotlin collections for Android API 21 compatibility.
 *
 * The viewer only retains the current prefetch window, so selecting the next element from this
 * small list is cheaper and safer than relying on the API-24 `PriorityQueue` comparator overload.
 */
internal class PdfRenderPriorityQueue<T>(
    private val comparator: Comparator<T>,
) {
    private val elements = mutableListOf<T>()

    val isNotEmpty: Boolean
        get() = elements.isNotEmpty()

    fun offer(element: T) {
        elements += element
    }

    fun remove(element: T): Boolean = elements.remove(element)

    fun takeNext(): T? {
        val next = elements.minWithOrNull(comparator) ?: return null
        elements.remove(next)
        return next
    }

    fun clear() {
        elements.clear()
    }
}
