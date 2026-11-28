package app.lattice.data

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.*
import org.junit.Assert.*

class AttachmentImagesTest {
    private lateinit var server: MockWebServer
    @Before fun start() { server = MockWebServer(); server.start() }
    @After fun stop() { server.shutdown() }
    private fun request() = Request.Builder().url(server.url("/image")).build()
    @Test fun privateCredentialsOnlyReachExactOriginAndHttpRequiresExplicitLocalAllowance() {
        val p = ServerProfile(url = "https://example.test/base",auth = "Bearer",secret = "synthetic-test-secret")
        assertEquals("Bearer synthetic-test-secret",AttachmentRequestPolicy.request("/api/experimental/media/hash",p).header("Authorization"))
        for(uri in listOf("https://other.test/image","https://example.test:444/image","//other.test/image"))
            assertNull(AttachmentRequestPolicy.request(uri,p).header("Authorization"))
        for(uri in listOf("http://example.test/image","https://user:password@example.test/image")) {
            try { AttachmentRequestPolicy.request(uri,p); fail("Unsafe URL accepted") } catch(_: IllegalArgumentException) { }
        }
        val local = p.copy(url = server.url("/").toString(),allowLocalHttp = true)
        assertNotNull(AttachmentRequestPolicy.request("/api/image",local).header("Authorization"))
        try { AttachmentRequestPolicy.request("http://other.test/image",local); fail() } catch(_: IllegalArgumentException) { }
        assertEquals("AttachmentImage([private])",AttachmentImage("private-uri",p).toString())
    }
    @Test fun inlinePayloadWinsOverInaccessiblePcSourceAndRetainsImageOrder() {
        val message = Wire.message(wireJson.parseToJsonElement("""{"id":"m","type":"user","files":[
            {"mime":"image/png","data":"YQ==","uri":"file:///pc/a.png","source":{"uri":"file:///pc/b.png"}},
            {"mime":"image/jpeg","data":"data:image/jpeg;base64,Yg==","url":"https://example.test/other"},
            {"mime":"image/png","url":"/api/experimental/media/hash"}]}"""),Engine.V2)
        assertEquals(listOf("data:image/png;base64,YQ==","data:image/jpeg;base64,Yg==","/api/experimental/media/hash"),message.files.map { it.uri })
    }
    @Test fun boundedSuccessClosesBodyAndDoesNotFollowRedirects() = runBlocking {
        server.enqueue(MockResponse().setBody("image-bytes").setHeader("Content-Type","image/png"))
        val result = AttachmentRemoteRead.fetch(request())
        assertEquals("image-bytes",result.first.readUtf8()); assertEquals("image/png",result.second)
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location",server.url("/must-not-follow")))
        try { AttachmentRemoteRead.fetch(request()); fail() } catch(e: IOException) { assertTrue(e.message.orEmpty().contains("302")) }
        assertEquals(2,server.requestCount)
    }
    @Test fun advertisedAndChunkedOverLimitBodiesFailWithoutUnboundedRead() = runBlocking {
        server.enqueue(MockResponse().setBody("small").setHeader("Content-Length",AttachmentRemoteRead.maxBytes + 1))
        try { AttachmentRemoteRead.fetch(request()); fail() } catch(_: IOException) { }
        server.enqueue(MockResponse().setChunkedBody(Buffer().write(ByteArray((AttachmentRemoteRead.maxBytes + 1).toInt())),32*1024))
        try { AttachmentRemoteRead.fetch(request()); fail() } catch(e: IOException) { assertTrue(e.message.orEmpty().contains("20 MiB")) }
        assertEquals(2,server.requestCount)
    }
    @Test fun cancellationAbortsInFlightBodyAndDoesNotRetry() = runBlocking {
        val entered = CountDownLatch(1); val cancelled = CountDownLatch(1)
        val client = OpenCodeApi.defaultClient.newBuilder().eventListener(object: EventListener() {
            override fun responseBodyStart(call: Call) { entered.countDown() }
            override fun canceled(call: Call) { cancelled.countDown() }
        }).build()
        server.enqueue(MockResponse().setBody("slow-image-content").throttleBody(1,1,TimeUnit.SECONDS))
        val job = launch(Dispatchers.Default) { AttachmentRemoteRead.fetch(request(),client) }
        assertTrue(withContext(Dispatchers.IO) { entered.await(3,TimeUnit.SECONDS) })
        withTimeout(2_000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled); assertTrue(cancelled.await(1,TimeUnit.SECONDS)); assertEquals(1,server.requestCount)
    }
}
