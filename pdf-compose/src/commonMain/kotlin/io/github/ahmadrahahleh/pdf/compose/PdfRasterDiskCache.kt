package io.github.ahmadrahahleh.pdf.compose

import io.github.ahmadrahahleh.pdf.core.PdfBitmap
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.*
import okio.ByteString.Companion.encodeUtf8

/** Optional L2 PNG cache. Directory must be exclusively owned by this instance.
 * Use a distinct, immutable document revision + renderer identity; do not enable for sensitive PDFs.
 * Document content, not passwords or URLs, should determine the revision.
 */
public class PdfRasterDiskCache(
    private val directory: Path,
    public val documentRevision: String,
    private val maxBytes: Long = 32L * 1024 * 1024,
    private val fs: FileSystem = FileSystem.SYSTEM,
) {
    init { require(documentRevision.isNotBlank()); require(maxBytes in 1..512L*1024*1024) }
    private val lock = Mutex()
    private fun path(key:String) = directory / ("$documentRevision:$key".encodeUtf8().sha256().hex()+".png")
    internal suspend fun get(key:String): PdfBitmap? = withContext(Dispatchers.Default) { lock.withLock {
        try {
            val path=path(key); val bytes=fs.metadataOrNull(path)?.size ?: return@withLock null
            if(bytes !in 1..minOf(maxBytes,MAX_ENCODED_BYTES)) return@withLock null
            val data=fs.read(path){readByteArray()}; val bitmap=decodePdfRaster(data)
            // Touch access time using a bounded sidecar counter; no timestamps or sensitive identifiers stored.
            if(bitmap==null) fs.delete(path) else touch(path)
            bitmap
        }catch(e:CancellationException){throw e}catch(_:Exception){null}
    } }
    internal suspend fun put(key:String,bitmap:PdfBitmap): Unit = withContext(Dispatchers.Default) { lock.withLock {
        try {
            val encoded=encodePdfRaster(bitmap) ?: return@withLock
            if(encoded.size.toLong()>minOf(maxBytes,MAX_ENCODED_BYTES)) return@withLock
            fs.createDirectories(directory)
            val destination=path(key); val partial=directory / (destination.name+".tmp")
            val files=fs.list(directory).filter{it.name.endsWith(".png") && it!=destination}.sortedBy{access(it)}
            var total=files.sumOf{fs.metadataOrNull(it)?.size ?:0L}
            for(file in files){if(total+encoded.size<=maxBytes)break;total-=fs.metadataOrNull(file)?.size?:0L;fs.delete(file);fs.delete(marker(file))}
            if(total+encoded.size>maxBytes)return@withLock
            try { fs.write(partial){write(encoded)};fs.atomicMove(partial,destination);touch(destination) } finally { fs.delete(partial) }
        }catch(e:CancellationException){throw e}catch(_:Exception){ /* Raster cache is an optimization only. */ }
    } }
    private fun marker(path:Path)=directory / (path.name+".access")
    private fun access(path:Path):Long = try { fs.read(marker(path)){readUtf8().toLongOrNull()?:0L} }catch(_:Exception){0L}
    private fun touch(path:Path) { val next=(fs.list(directory).filter{it.name.endsWith(".png")}.maxOfOrNull(::access)?:0L)+1;fs.write(marker(path)){writeUtf8(next.toString())} }
    public suspend fun clear():Unit=withContext(Dispatchers.Default){lock.withLock{fs.listOrNull(directory).orEmpty().filter{it.name.matches(Regex("[0-9a-f]{64}\\.png(\\.access|\\.tmp)?"))}.forEach{fs.delete(it)}}}
    public suspend fun sizeBytes():Long=withContext(Dispatchers.Default){lock.withLock{fs.listOrNull(directory).orEmpty().filter{it.name.endsWith(".png")}.sumOf{fs.metadataOrNull(it)?.size?:0L}}}
    private companion object {const val MAX_ENCODED_BYTES=16L*1024*1024}
}
internal expect fun encodePdfRaster(bitmap:PdfBitmap):ByteArray?
internal expect fun decodePdfRaster(bytes:ByteArray):PdfBitmap?
