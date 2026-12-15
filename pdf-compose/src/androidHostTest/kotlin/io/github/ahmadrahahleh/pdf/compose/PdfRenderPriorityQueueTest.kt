package io.github.ahmadrahahleh.pdf.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfRenderPriorityQueueTest {

    @Test
    fun visible_work_runs_before_next_and_previous_prefetches() {
        val queue = PdfRenderPriorityQueue<Work>(
            compareBy<Work> { it.priority }.thenBy { it.sequence },
        )
        val nextPage = Work(name = "next", priority = 1, sequence = 0)
        val previousPage = Work(name = "previous", priority = 2, sequence = 1)
        val visiblePage = Work(name = "visible", priority = 0, sequence = 2)

        queue.offer(nextPage)
        queue.offer(previousPage)
        queue.offer(visiblePage)

        assertEquals(visiblePage, queue.takeNext())
        assertEquals(nextPage, queue.takeNext())
        assertEquals(previousPage, queue.takeNext())
    }

    @Test
    fun promoted_work_can_be_reordered_without_duplicates() {
        val queue = PdfRenderPriorityQueue<Work>(
            compareBy<Work> { it.priority }.thenBy { it.sequence },
        )
        val prefetchedPage = Work(name = "prefetched", priority = 1, sequence = 0)
        val visiblePage = Work(name = "visible", priority = 0, sequence = 1)

        queue.offer(prefetchedPage)
        queue.offer(visiblePage)
        queue.remove(prefetchedPage)
        queue.offer(prefetchedPage.copy(priority = 0, sequence = 2))

        assertEquals(visiblePage, queue.takeNext())
        assertEquals("prefetched", queue.takeNext()?.name)
        assertEquals(null, queue.takeNext())
    }

    private data class Work(
        val name: String,
        val priority: Int,
        val sequence: Long,
    )
}
