package io.github.ahmadrahahleh.pdf.network

import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.github.ahmadrahahleh.pdf.core.PdfException
import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.*
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.decodeBase64
import kotlin.time.TimeSource
import kotlin.time.Clock

/** One manager per app-owned cache directory. Close the supplied HTTP client at application shutdown. */
public data class PdfDownloadConfig(
    val maxCacheBytes: Long = 250L * 1024 * 1024,
    val maxDownloadBytes: Long = 50L * 1024 * 1024,
    val ttlMillis: Long = 7L * 24 * 60 * 60 * 1000,
    val retries: Int = 2,
    val maxConcurrentDownloads: Int = 3,
    val resume: Boolean = true,
    val allowOfflineCache: Boolean = true,
    /** Stable non-secret account namespace. Required to cache requests with explicit headers. */
    val accountPartition: String? = null,
    /** Disable for clients that attach implicit credentials unless a unique partition is supplied. */
    val persistentCache: Boolean = true,
) {
    init { require(maxDownloadBytes in 1..maxCacheBytes); require(ttlMillis >= 0); require(retries in 0..5); require(maxConcurrentDownloads in 1..8) }
}
public data class PdfCacheMetrics(val bytes: Long = 0, val files: Int = 0, val hits: Long = 0, val misses: Long = 0)

/** A file lease prevents eviction until the renderer releases the file. */
public class PdfFileLease internal constructor(public val path: String, private val release: suspend () -> Unit) {
    public suspend fun close(): Unit = withContext(NonCancellable) { release() }
}

@OptIn(kotlin.time.ExperimentalTime::class)
public class PdfDownloadManager(
    private val client: HttpClient,
    private val directory: Path,
    private val config: PdfDownloadConfig = PdfDownloadConfig(),
    private val fs: FileSystem = FileSystem.SYSTEM,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val mutex = Mutex()
    private val pins = mutableMapOf<Path, Int>()
    private data class KeyGate(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val gates = mutableMapOf<String, KeyGate>()
    private val permits = Semaphore(config.maxConcurrentDownloads)
    private val _requests = MutableStateFlow<Map<String,PdfRemoteDownloadState>>(emptyMap())
    public val requests: StateFlow<Map<String,PdfRemoteDownloadState>> = _requests.asStateFlow()
    private fun publish(key:String, value:PdfRemoteDownloadState) { _state.value=value; _requests.update { it + (key to value) } }
    private fun hit() { _metrics.update { it.copy(hits=it.hits+1) } }
    private fun miss() { _metrics.update { it.copy(misses=it.misses+1) } }
    private var initialized = false
    private var sequence = 0L
    private val _state = MutableStateFlow<PdfRemoteDownloadState>(PdfRemoteDownloadState.Idle)
    public val state: StateFlow<PdfRemoteDownloadState> = _state.asStateFlow()
    private val _metrics = MutableStateFlow(PdfCacheMetrics())
    public val metrics: StateFlow<PdfCacheMetrics> = _metrics.asStateFlow()
    private fun file(key: String, ext: String) = directory / "$key.$ext"
    private fun size(path: Path): Long = fs.metadataOrNull(path)?.size ?: 0L
    private fun delete(path: Path) { fs.delete(path, mustExist = false) }
    private fun entries() = fs.listOrNull(directory).orEmpty().filter { it.name.substringBeforeLast('.').matches(Regex("[0-9a-f]{64}|ephemeral-[0-9]+-[0-9]+")) }
    private fun read(path: Path): List<String> = if (fs.exists(path)) fs.read(path) { readUtf8() }.split('\n') else emptyList()
    private fun write(path: Path, text: String) { fs.write(path) { writeUtf8(text) } }
    private fun encode(s: String?) = s.orEmpty().encodeUtf8().base64()
    private fun decode(s: String?) = s?.decodeBase64()?.utf8()?.takeIf { it.isNotEmpty() }
    private data class Meta(val downloaded: Long, val accessed: Long, val etag: String?, val modified: String?, val reusable: Boolean = true)
    private fun meta(key: String): Meta? = read(file(key,"meta")).let { r ->
        val a = r.getOrNull(0)?.toLongOrNull(); val b = r.getOrNull(1)?.toLongOrNull()
        if (a == null || b == null) null else Meta(a,b,decode(r.getOrNull(2)),decode(r.getOrNull(3)))
    }
    private fun save(key: String, m: Meta) {
        val temp = file(key,"metadata-tmp")
        write(temp, listOf(m.downloaded.toString(),m.accessed.toString(),encode(m.etag),encode(m.modified)).joinToString("\n"))
        fs.atomicMove(temp,file(key,"meta"))
    }
    private fun refreshMetrics() {
        val files = entries().filter { it.name.endsWith(".pdf") || it.name.endsWith(".part") }
        _metrics.update { it.copy(bytes = files.sumOf(::size), files = files.count { it.name.endsWith(".pdf") }) }
    }
    private fun remove(key: String) { listOf("pdf","meta","part","resume","metadata-tmp").forEach { delete(file(key,it)) } }
    /** The cache has an LRU byte budget, including partials; active leases cannot be removed. */
    private fun reserve(additional: Long, keep: String) {
        val files = entries().filter { it.name.endsWith(".pdf") || it.name.endsWith(".part") }
        var total = files.sumOf(::size)
        val candidates = files.map { it.name.substringBeforeLast('.') }.distinct().filter { it != keep && it !in gates && pins[file(it,"pdf")] == null }
            .sortedBy { meta(it)?.accessed ?: 0L }
        for (key in candidates) {
            if (total + additional <= config.maxCacheBytes) break
            total -= size(file(key,"pdf")) + size(file(key,"part")); remove(key)
        }
        if (total + additional > config.maxCacheBytes) throw PdfException.SourceUnavailable()
    }
    private fun key(source: PdfDocumentSource.Url): String = buildString {
        fun addPart(s: String) { append(s.length); append(':'); append(s) }
        addPart(config.accountPartition.orEmpty()); addPart(source.url)
        source.headers.entries.sortedBy { it.key }.forEach { addPart(it.key); addPart(it.value) }
    }.encodeUtf8().sha256().hex()
    private fun validHeader(path: Path): Boolean = size(path)>0 && fs.read(path) {
        readByteArray(minOf(1024L,size(path))).decodeToString().contains("%PDF-")
    }
    private suspend fun lease(path: Path, ephemeral: Boolean): PdfFileLease = mutex.withLock { leaseLocked(path,ephemeral) }
    private fun leaseLocked(path: Path, ephemeral: Boolean): PdfFileLease {
        pins[path] = (pins[path] ?: 0) + 1
        var closed = false
        return PdfFileLease(path.toString()) { mutex.withLock {
            if (!closed) { closed = true; val count = (pins[path] ?: 1) - 1
                if (count == 0) { pins.remove(path); if (ephemeral) delete(path) } else pins[path] = count
                refreshMetrics()
            }
        } }
    }
    /** Different documents may download concurrently; identical cacheable requests share a keyed gate. */
    public suspend fun acquire(source: PdfDocumentSource.Url): PdfFileLease {
        var acquired: PdfFileLease? = null
        try { return withContext(Dispatchers.Default) {
            val url = Url(source.url)
            require(url.protocol == URLProtocol.HTTPS && url.host.isNotBlank() && url.user == null && url.password == null) { "Use HTTPS without URL credentials." }
            val cached = config.persistentCache && (source.headers.isEmpty() || !config.accountPartition.isNullOrBlank())
            val (key, gate) = mutex.withLock {
                fs.createDirectories(directory)
                if (!initialized) {
                    entries().filter { it.name.startsWith("ephemeral-") || it.name.endsWith(".metadata-tmp") }.forEach(::delete)
                    initialized = true
                }
                val k = if (cached) key(source) else "ephemeral-${now()}-${++sequence}"
                k to gates.getOrPut(k) { KeyGate() }.also { it.users++ }
            }
            try { gate.mutex.withLock { permits.withPermit { materialize(source,key,cached).also { acquired=it } } } }
            finally { withContext(NonCancellable) { mutex.withLock {
                if (--gate.users == 0) { gates.remove(key); _requests.update { it - key } }
                refreshMetrics()
            } } }
        } } catch(e: Throwable) { acquired?.close(); throw e }
    }
    private suspend fun materialize(source:PdfDocumentSource.Url,key:String,cached:Boolean):PdfFileLease {
        val target = file(key,"pdf"); val part = file(key,"part"); val resumePath = file(key,"resume")
        val old = meta(key); val hasOld = cached && old != null && validHeader(target) && size(target) <= config.maxDownloadBytes
        try {
            if (hasOld && (now() - old!!.downloaded in 0..config.ttlMillis || mutex.withLock { pins[target] != null })) {
                save(key,checkNotNull(old).copy(accessed = now())); hit()
                publish(key,PdfRemoteDownloadState.Ready(size(target),true))
                return lease(target,false)
            }
            miss()
            var attempt = 0
            while (true) {
                try {
                    val result = transfer(source,key,if (hasOld) old else null,cached)
                    if (result == null) {
                        check(hasOld); save(key,old!!.copy(downloaded=now(),accessed=now())); delete(part); delete(resumePath)
                        hit()
                        publish(key,PdfRemoteDownloadState.Ready(size(target),true))
                    } else {
                        if (!validHeader(part)) { delete(part); delete(resumePath); throw PdfException.InvalidDocument() }
                        if (!result.reusable && cached) {
                            return mutex.withLock {
                                val temporary = file("ephemeral-${now()}-${++sequence}","pdf")
                                fs.atomicMove(part,temporary); delete(resumePath); delete(file(key,"meta")); delete(target)
                                publish(key,PdfRemoteDownloadState.Ready(size(temporary),false)); leaseLocked(temporary,true)
                            }
                        }
                        fs.atomicMove(part,target); delete(resumePath)
                        if (cached) save(key,result)
                        publish(key,PdfRemoteDownloadState.Ready(size(target),false))
                    }
                    return lease(target,!cached || result?.reusable == false)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (attempt++ < config.retries && e !is PdfException && e !is PermanentDownloadFailure) { delay(250L * attempt); continue }
                    // Do not use stale documents after an HTTP authorization failure or invalid PDF.
                    if (hasOld && config.allowOfflineCache && e !is PermanentDownloadFailure && e !is PdfException) {
                        save(key,old!!.copy(accessed=now())); hit()
                        publish(key,PdfRemoteDownloadState.Ready(size(target),true))
                        return lease(target,false)
                    }
                    throw e
                }
            }
            @Suppress("UNREACHABLE_CODE") error("Unreachable")
        } catch (e: Exception) {
            if (e is PermanentDownloadFailure || e is PdfException || !cached || !config.resume || !fs.exists(resumePath) || !validHeader(part)) { delete(part); delete(resumePath) }
            if (!cached) delete(target)
            if (e is CancellationException) { publish(key,PdfRemoteDownloadState.Idle); throw e }
            val failure = if (e is PdfException) e else PdfException.SourceUnavailable()
            publish(key,PdfRemoteDownloadState.Error(failure)); throw failure
        }
    }
    private class PermanentDownloadFailure : Exception()
    private suspend fun transfer(source: PdfDocumentSource.Url, key: String, old: Meta?, cached: Boolean): Meta? {
        val part = file(key,"part"); val resumePath = file(key,"resume")
        val tag = read(resumePath).firstOrNull()?.let(::decode)?.takeIf { it.startsWith('"') && it.endsWith('"') }
        val offset = size(part).takeIf { cached && config.resume && tag != null && it in 1 until config.maxDownloadBytes } ?: 0L
        if (offset == 0L) { delete(part); delete(resumePath) }
        val start = TimeSource.Monotonic.markNow()
        publish(key,if (old != null && offset == 0L) PdfRemoteDownloadState.Revalidating else PdfRemoteDownloadState.Downloading(offset,null,offset>0))
        return client.prepareGet(source.url) {
            headers {
                source.headers.forEach { (name,value) -> if (name.lowercase() !in setOf("host","content-length","transfer-encoding","range","if-range","if-none-match","if-modified-since","accept-encoding")) append(name,value) }
                append(HttpHeaders.AcceptEncoding,"identity"); append(HttpHeaders.Accept,"application/pdf, application/octet-stream")
                if (offset>0) { append(HttpHeaders.Range,"bytes=$offset-"); append(HttpHeaders.IfRange,checkNotNull(tag)) }
                else { old?.etag?.let { append(HttpHeaders.IfNoneMatch,it) }; old?.modified?.let { append(HttpHeaders.IfModifiedSince,it) } }
            }
        }.execute { response ->
            if (response.status.value == 304 && old != null && offset == 0L) return@execute null
            val status = response.status.value
            if (status in 500..599 || status == 429) throw okio.IOException("Temporary HTTP failure")
            if (status == 416 && offset > 0) { delete(part); delete(resumePath); throw okio.IOException("Restart range") }
            if (status != 200 && status != 206) throw PermanentDownloadFailure()
            val encoding = response.headers[HttpHeaders.ContentEncoding]
            if (encoding != null && !encoding.equals("identity",true)) throw PermanentDownloadFailure()
            val etag = response.headers[HttpHeaders.ETag]
            val actualOffset = if (status == 206) offset else 0L
            val length = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            val total = if (status == 206) {
                val range = parsePdfContentRange(response.headers[HttpHeaders.ContentRange])
                if (offset == 0L || range == null || range.first != offset || range.last != range.total-1 || etag != tag || (length != null && length != range.last-range.first+1)) {
                    delete(part); delete(resumePath); throw okio.IOException("Invalid resumed representation")
                }; range.total
            } else length
            if (total != null && (total <= actualOffset || total > config.maxDownloadBytes)) throw PermanentDownloadFailure()
            if (actualOffset == 0L) { delete(part); delete(resumePath) }
            val cacheControl = response.headers[HttpHeaders.CacheControl].orEmpty().lowercase()
            val reusable = !cacheControl.contains("no-store") && !cacheControl.contains("no-cache") && !cacheControl.contains("max-age=0") && !cacheControl.contains("must-revalidate") &&
                (!cacheControl.contains("private") || !config.accountPartition.isNullOrBlank()) && response.headers[HttpHeaders.Vary].isNullOrBlank()
            if (cached && reusable && config.resume && etag?.startsWith('"') == true && etag.endsWith('"')) write(resumePath,encode(etag)) else delete(resumePath)
            var count = actualOffset
            var lastPublish = 0L
            val channel = response.bodyAsChannel(); val buffer = ByteArray(64 * 1024)
            (if (actualOffset>0) fs.appendingSink(part) else fs.sink(part)).buffer().use { sink ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = channel.readAvailable(buffer,0,buffer.size)
                    if (n == -1) break
                    if (n == 0) { yield(); continue }
                    if (count+n>config.maxDownloadBytes || (total != null && count+n>total)) throw PermanentDownloadFailure()
                    mutex.withLock { reserve(n.toLong(),key); sink.write(buffer,0,n); sink.emit() }; count+=n
                    val elapsed = start.elapsedNow().inWholeMilliseconds.coerceAtLeast(1)
                    if (elapsed-lastPublish>=100) { lastPublish=elapsed; publish(key,PdfRemoteDownloadState.Downloading(count,total,actualOffset>0,(count-actualOffset)*1000/elapsed)) }
                }
            }
            if (count==0L || (total!=null && count!=total)) throw okio.IOException("Incomplete response")
            publish(key,PdfRemoteDownloadState.Downloading(count,total,actualOffset>0))
            Meta(now(),now(),etag,response.headers[HttpHeaders.LastModified],reusable)
        }
    }
    public suspend fun clearCache(): Unit = withContext(Dispatchers.Default) { mutex.withLock {
        entries().map { it.name.substringBeforeLast('.') }.distinct().filter { it !in gates && pins[file(it,"pdf")] == null }.forEach(::remove); refreshMetrics()
    } }
    public suspend fun inspectCache(): PdfCacheMetrics = withContext(Dispatchers.Default) { mutex.withLock { refreshMetrics(); _metrics.value } }
}
