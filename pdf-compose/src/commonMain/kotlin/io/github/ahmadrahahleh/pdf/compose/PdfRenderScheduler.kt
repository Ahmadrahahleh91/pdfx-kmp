package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import io.github.ahmadrahahleh.pdf.core.PdfDocument
import io.github.ahmadrahahleh.pdf.core.PdfRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTileRenderRequest
import io.github.ahmadrahahleh.pdf.core.PdfTiledDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** A page render that may be queued at a lower priority than a visible page. */
internal data class PdfPrefetchRequest(
    val page: Int,
    val request: PdfRenderRequest,
    val priority: Int,
) {
    init {
        require(page >= 0) { "Page index must be non-negative." }
        require(priority >= 0) { "Prefetch priority must not be negative." }
    }
}

/**
 * Serializes document rendering and always serves visible work before speculative work.
 *
 * Android's framework renderer permits one open page at a time. A single scheduler worker makes
 * that constraint explicit rather than relying on dispatcher timing. Visible consumers can promote
 * a queued prefetch, and prefetches outside the latest viewport window are cancelled before they
 * spend renderer time.
 */
internal class PdfRenderScheduler(
    private val document: PdfDocument,
    cacheSizeMb: Int,
    private val diskCache: PdfRasterDiskCache? = null,
    private val report: (PdfRenderDiagnostics) -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = PdfLock()
    private val workSignals = Channel<Unit>(capacity = Channel.CONFLATED)
    private val cache = PdfBitmapCache<PageRenderKey>(cacheSizeMb * BYTES_PER_MB)
    private val workComparator = compareBy<RenderWork> { it.currentPriority() }
        .thenBy { it.sequence }
    private val queuedWork = PdfRenderPriorityQueue(workComparator)
    private val pendingWork = mutableMapOf<PageRenderKey, RenderWork>()

    private var cacheHits = 0L
    private var cacheMisses = 0L
    private var diskHits = 0L
    private var rendered = 0L
    private var sequence: Long = 0L
    private var activeWork: RenderWork? = null
    private var activeExecution: Deferred<PdfBitmap>? = null
    private var closed: Boolean = false

    init {
        scope.launch { processQueue() }
    }

    /** Returns a page bitmap, promoting the request above every queued prefetch. */
    suspend fun render(page: Int, request: PdfRenderRequest): PdfBitmap = renderVisible(
        key = PageRenderKey(page, PageRenderTarget.FullPage(request)),
        render = { document.renderPage(page, request).bitmap },
    )

    /** Returns a visible page tile when the selected backend supports [PdfTiledDocument]. */
    suspend fun renderTile(page: Int, request: PdfTileRenderRequest): PdfBitmap {
        val tiledDocument = document as? PdfTiledDocument ?: error(
            "The selected PDF renderer does not support tile rendering.",
        )
        return renderVisible(
            key = PageRenderKey(page, PageRenderTarget.Tile(request)),
            render = { tiledDocument.renderTile(page, request).bitmap },
        )
    }

    private suspend fun renderVisible(
        key: PageRenderKey,
        render: suspend () -> PdfBitmap,
    ): PdfBitmap {
        val work = lock.withLock {
            cache.get(key)?.let { cacheHits++; publish(); return it }
            cacheMisses++; publish()
            check(!closed) { "The PDF render scheduler has already been closed." }
            acquireVisibleWorkLocked(key, render)
        }
        try {
            return work.result.await()
        } finally {
            releaseVisibleConsumer(work)
        }
    }

    /**
     * Replaces speculative work with the latest viewport window.
     *
     * This call never waits for rendering. The caller supplies [PdfPrefetchRequest.priority] in
     * desired order: the next page can therefore run before the previous page once visible work
     * has drained.
     */
    fun updatePrefetchRequests(requests: List<PdfPrefetchRequest>) {
        val shouldSignal = lock.withLock {
            if (closed) return
            val desired = requests
                .groupBy { PageRenderKey(it.page, PageRenderTarget.FullPage(it.request)) }
                .mapValues { (_, entries) -> entries.minBy(PdfPrefetchRequest::priority) }

            pendingWork.values.toList().forEach { work ->
                val requested = desired[work.key]
                if (requested == null) {
                    work.isPrefetchRequested = false
                    if (work.visibleConsumerCount == 0) cancelWorkLocked(work)
                } else {
                    work.isPrefetchRequested = true
                    work.prefetchPriority = requested.priority
                    if (work.isQueued) enqueueLocked(work)
                }
            }

            desired.forEach { (key, request) ->
                val existing = pendingWork[key]
                if (existing == null) {
                    enqueueLocked(
                        RenderWork(
                            key = key,
                            render = { document.renderPage(key.page, request.request).bitmap },
                            visibleConsumerCount = 0,
                            isPrefetchRequested = true,
                            prefetchPriority = request.priority,
                        ).also { work -> pendingWork[key] = work },
                    )
                }
            }
            queuedWork.isNotEmpty
        }
        if (shouldSignal) workSignals.trySend(Unit)
    }

    fun close() {
        val workToCancel = lock.withLock {
            if (closed) return
            closed = true
            activeExecution?.cancel(CancellationException("The PDF render scheduler was closed."))
            val pending = pendingWork.values.toList()
            pendingWork.clear()
            queuedWork.clear()
            workSignals.close()
            pending
        }
        workToCancel.forEach { work ->
            work.result.cancel(CancellationException("The PDF render scheduler was closed."))
        }
        scope.cancel()
        cache.evictAll()
    }

    private fun acquireVisibleWorkLocked(
        key: PageRenderKey,
        render: suspend () -> PdfBitmap,
    ): RenderWork {
        val work = pendingWork[key] ?: RenderWork(
            key = key,
            render = render,
            visibleConsumerCount = 0,
            isPrefetchRequested = false,
            prefetchPriority = Int.MAX_VALUE,
        ).also { newWork ->
            pendingWork[key] = newWork
            enqueueLocked(newWork)
        }
        work.visibleConsumerCount += 1
        if (work.isQueued) enqueueLocked(work)
        cancelActivePrefetchLocked(except = work)
        workSignals.trySend(Unit)
        return work
    }

    private fun releaseVisibleConsumer(work: RenderWork) {
        lock.withLock {
            if (work.visibleConsumerCount == 0) return
            work.visibleConsumerCount -= 1
            if (work.visibleConsumerCount == 0) {
                if (work.isPrefetchRequested) {
                    if (work.isQueued) enqueueLocked(work)
                } else {
                    cancelWorkLocked(work)
                }
            }
        }
    }

    private suspend fun processQueue() {
        for (@Suppress("UNUSED_VARIABLE") ignored in workSignals) {
            while (true) {
                val work = lock.withLock { dequeueLocked() } ?: break
                process(work)
            }
        }
    }

    private fun dequeueLocked(): RenderWork? {
        while (queuedWork.isNotEmpty) {
            val work = queuedWork.takeNext() ?: return null
            work.isQueued = false
            if (pendingWork[work.key] !== work || work.result.isCancelled) continue
            work.isExecuting = true
            activeWork = work
            return work
        }
        return null
    }

    fun cancelPrefetch() = updatePrefetchRequests(emptyList())

    private fun publish() { report(PdfRenderDiagnostics(cache.sizeBytes(),cacheHits,cacheMisses,diskHits,rendered,pendingWork.size)) }

    private suspend fun process(work: RenderWork) {
        val execution = scope.async(start = CoroutineStart.LAZY) {
            // Cache key includes exact render request (resolution, tile geometry, quality).
            val cached = diskCache?.get(work.key.toString())
            if (cached != null) { lock.withLock { diskHits++; publish() }; cached }
            else work.render().also { bitmap ->
                lock.withLock { rendered++; publish() }
                diskCache?.put(work.key.toString(), bitmap)
            }
        }
        val shouldStart = lock.withLock {
            if (pendingWork[work.key] !== work || work.result.isCancelled) {
                clearActiveWorkLocked(work)
                false
            } else {
                activeExecution = execution
                execution.start()
                true
            }
        }
        if (!shouldStart) {
            execution.cancel()
            return
        }

        try {
            val renderedBitmap = execution.await()
            val accepted = lock.withLock {
                clearActiveWorkLocked(work)
                if (pendingWork[work.key] === work && !work.result.isCancelled) {
                    pendingWork.remove(work.key)
                    cache.put(work.key, renderedBitmap)
                    publish()
                    true
                } else {
                    false
                }
            }
            if (accepted) {
                work.result.complete(renderedBitmap)
            } else {
                renderedBitmap.releaseUnpublished()
            }
        } catch (error: Throwable) {
            val shouldReport = lock.withLock {
                clearActiveWorkLocked(work)
                if (pendingWork[work.key] === work) {
                    pendingWork.remove(work.key)
                    true
                } else {
                    false
                }
            }
            if (shouldReport) work.result.completeExceptionally(error)
        }
    }

    private fun cancelActivePrefetchLocked(except: RenderWork) {
        val active = activeWork ?: return
        if (active !== except && active.visibleConsumerCount == 0) {
            cancelWorkLocked(active)
        }
    }

    private fun cancelWorkLocked(work: RenderWork) {
        if (pendingWork[work.key] !== work) return
        if (work.isQueued) {
            queuedWork.remove(work)
            work.isQueued = false
        }
        pendingWork.remove(work.key)
        work.result.cancel(CancellationException("The render request is no longer needed."))
        if (activeWork === work) {
            activeExecution?.cancel(CancellationException("The render request is no longer needed."))
        }
    }

    private fun enqueueLocked(work: RenderWork) {
        if (work.isQueued) queuedWork.remove(work)
        work.sequence = sequence++
        work.isQueued = true
        queuedWork.offer(work)
    }

    private fun clearActiveWorkLocked(work: RenderWork) {
        work.isExecuting = false
        if (activeWork === work) {
            activeWork = null
            activeExecution = null
        }
    }

    private class RenderWork(
        val key: PageRenderKey,
        val render: suspend () -> PdfBitmap,
        var visibleConsumerCount: Int,
        var isPrefetchRequested: Boolean,
        var prefetchPriority: Int,
    ) {
        val result = CompletableDeferred<PdfBitmap>()
        var sequence: Long = 0L
        var isQueued: Boolean = false
        var isExecuting: Boolean = false

        fun currentPriority(): Int = if (visibleConsumerCount > 0) {
            VISIBLE_RENDER_PRIORITY
        } else {
            PREFETCH_RENDER_PRIORITY + prefetchPriority
        }
    }

    private data class PageRenderKey(
        val page: Int,
        val target: PageRenderTarget,
    )

    private sealed interface PageRenderTarget {
        data class FullPage(val request: PdfRenderRequest) : PageRenderTarget
        data class Tile(val request: PdfTileRenderRequest) : PageRenderTarget
    }

    private companion object {
        const val BYTES_PER_MB = 1024 * 1024
        const val VISIBLE_RENDER_PRIORITY = 0
        const val PREFETCH_RENDER_PRIORITY = 1
    }
}
