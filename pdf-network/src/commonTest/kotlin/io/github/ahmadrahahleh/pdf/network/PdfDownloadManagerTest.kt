package io.github.ahmadrahahleh.pdf.network

import io.github.ahmadrahahleh.pdf.core.PdfDocumentSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import kotlin.test.*

class PdfDownloadManagerTest {
    private val data = "%PDF-1.4\nexample fixture\n%%EOF".encodeToByteArray()
    private val source = PdfDocumentSource.Url("https://example.test/a.pdf")
    @Test fun contentRangeRejectsMalformedAndImpossibleValues() {
        assertEquals(PdfContentRange(10,19,20),parsePdfContentRange("bytes 10-19/20"))
        listOf(null,"bytes 20-10/30","bytes 0-30/30","bytes 0-1/*","bytes 0-1/999999999999999999999999").forEach { assertNull(parsePdfContentRange(it)) }
    }
    @Test fun concurrentCacheableRequestsShareOneDownloadAndPinFile() = runTest {
        var calls=0
        val client=HttpClient(MockEngine { calls++; respond(data,headers=headersOf(HttpHeaders.ContentLength,data.size.toString())) }) { followRedirects=false }
        val fs=FakeFileSystem()
        try {
            val manager=PdfDownloadManager(client,"/cache".toPath(),fs=fs)
            val one=async{manager.acquire(source)}; val two=async{manager.acquire(source)}
            val a=one.await(); val b=two.await()
            assertEquals(a.path,b.path);assertEquals(1,calls)
            manager.clearCache();assertTrue(fs.exists(a.path.toPath()))
            a.close();b.close();manager.clearCache();assertFalse(fs.exists(a.path.toPath()))
        }finally{client.close();fs.close()}
    }
    @Test fun staleEntryUsesConditionalRequest() = runTest {
        var now=100L;var calls=0
        val client=HttpClient(MockEngine { request ->
            calls++
            if(calls==2){assertEquals("\"one\"",request.headers[HttpHeaders.IfNoneMatch]);respond("",status=HttpStatusCode.NotModified)}
            else respond(data,headers=headersOf(HttpHeaders.ETag,"\"one\""))
        }) { followRedirects=false }
        val fs=FakeFileSystem()
        try {
            val manager=PdfDownloadManager(client,"/cache".toPath(),PdfDownloadConfig(ttlMillis=5),fs,now={now})
            manager.acquire(source).close();now+=20
            manager.acquire(source).close();assertEquals(2,calls)
            assertTrue((manager.state.value as PdfRemoteDownloadState.Ready).usedCachedFile)
        }finally{client.close();fs.close()}
    }
    @Test fun noStoreIsDeletedOnRelease() = runTest {
        val client=HttpClient(MockEngine { respond(data,headers=headersOf(HttpHeaders.CacheControl,"no-store")) }) {followRedirects=false}
        val fs=FakeFileSystem()
        try {
            val manager=PdfDownloadManager(client,"/cache".toPath(),fs=fs)
            val lease=manager.acquire(source); assertTrue(fs.exists(lease.path.toPath()));lease.close();assertFalse(fs.exists(lease.path.toPath()))
        }finally{client.close();fs.close()}
    }
    @Test fun validatesLengthAndResumesOnlyWithMatchingStrongEtag() = runTest {
        var calls=0; val first=data.copyOfRange(0,12)
        val client=HttpClient(MockEngine { request ->
            calls++
            if(calls==1) respond(first,headers=headersOf(HttpHeaders.ContentLength to listOf(data.size.toString()),HttpHeaders.ETag to listOf("\"one\"")))
            else {
                assertEquals("bytes=12-",request.headers[HttpHeaders.Range]);assertEquals("\"one\"",request.headers[HttpHeaders.IfRange]);
                respond(data.copyOfRange(12,data.size),status=HttpStatusCode.PartialContent,headers=headersOf(HttpHeaders.ContentRange to listOf("bytes 12-${data.size-1}/${data.size}"),HttpHeaders.ETag to listOf("\"one\"")))
            }
        }) {followRedirects=false}
        val fs=FakeFileSystem()
        try {val manager=PdfDownloadManager(client,"/cache".toPath(),fs=fs);val lease=manager.acquire(source);assertEquals(2,calls);assertContentEquals(data,fs.read(lease.path.toPath()){readByteArray()});lease.close()}finally{client.close();fs.close()}
    }
}
